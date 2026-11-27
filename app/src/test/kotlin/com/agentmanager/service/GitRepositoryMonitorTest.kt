package com.agentmanager.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class GitRepositoryMonitorTest {
    @Test
    fun `parsePorcelainStatus preserves leading space and counts staged, modified, untracked`() {
        // 首行以空格开头 " M a.txt" 严禁被 trim()
        val raw = " M a.txt\u0000M  b.txt\u0000MM c.txt\u0000?? new.txt\u0000!! ignored.log\u0000"
        val counts = GitRepositoryMonitor.parsePorcelainStatus(raw)
        assertEquals(4, counts.total)
        assertEquals(2, counts.staged)
        assertEquals(2, counts.modified)
        assertEquals(1, counts.untracked)
    }

    @Test
    fun `parsePorcelainStatus returns zero for clean output`() {
        val counts = GitRepositoryMonitor.parsePorcelainStatus("")
        assertEquals(DirtyCounts(0, 0, 0, 0), counts)
    }

    @Test
    fun `ensurePlugin writes report cmd with CRLF and valid hooks json`(@TempDir tempDir: Path) {
        AgyPluginManager.ensurePlugin(tempDir)
        val cmd = Files.readString(tempDir.resolve("report.cmd"))
        val hooks = Files.readString(tempDir.resolve("hooks.json"))
        assertTrue(cmd.contains("\r\n"))
        assertTrue(cmd.contains("AGENT_DESK_AGY_URL"))
        assertTrue(hooks.contains("ask_question|ask_permission"))
    }
}
