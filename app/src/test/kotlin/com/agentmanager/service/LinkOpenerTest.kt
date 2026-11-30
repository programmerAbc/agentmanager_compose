package com.agentmanager.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LinkOpenerTest {
    @Test
    fun `finds relative path with Chinese characters and Chinese prefix using display column`(@TempDir tempDir: Path) {
        val target = tempDir.resolve("app_super/.doc/产品交互视觉设计稿/index.html")
        Files.createDirectories(target.parent)
        Files.writeString(target, "<html></html>")

        val line = "· 请双击打开 app_super/.doc/产品交互视觉设计稿/index.html"
        val offsets = LinkOpener.buildDisplayColumnOffsets(line)
        val pathStartIdx = line.indexOf("app_super")
        val cjkIdx = line.indexOf("产品")
        val htmlIdx = line.indexOf("index.html")

        assertEquals(target.normalize().toString(), LinkOpener.findExistingPathAt(line, offsets[pathStartIdx], tempDir.toString()))
        assertEquals(target.normalize().toString(), LinkOpener.findExistingPathAt(line, offsets[cjkIdx] + 1, tempDir.toString()))
        assertEquals(target.normalize().toString(), LinkOpener.findExistingPathAt(line, offsets[htmlIdx] + 3, tempDir.toString()))
    }

    @Test
    fun `finds path immediately after Chinese colon`(@TempDir tempDir: Path) {
        val target = tempDir.resolve("app_super/.doc/requirement/LN-508CA建行/2-2.产品交互视觉设计.md")
        Files.createDirectories(target.parent)
        Files.writeString(target, "# doc")

        val line = "· 变更说明：app_super/.doc/requirement/LN-508CA建行/2-2.产品交互视觉设计.md"
        val offsets = LinkOpener.buildDisplayColumnOffsets(line)
        val mdIdx = line.indexOf("2-2")

        val found = LinkOpener.findExistingPathAt(line, offsets[mdIdx], tempDir.toString())
        assertNotNull(found)
        assertEquals(target.normalize().toString(), found)
    }

    @Test
    fun `finds two-line TUI-wrapped Chinese path when clicking either line`(@TempDir tempDir: Path) {
        val target = tempDir.resolve("app_super/.doc/评审/EBZP-42北研设备端功能调整-扫描结果-日志评审.md")
        Files.createDirectories(target.parent)
        Files.writeString(target, "# review")

        val line1 = "  · 日志评审：.doc/评审/EBZP-42北研设备端功能调整-扫描结果-"
        val line2 = "  日志评审.md"

        val offsets1 = LinkOpener.buildDisplayColumnOffsets(line1)
        val clickColLine1 = offsets1[line1.indexOf("EBZP")]
        val foundFromLine1 = LinkOpener.findExistingPathInLines(null, line1, line2, clickColLine1, tempDir.toString())
        assertEquals(target.normalize().toString(), foundFromLine1)

        val offsets2 = LinkOpener.buildDisplayColumnOffsets(line2)
        val clickColLine2 = offsets2[line2.indexOf(".md")]
        val foundFromLine2 = LinkOpener.findExistingPathInLines(line1, line2, null, clickColLine2, tempDir.toString())
        assertEquals(target.normalize().toString(), foundFromLine2)
    }
}
