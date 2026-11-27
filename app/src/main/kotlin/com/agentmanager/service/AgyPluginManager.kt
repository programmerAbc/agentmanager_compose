package com.agentmanager.service

import com.agentmanager.model.AgentEvent
import com.agentmanager.model.AgentHookEvent
import com.agentmanager.model.AgentKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * AGY（Antigravity CLI）状态上报插件管理（与 Electron 1.8.1+ 规范完全一致）。
 */
object AgyPluginManager {
    const val PLUGIN_NAME = "agentmanager"
    private val WAITING_TOOLS = setOf("ask_question", "ask_permission")
    private val REPORTED_EVENTS = setOf(
        "SessionStart", "PreInvocation", "PreToolUse", "PostToolUse", "Stop", "SessionEnd",
    )
    private const val SCRIPT_NAME = "report.cmd"

    private val REPORT_SCRIPT = listOf(
        "@echo off",
        "rem AgentManager status hook for agy. Reports only when AGENT_DESK_AGY_URL is set",
        "rem (agy launched from the AgentManager button); otherwise it just answers agy.",
        "if defined AGENT_DESK_AGY_URL curl.exe -s -m 2 -X POST --data-binary @- \"%AGENT_DESK_AGY_URL%/%~1\" >nul 2>&1",
        "if /i \"%~1\"==\"PreToolUse\" (echo {\"decision\":\"allow\"}) else (echo {})",
        "",
    ).joinToString("\r\n")

    private val HOOKS_JSON = """
{
  "$PLUGIN_NAME": {
    "SessionStart": [
      {
        "type": "command",
        "command": ".\\$SCRIPT_NAME SessionStart",
        "timeout": 5
      }
    ],
    "PreInvocation": [
      {
        "type": "command",
        "command": ".\\$SCRIPT_NAME PreInvocation",
        "timeout": 5
      }
    ],
    "PreToolUse": [
      {
        "matcher": "ask_question|ask_permission",
        "hooks": [
          {
            "type": "command",
            "command": ".\\$SCRIPT_NAME PreToolUse",
            "timeout": 5
          }
        ]
      }
    ],
    "PostToolUse": [
      {
        "matcher": "ask_question|ask_permission",
        "hooks": [
          {
            "type": "command",
            "command": ".\\$SCRIPT_NAME PostToolUse",
            "timeout": 5
          }
        ]
      }
    ],
    "Stop": [
      {
        "type": "command",
        "command": ".\\$SCRIPT_NAME Stop",
        "timeout": 5
      }
    ]
  }
}
    """.trimIndent()

    private val MANIFEST_JSON = """
{
  "name": "$PLUGIN_NAME",
  "description": "AgentManager 工作状态上报（仅对通过 AgentManager「启动 AGY」按钮启动的会话生效）"
}
    """.trimIndent()

    val pluginFiles: Map<String, String> = mapOf(
        "plugin.json" to MANIFEST_JSON,
        "hooks.json" to HOOKS_JSON,
        SCRIPT_NAME to REPORT_SCRIPT,
    )

    fun defaultPluginDir(): Path =
        Paths.get(System.getProperty("user.home"), ".gemini", "config", "plugins", PLUGIN_NAME)

    /** 仅在文件内容变化时写入，避免触发 agy 无谓重载 */
    fun ensurePlugin(pluginDir: Path = defaultPluginDir()) {
        Files.createDirectories(pluginDir)
        for ((name, content) in pluginFiles) {
            val file = pluginDir.resolve(name)
            val existing = runCatching { Files.readString(file, StandardCharsets.UTF_8) }.getOrNull()
            if (existing != content) {
                Files.writeString(file, content, StandardCharsets.UTF_8)
            }
        }
    }

    fun parseAgyEvent(eventName: String, body: String): AgentEvent? {
        if (eventName !in REPORTED_EVENTS) return null
        val payload = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
        return when (eventName) {
            "PreToolUse", "PostToolUse" -> {
                val toolName = extractToolName(payload) ?: return null
                if (toolName !in WAITING_TOOLS) return null
                AgentEvent(
                    agent = AgentKind.AGY,
                    name = if (eventName == "PreToolUse") AgentHookEvent.PermissionRequest else AgentHookEvent.PostToolUse,
                )
            }
            "Stop" -> {
                val reason = payload?.get("terminationReason")?.jsonPrimitive?.content
                AgentEvent(
                    agent = AgentKind.AGY,
                    name = if (reason == "USER_CANCELED") AgentHookEvent.Interrupt else AgentHookEvent.Stop,
                )
            }
            else -> {
                val mapped = runCatching { AgentHookEvent.valueOf(eventName) }.getOrNull() ?: return null
                AgentEvent(agent = AgentKind.AGY, name = mapped)
            }
        }
    }

    private fun extractToolName(payload: JsonObject?): String? {
        val toolCall = payload?.get("toolCall") as? JsonObject ?: return null
        return runCatching { toolCall["name"]?.jsonPrimitive?.content }.getOrNull()
    }
}
