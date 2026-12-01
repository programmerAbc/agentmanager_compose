package com.agentmanager.service

import com.agentmanager.model.AgentEvent
import com.agentmanager.model.AgentHookEvent
import com.agentmanager.model.AgentKind
import com.agentmanager.model.ShellFamily
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * 本地 HTTP Hook 接收服务（仅监听 127.0.0.1 随机端口 + 随机 32 hex token）。
 * 完全兼容 Claude / Codex / AGY 上报协议与各 Shell 家族启动命令。
 */
class HookServer(
    private val hooksDir: Path,
    private val onEvent: (sessionId: String, event: AgentEvent) -> Unit,
) : Closeable {

    private var server: HttpServer? = null
    private var port: Int = 0
    private val token: String = generateToken()
    private val executor = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("agentmanager-hook-http-", 0).factory(),
    )

    val isReady: Boolean get() = server != null

    fun start() {
        if (server != null) return
        // 清空上次运行的旧 hooks 文件
        if (Files.exists(hooksDir)) {
            Files.list(hooksDir).use { stream ->
                stream.forEach { runCatching { Files.deleteIfExists(it) } }
            }
        }
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        httpServer.executor = executor
        httpServer.createContext("/hook/") { exchange -> handleExchange(exchange) }
        httpServer.start()
        server = httpServer
        port = httpServer.address.port
    }

    override fun close() {
        server?.stop(0)
        server = null
        executor.shutdownNow()
    }

    fun envFor(sessionId: String): Map<String, String> {
        if (server == null) return emptyMap()
        return mapOf(
            "AGENT_DESK_HOOK_URL" to "http://127.0.0.1:$port/hook/$token/$sessionId/codex",
            "AGENT_DESK_CODEX_HOOKS" to CODEX_HOOKS_TOML,
            "AGENT_DESK_AGY_HOOK_URL" to "http://127.0.0.1:$port/hook/$token/$sessionId/agy",
        )
    }

    fun writeClaudeSettings(sessionId: String): Path {
        check(server != null) { "Hook server not started" }
        Files.createDirectories(hooksDir)
        val entries = CLAUDE_HOOK_EVENTS.joinToString(",\n") { event ->
            val url = "http://127.0.0.1:$port/hook/$token/$sessionId/${event.name}"
            """    "${event.name}": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "curl.exe -s -m 2 -X POST --data-binary \"@-\" $url",
            "timeout": 5
          }
        ]
      }
    ]"""
        }
        val content = "{\n  \"hooks\": {\n$entries\n  }\n}\n"
        val file = hooksDir.resolve("$sessionId.json")
        Files.writeString(file, content, StandardCharsets.UTF_8)
        return file
    }

    fun claudeLaunchLine(command: String, settingsPath: Path, family: ShellFamily): String {
        val rawPath = settingsPath.toAbsolutePath().toString()
        val quoted = when (family) {
            ShellFamily.CMD -> "\"$rawPath\""
            ShellFamily.BASH -> "'${rawPath.replace("'", "'\\''")}'"
            ShellFamily.POWERSHELL -> "'${rawPath.replace("'", "''")}'"
        }
        return "$command --settings $quoted"
    }

    fun codexLaunchLine(command: String, family: ShellFamily): String = when (family) {
        ShellFamily.CMD ->
            "$command -c \"%AGENT_DESK_CODEX_HOOKS%\" & curl.exe -s -m 2 -d SessionEnd %AGENT_DESK_HOOK_URL% >nul"
        ShellFamily.BASH ->
            "$command -c \"\$AGENT_DESK_CODEX_HOOKS\"; curl.exe -s -m 2 -d SessionEnd \"\$AGENT_DESK_HOOK_URL\" >/dev/null"
        ShellFamily.POWERSHELL ->
            "try { $command -c \$env:AGENT_DESK_CODEX_HOOKS } finally { curl.exe -s -m 2 -d SessionEnd \$env:AGENT_DESK_HOOK_URL | Out-Null }"
    }

    fun agyLaunchLine(command: String, family: ShellFamily): String = when (family) {
        ShellFamily.CMD ->
            "set \"AGENT_DESK_AGY_URL=%AGENT_DESK_AGY_HOOK_URL%\" & $command & set \"AGENT_DESK_AGY_URL=\" & curl.exe -s -m 2 -X POST %AGENT_DESK_AGY_HOOK_URL%/SessionEnd >nul"
        ShellFamily.BASH ->
            "AGENT_DESK_AGY_URL=\"\$AGENT_DESK_AGY_HOOK_URL\" $command; curl.exe -s -m 2 -X POST \"\$AGENT_DESK_AGY_HOOK_URL/SessionEnd\" >/dev/null"
        ShellFamily.POWERSHELL ->
            "try { \$env:AGENT_DESK_AGY_URL = \$env:AGENT_DESK_AGY_HOOK_URL; $command } finally { Remove-Item Env:AGENT_DESK_AGY_URL -ErrorAction SilentlyContinue; curl.exe -s -m 2 -X POST \$env:AGENT_DESK_AGY_HOOK_URL/SessionEnd | Out-Null }"
    }

    private fun handleExchange(exchange: HttpExchange) {
        try {
            val bodyBytes = exchange.requestBody.use { stream ->
                val buf = ByteArray(MAX_BODY_BYTES + 1)
                var total = 0
                while (total < buf.size) {
                    val read = stream.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                if (total <= MAX_BODY_BYTES) buf.copyOf(total) else ByteArray(0)
            }
            exchange.sendResponseHeaders(204, -1)
            exchange.close()

            if (!exchange.requestMethod.equals("POST", ignoreCase = true)) return
            val path = exchange.requestURI.rawPath ?: return
            val match = URL_REGEX.matchEntire(path) ?: return
            val reqToken = match.groupValues[1]
            if (!MessageDigest.isEqual(reqToken.toByteArray(), token.toByteArray())) return

            val sessionId = match.groupValues[2]
            val seg3 = match.groupValues[3]
            val seg4 = match.groupValues[4]
            val body = String(bodyBytes, StandardCharsets.UTF_8)

            val event = when {
                seg3 == "codex" && seg4.isEmpty() -> parseCodexEvent(body)
                seg3 == "agy" && seg4.isNotEmpty() -> AgyPluginManager.parseAgyEvent(seg4, body)
                seg4.isEmpty() -> parseClaudeEvent(seg3, body)
                else -> null
            } ?: return

            onEvent(sessionId, event)
        } catch (_: Exception) {
            runCatching { exchange.close() }
        }
    }

    companion object {
        private const val MAX_BODY_BYTES = 64 * 1024
        private val URL_REGEX = Regex("^/hook/([0-9a-f]{32})/([A-Za-z0-9-]{1,64})/([A-Za-z]+)(?:/([A-Za-z]+))?$")

        val CLAUDE_HOOK_EVENTS = listOf(
            AgentHookEvent.SessionStart,
            AgentHookEvent.UserPromptSubmit,
            AgentHookEvent.PostToolUse,
            AgentHookEvent.Notification,
            AgentHookEvent.Stop,
            AgentHookEvent.SessionEnd,
        )

        val CODEX_HOOK_EVENTS = listOf(
            AgentHookEvent.SessionStart,
            AgentHookEvent.UserPromptSubmit,
            AgentHookEvent.PermissionRequest,
            AgentHookEvent.PostToolUse,
            AgentHookEvent.Stop,
            AgentHookEvent.PreToolUse,
            AgentHookEvent.PreCompact,
            AgentHookEvent.PostCompact,
            AgentHookEvent.SubagentStart,
            AgentHookEvent.SubagentStop,
            AgentHookEvent.Interrupt,
            AgentHookEvent.SessionEnd,
        )

        private val SYNC_CODEX_EVENTS = setOf(AgentHookEvent.SessionEnd, AgentHookEvent.Interrupt)
        private val COMPACT_CODEX_EVENTS = setOf(AgentHookEvent.PreCompact, AgentHookEvent.PostCompact)

        private fun codexHookCommand(marker: String): String =
            "\$null = @(\$input); curl.exe -s -m 2 -d $marker \$env:AGENT_DESK_HOOK_URL"

        private fun codexHook(event: AgentHookEvent, marker: String): String {
            val timeoutPart = if (event in SYNC_CODEX_EVENTS) ",timeout=3" else ""
            return "{type='command',command='${codexHookCommand(marker)}'$timeoutPart}"
        }

        private fun codexHookGroups(event: AgentHookEvent): String {
            return if (event in COMPACT_CODEX_EVENTS) {
                listOf("manual", "auto").joinToString(",") { t ->
                    "{matcher='$t',hooks=[${codexHook(event, "${event.name}:$t")}]}"
                }
            } else {
                "{hooks=[${codexHook(event, event.name)}]}"
            }
        }

        /** 与原版 Electron 1.9.2 逐字一致，避免 Codex 重复要求信任 */
        val CODEX_HOOKS_TOML: String =
            "hooks={${CODEX_HOOK_EVENTS.joinToString(",") { "${it.name}=[${codexHookGroups(it)}]" }}}"

        private fun generateToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun parseClaudeEvent(name: String, body: String): AgentEvent? {
            val event = CLAUDE_HOOK_EVENTS.find { it.name == name } ?: return null
            val notifType = if (event == AgentHookEvent.Notification) {
                runCatching {
                    Json.parseToJsonElement(body).jsonObject["notification_type"]?.jsonPrimitive?.content
                }.getOrNull()
            } else {
                null
            }
            return AgentEvent(agent = AgentKind.CLAUDE, name = event, notificationType = notifType)
        }

        fun parseCodexEvent(body: String): AgentEvent? {
            val parts = body.trim().split(':')
            val eventName = parts.firstOrNull() ?: return null
            val event = CODEX_HOOK_EVENTS.find { it.name == eventName } ?: return null
            val trigger = parts.getOrNull(1)?.takeIf { it == "manual" || it == "auto" }
            return AgentEvent(agent = AgentKind.CODEX, name = event, trigger = trigger)
        }
    }
}
