package com.agentmanager.service

import com.agentmanager.model.AgentKind
import com.agentmanager.model.AppSettings
import com.agentmanager.model.Project
import com.agentmanager.model.ShellFamily
import com.agentmanager.model.TerminalState
import com.winterm.ui.TerminalSession
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class ManagedTerminal(
    val projectId: String,
    val session: TerminalSession,
    val shellFamily: ShellFamily,
    @Volatile var state: TerminalState = TerminalState.RUNNING,
    @Volatile var exitCode: Int? = null,
)

/**
 * 保活终端会话管理器：
 * - 每个项目对应一个保活的 TerminalSession，切换项目不关闭；
 * - 结束终端 / 移除项目 / 退出应用时释放 ConPTY 与 Job Object 进程树；
 * - 负责按 Shell 家族拼装并发送 Claude / Codex / AGY 启动命令。
 */
class TerminalSessionManager(
    private val hookServer: HookServer,
    private val agentStatusTracker: AgentStatusTracker,
    private val onStateChanged: () -> Unit,
) : Closeable {

    private val sessions = ConcurrentHashMap<String, ManagedTerminal>()

    fun get(projectId: String): ManagedTerminal? = sessions[projectId]

    fun hasTerminal(projectId: String): Boolean = sessions.containsKey(projectId)

    fun isRunning(projectId: String): Boolean = sessions[projectId]?.state == TerminalState.RUNNING

    fun runningCount(): Int = sessions.values.count { it.state == TerminalState.RUNNING }

    fun openOrGet(project: Project, settings: AppSettings): ManagedTerminal {
        val existing = sessions[project.id]
        if (existing != null && existing.state == TerminalState.RUNNING) {
            return existing
        }
        if (existing != null) {
            end(project.id)
        }
        val resolvedShell = ShellDetector.resolve(settings.shellEnum)
        val env = ShellDetector.buildTerminalEnvironment(
            shell = resolvedShell,
            hookEnv = hookServer.envFor(project.id),
        )
        lateinit var managed: ManagedTerminal
        val session = TerminalSession(
            commandLine = resolvedShell.buildCommandLine(),
            workingDirectory = project.path,
            environment = env,
            onProcessExit = { code ->
                if (sessions[project.id] === managed) {
                    managed.state = TerminalState.EXITED
                    managed.exitCode = code
                    agentStatusTracker.clear(project.id)
                    onStateChanged()
                }
            },
            onUserInput = { bytes ->
                agentStatusTracker.markInput(project.id, bytes)
            },
        )
        managed = ManagedTerminal(
            projectId = project.id,
            session = session,
            shellFamily = resolvedShell.family,
            state = TerminalState.RUNNING,
        )
        sessions[project.id] = managed
        onStateChanged()
        return managed
    }

    fun launchAgent(project: Project, agent: AgentKind, settings: AppSettings): Result<Unit> = runCatching {
        if (agentStatusTracker.isRunning(project.id)) {
            return@runCatching
        }
        val wasNew = !isRunning(project.id)
        val managed = openOrGet(project, settings)

        val baseCmd = when (agent) {
            AgentKind.CLAUDE -> settings.claudeCommand.trim()
            AgentKind.CODEX -> settings.codexCommand.trim()
            AgentKind.AGY -> settings.agyCommand.trim()
        }
        val firstWord = baseCmd.split(Regex("\\s+")).firstOrNull()?.lowercase().orEmpty()
        val shouldHook = hookServer.isReady && when (agent) {
            AgentKind.CLAUDE -> firstWord == "claude" || firstWord == "claude.exe" || firstWord == "claude.cmd"
            AgentKind.CODEX -> firstWord == "codex" || firstWord == "codex.exe" || firstWord == "codex.cmd"
            AgentKind.AGY -> firstWord == "agy" || firstWord == "agy.exe" || firstWord == "agy.cmd"
        }

        val lineToRun = if (shouldHook) {
            when (agent) {
                AgentKind.CLAUDE -> {
                    val file = hookServer.writeClaudeSettings(project.id)
                    hookServer.claudeLaunchLine(baseCmd, file, managed.shellFamily)
                }
                AgentKind.CODEX -> {
                    agentStatusTracker.markLaunched(project.id, AgentKind.CODEX)
                    hookServer.codexLaunchLine(baseCmd, managed.shellFamily)
                }
                AgentKind.AGY -> {
                    AgyPluginManager.ensurePlugin()
                    agentStatusTracker.markLaunched(project.id, AgentKind.AGY)
                    hookServer.agyLaunchLine(baseCmd, managed.shellFamily)
                }
            }
        } else {
            baseCmd
        }

        // 若刚新建终端，稍等片刻让 Shell 初始化后再写入命令
        if (wasNew) {
            Thread {
                runCatching { Thread.sleep(350L) }
                if (sessions[project.id] === managed && managed.state == TerminalState.RUNNING) {
                    managed.session.sendRawCommand("$lineToRun\r")
                }
            }.apply { isDaemon = true }.start()
        } else {
            managed.session.sendRawCommand("$lineToRun\r")
        }
    }

    fun end(projectId: String) {
        val removed = sessions.remove(projectId) ?: return
        agentStatusTracker.clear(projectId)
        onStateChanged()
        Thread({
            runCatching { removed.session.close() }
        }, "agentmanager-pty-close-$projectId").apply { isDaemon = true }.start()
    }

    override fun close() {
        val all = sessions.values.toList()
        sessions.clear()
        if (all.isEmpty()) return
        val latch = CountDownLatch(all.size)
        for (m in all) {
            agentStatusTracker.clear(m.projectId)
            Thread({
                try {
                    runCatching { m.session.close() }
                } finally {
                    latch.countDown()
                }
            }, "agentmanager-pty-shutdown-${m.projectId}").apply { isDaemon = true }.start()
        }
        // 并行关闭全部终端（每个均绑定 Windows Job Object KILL_ON_JOB_CLOSE），最多等待 800ms
        runCatching { latch.await(800L, TimeUnit.MILLISECONDS) }
    }
}
