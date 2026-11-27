package com.agentmanager.service

import com.agentmanager.model.AgentEvent
import com.agentmanager.model.AgentHookEvent
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AgentState
import com.agentmanager.model.AgentStatus
import java.nio.charset.StandardCharsets

/**
 * 各项目终端的 AI 助手工作状态机（完整复刻 M8 / M10 / M19 / M20 / M23 规则）。
 */
class AgentStatusTracker(
    private val onStateChanged: (projectId: String, state: AgentState?) -> Unit = { _, _ -> },
) {
    private val states = LinkedHashMap<String, AgentState>()

    @Synchronized
    fun get(projectId: String): AgentState? = states[projectId]

    @Synchronized
    fun snapshot(): Map<String, AgentState> = LinkedHashMap(states)

    @Synchronized
    fun isRunning(projectId: String): Boolean {
        val st = states[projectId] ?: return false
        return st.status != AgentStatus.NONE
    }

    /** 按钮启动 Codex / AGY 后立即进入「就绪」（它们的 SessionStart 在首轮对话才触发） */
    @Synchronized
    fun markLaunched(projectId: String, agent: AgentKind) {
        if (agent == AgentKind.CODEX || agent == AgentKind.AGY) {
            setState(projectId, AgentState(agent, AgentStatus.READY))
        }
    }

    @Synchronized
    fun clear(projectId: String) {
        if (states.remove(projectId) != null) {
            onStateChanged(projectId, null)
        }
    }

    @Synchronized
    fun handleEvent(projectId: String, event: AgentEvent) {
        val current = states[projectId]
        when (event.name) {
            AgentHookEvent.SessionStart -> {
                // Codex 在 resume/clear/compact 触发时不降级已有忙碌状态；首次启动为就绪
                if (current == null || current.agent != event.agent || current.status == AgentStatus.NONE) {
                    setState(projectId, AgentState(event.agent, AgentStatus.READY))
                }
            }
            AgentHookEvent.UserPromptSubmit,
            AgentHookEvent.PreInvocation,
            AgentHookEvent.PreToolUse,
            AgentHookEvent.PostToolUse,
            AgentHookEvent.PreCompact,
            -> {
                setState(projectId, AgentState(event.agent, AgentStatus.WORKING))
            }
            AgentHookEvent.PermissionRequest -> {
                setState(projectId, AgentState(event.agent, AgentStatus.WAITING))
            }
            AgentHookEvent.Notification -> {
                when (event.notificationType) {
                    "permission_prompt", "elicitation_dialog" ->
                        setState(projectId, AgentState(event.agent, AgentStatus.WAITING))
                    "idle_prompt" -> {
                        if (current?.status == AgentStatus.WORKING) {
                            setState(projectId, AgentState(event.agent, AgentStatus.READY))
                        }
                    }
                }
            }
            AgentHookEvent.PostCompact -> {
                if (event.trigger == "manual") {
                    setState(projectId, AgentState(event.agent, AgentStatus.READY))
                }
            }
            AgentHookEvent.Stop -> {
                setState(projectId, AgentState(event.agent, AgentStatus.DONE))
            }
            AgentHookEvent.Interrupt -> {
                setState(projectId, AgentState(event.agent, AgentStatus.READY))
            }
            AgentHookEvent.SessionEnd -> {
                clear(projectId)
            }
            AgentHookEvent.SubagentStart,
            AgentHookEvent.SubagentStop,
            -> {
                // 不改变主线程状态
            }
        }
    }

    /** 切换到该项目时，「已完成」视为已查看 → 就绪；「等待确认」不受影响 */
    @Synchronized
    fun markViewed(projectId: String) {
        val current = states[projectId] ?: return
        if (current.status == AgentStatus.DONE) {
            setState(projectId, current.copy(status = AgentStatus.READY))
        }
    }

    /**
     * M20：用户在终端里输入按键时的状态流转：
     * - 忽略焦点上报与鼠标上报序列；
     * - DONE → READY；
     * - WAITING → WORKING（方向键、Tab/Shift+Tab、Home/End/PgUp/PgDn 等仅移动选择的导航键除外）。
     */
    @Synchronized
    fun markInput(projectId: String, rawBytes: ByteArray) {
        if (rawBytes.isEmpty()) return
        val current = states[projectId] ?: return
        val data = String(rawBytes, StandardCharsets.UTF_8)
        if (isReportSequence(data)) return
        when (current.status) {
            AgentStatus.DONE -> setState(projectId, current.copy(status = AgentStatus.READY))
            AgentStatus.WAITING -> {
                if (!isNavigationKey(data)) {
                    setState(projectId, current.copy(status = AgentStatus.WORKING))
                }
            }
            else -> Unit
        }
    }

    private fun setState(projectId: String, next: AgentState) {
        if (states[projectId] != next) {
            states[projectId] = next
            onStateChanged(projectId, next)
        }
    }

    companion object {
        private val REPORT_SEQUENCE = Regex("^(\u001B\\[[IO]|\u001B\\[<\\d+;\\d+;\\d+[Mm]|\u001B\\[\\d+;\\d+;\\d+M)+$")
        private val NAVIGATION_KEY = Regex(
            "^(\t|\u001B\\[Z|\u001B\\[(\\d+;\\d+)?[ABCDHF]|\u001B[O][ABCDHF]|\u001B\\[[145678](;\\d+)?~)$",
        )

        fun isReportSequence(data: String): Boolean = REPORT_SEQUENCE.matches(data)
        fun isNavigationKey(data: String): Boolean = NAVIGATION_KEY.matches(data)
    }
}
