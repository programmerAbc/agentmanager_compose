package com.agentmanager.service

import com.agentmanager.model.AgentEvent
import com.agentmanager.model.AgentHookEvent
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AgentStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets

class AgentStatusTrackerTest {
    @Test
    fun `tracks claude lifecycle and M20 keypress transitions`() {
        val tracker = AgentStatusTracker()
        val pid = "proj-1"

        tracker.handleEvent(pid, AgentEvent(AgentKind.CLAUDE, AgentHookEvent.SessionStart))
        assertEquals(AgentStatus.READY, tracker.get(pid)?.status)

        tracker.handleEvent(pid, AgentEvent(AgentKind.CLAUDE, AgentHookEvent.UserPromptSubmit))
        assertEquals(AgentStatus.WORKING, tracker.get(pid)?.status)

        tracker.handleEvent(pid, AgentEvent(AgentKind.CLAUDE, AgentHookEvent.Notification, notificationType = "permission_prompt"))
        assertEquals(AgentStatus.WAITING, tracker.get(pid)?.status)

        // 导航键和鼠标上报不解除等待确认
        tracker.markInput(pid, "\u001B[B".toByteArray(StandardCharsets.US_ASCII))
        assertEquals(AgentStatus.WAITING, tracker.get(pid)?.status)
        tracker.markInput(pid, "\u001B[<0;10;5M".toByteArray(StandardCharsets.US_ASCII))
        assertEquals(AgentStatus.WAITING, tracker.get(pid)?.status)

        // 回车或字母输入视为已处理 → 工作中
        tracker.markInput(pid, "\r".toByteArray(StandardCharsets.US_ASCII))
        assertEquals(AgentStatus.WORKING, tracker.get(pid)?.status)

        // Stop → 已完成；切换查看 → 就绪
        tracker.handleEvent(pid, AgentEvent(AgentKind.CLAUDE, AgentHookEvent.Stop))
        assertEquals(AgentStatus.DONE, tracker.get(pid)?.status)
        tracker.markViewed(pid)
        assertEquals(AgentStatus.READY, tracker.get(pid)?.status)

        tracker.handleEvent(pid, AgentEvent(AgentKind.CLAUDE, AgentHookEvent.SessionEnd))
        assertNull(tracker.get(pid))
    }

    @Test
    fun `tracks codex manual compact and agy user canceled`() {
        val tracker = AgentStatusTracker()
        tracker.markLaunched("p-codex", AgentKind.CODEX)
        assertEquals(AgentStatus.READY, tracker.get("p-codex")?.status)

        tracker.handleEvent("p-codex", AgentEvent(AgentKind.CODEX, AgentHookEvent.PreCompact, trigger = "manual"))
        assertEquals(AgentStatus.WORKING, tracker.get("p-codex")?.status)
        tracker.handleEvent("p-codex", AgentEvent(AgentKind.CODEX, AgentHookEvent.PostCompact, trigger = "manual"))
        assertEquals(AgentStatus.READY, tracker.get("p-codex")?.status)

        val agyCancel = AgyPluginManager.parseAgyEvent("Stop", """{"terminationReason":"USER_CANCELED"}""")
        assertEquals(AgentHookEvent.Interrupt, agyCancel?.name)
        val agyAsk = AgyPluginManager.parseAgyEvent("PreToolUse", """{"toolCall":{"name":"ask_question"}}""")
        assertEquals(AgentHookEvent.PermissionRequest, agyAsk?.name)
    }
}
