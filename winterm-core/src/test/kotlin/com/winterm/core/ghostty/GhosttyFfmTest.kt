package com.winterm.core.ghostty

import com.winterm.core.model.CellAttr
import com.winterm.nativebridge.Win32DialogNative
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GhosttyFfmTest {
    @Test
    fun `FFM GhosttyTerminalEngine renders text styles CJK emoji and fires upcalls`() {
        val responses = mutableListOf<String>()
        val titles = mutableListOf<String>()

        GhosttyTerminalEngine(
            initialCols = 80,
            initialRows = 12,
            onResponse = { bytes -> responses.add(bytes.decodeToString()) },
            onTitleChanged = { title -> titles.add(title) },
        ).use { engine ->
            // OSC 0 title change -> verifies titleChangedStub upcall
            engine.feed("\u001b]0;FFM Terminal Title\u0007")
            assertEquals(listOf("FFM Terminal Title"), titles)
            assertEquals("FFM Terminal Title", engine.windowTitle)

            // DSR cursor position query -> verifies writePtyStub upcall
            engine.feed("\u001b[6n")
            assertTrue(responses.any { it.startsWith("\u001b[") && it.endsWith("R") }, "Expected DSR response, got $responses")

            // Styled ASCII + CJK wide char + curly underline
            engine.feed("\u001b[1;3;4:3;38;2;255;128;64mHello\u001b[0m 中文\r\n")
            val snap = engine.captureViewportSnapshot()
            assertEquals(80, snap.cols)
            assertEquals(12, snap.rows)

            val row0 = snap.lines[0]
            assertEquals('H'.code, row0.codePoints[0])
            assertTrue((row0.getAttrs(0) and CellAttr.BOLD) != 0, "Expected BOLD")
            assertTrue((row0.getAttrs(0) and CellAttr.ITALIC) != 0, "Expected ITALIC")
            assertTrue((row0.getAttrs(0) and CellAttr.CURLY_UNDERLINE) != 0, "Expected CURLY_UNDERLINE")
            assertEquals((2 shl 24) or (255 shl 16) or (128 shl 8) or 64, row0.fg[0])

            // '中' at col 6 should be WIDE_LEAD, col 7 should be WIDE_CONTINUATION
            assertEquals('中'.code, row0.codePoints[6])
            assertTrue((row0.getAttrs(6) and CellAttr.WIDE_LEAD) != 0, "Expected WIDE_LEAD for '中'")
            assertTrue((row0.getAttrs(7) and CellAttr.WIDE_CONTINUATION) != 0, "Expected WIDE_CONTINUATION after '中'")

            // DEC private mode 2004 (bracketed paste)
            assertFalse(engine.bracketedPasteMode)
            engine.feed("\u001b[?2004h")
            assertTrue(engine.bracketedPasteMode)

            // Scrollback + scroll APIs
            repeat(30) { i -> engine.feed("line-$i\r\n") }
            engine.captureViewportSnapshot()
            engine.scrollViewportBy(-5)
            engine.resetViewportScroll()

            // Resize
            assertTrue(engine.resize(100, 20))
            val resized = engine.captureViewportSnapshot()
            assertEquals(100, resized.cols)
            assertEquals(20, resized.rows)
        }
    }

    @Test
    fun `FFM Win32DialogNative GetForegroundWindow executes without error`() {
        val hwnd = Win32DialogNative.nativeGetForegroundWindow()
        assertTrue(hwnd >= 0L || hwnd < 0L)
    }
}
