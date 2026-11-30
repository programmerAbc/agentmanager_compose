package com.agentmanager.service

import java.awt.Desktop
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * 安全的链接与本机文件路径打开器（对应 M15 规则）：
 * - 拒绝网络共享路径（UNC / 带主机名的 file://）；
 * - 可执行脚本/程序仅在资源管理器中定位，不直接执行；
 * - 无关联程序的文件也改为定位。
 */
object LinkOpener {
    private val ALLOWED_PROTOCOLS = setOf("http", "https", "vscode", "vscode-insiders", "cursor", "windsurf")
    private val EXECUTABLE_EXTENSIONS = setOf(
        "exe", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse", "wsf", "wsh",
        "msi", "msp", "msc", "scr", "pif", "com", "cpl", "lnk", "reg", "hta", "jar",
    )

    // 匹配 Windows 绝对路径或相对路径（支持中文/Unicode 目录与文件名，可带 :line / :line:col / #L20）
    private val PATH_TOKEN_REGEX = Regex(
        """(?:[A-Za-z]:[\\/][^\s"'<>|()\[\]{}，。；！？、“”‘’（）【】《》]+|[^\s"'<>|()\[\]{}:：，。；！？、“”‘’（）【】《》]+(?:[\\/][^\s"'<>|()\[\]{}，。；！？、“”‘’（）【】《》]+)+(?::\d+(?::\d+)?)?(?:#L\d+)?|[^\s"'<>|()\[\]{}:：，。；！？、“”‘’（）【】《》/\\]+\.[A-Za-z0-9]{1,8}(?::\d+(?::\d+)?)?(?:#L\d+)?)"""
    )

    fun openUrl(rawUrl: String): Result<Unit> = runCatching {
        val url = if (rawUrl.startsWith("www.", ignoreCase = true)) "https://$rawUrl" else rawUrl.trim()
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase() ?: error("不支持的链接协议")
        if (scheme == "file") {
            if (!uri.host.isNullOrBlank()) error("安全限制：拒绝打开网络位置")
            val filePath = Paths.get(uri)
            return openLocalPath(filePath.toString())
        }
        if (scheme !in ALLOWED_PROTOCOLS) {
            error("不支持的协议：$scheme")
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri)
                return@runCatching
            }
        } catch (_: Exception) {
            // fallback
        }
        ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start()
    }

    fun openLocalPath(rawPath: String): Result<Unit> = runCatching {
        val cleaned = stripLineSuffix(rawPath.trim())
        if (cleaned.startsWith("\\\\") || cleaned.startsWith("//")) {
            error("安全限制：拒绝打开网络路径")
        }
        val path = Paths.get(cleaned).toAbsolutePath().normalize()
        if (!Files.exists(path)) {
            error("文件或目录不存在：$path")
        }
        val ext = path.fileName?.toString()?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (!Files.isDirectory(path) && ext in EXECUTABLE_EXTENSIONS) {
            revealInExplorer(path)
            return@runCatching
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(path.toFile())
                return@runCatching
            }
        } catch (_: Exception) {
            // 无关联程序时改为定位
        }
        revealInExplorer(path)
    }

    fun openDirectoryInExplorer(dirPath: String): Result<Unit> = runCatching {
        val path = Paths.get(dirPath).toAbsolutePath().normalize()
        if (!Files.exists(path)) error("目录不存在：$path")
        ProcessBuilder("explorer.exe", path.toString()).start()
    }

    fun revealInExplorer(path: Path) {
        if (Files.isDirectory(path)) {
            ProcessBuilder("explorer.exe", path.toString()).start()
        } else {
            ProcessBuilder("explorer.exe", "/select,", path.toString()).start()
        }
    }

    /** 从终端一行文本的指定显示列位置提取存在的本机文件路径（正确处理中文/宽字符 2 列宽度映射） */
    fun findExistingPathAt(lineText: String, col: Int, projectDir: String): String? {
        if (lineText.isBlank() || col < 0) return null
        val baseDir = runCatching { Paths.get(projectDir) }.getOrNull() ?: return null
        val colOffsets = buildDisplayColumnOffsets(lineText)
        for (match in PATH_TOKEN_REGEX.findAll(lineText)) {
            val startCol = colOffsets[match.range.first]
            val endColExclusive = colOffsets[match.range.last + 1]
            if (col in startCol until endColExclusive) {
                val resolved = resolveCandidatePath(match.value, baseDir)
                if (resolved != null) return resolved
            }
        }
        return null
    }

    /**
     * 支持跨行折行路径（包括终端软折行与 AGY/Claude TUI 自行断行+缩进的长路径，例如：
     *   Line 0: `· 日志评审：.doc/评审/EBZP-42北研设备端功能调整-扫描结果-`
     *   Line 1: `  日志评审.md`
     * 点击第一行或第二行任意位置均可完整拼出并打开对应文件）。
     */
    fun findExistingPathInLines(
        prevLine: String?,
        currentLine: String,
        nextLine: String?,
        col: Int,
        projectDir: String,
    ): String? {
        // 1. 先尝试当前单行精确命中
        findExistingPathAt(currentLine, col, projectDir)?.let { return it }

        val baseDir = runCatching { Paths.get(projectDir) }.getOrNull() ?: return null

        // 2. 当前行 + 下一行拼接（用户点击的是折行路径的前半段）
        if (!nextLine.isNullOrBlank()) {
            val curTrimEnd = currentLine.trimEnd()
            val nextTrimStart = nextLine.trimStart()
            if (curTrimEnd.isNotEmpty() && nextTrimStart.isNotEmpty()) {
                val stitched = curTrimEnd + nextTrimStart
                val colOffsets = buildDisplayColumnOffsets(stitched)
                val curEndCol = colOffsets[curTrimEnd.length]
                if (col in 0 until curEndCol) {
                    for (match in PATH_TOKEN_REGEX.findAll(stitched)) {
                        val startCol = colOffsets[match.range.first]
                        val endColExclusive = colOffsets[match.range.last + 1]
                        if (col in startCol until endColExclusive && match.range.last >= curTrimEnd.length) {
                            resolveCandidatePath(match.value, baseDir)?.let { return it }
                        }
                    }
                }
            }
        }

        // 3. 上一行 + 当前行拼接（用户点击的是折行路径的后半段）
        if (!prevLine.isNullOrBlank()) {
            val prevTrimEnd = prevLine.trimEnd()
            val leadingSpaces = currentLine.length - currentLine.trimStart().length
            val curTrimStart = currentLine.substring(leadingSpaces)
            if (prevTrimEnd.isNotEmpty() && curTrimStart.isNotEmpty() && col >= leadingSpaces) {
                val stitched = prevTrimEnd + curTrimStart
                val colOffsets = buildDisplayColumnOffsets(stitched)
                val mappedCol = colOffsets[prevTrimEnd.length] + (col - leadingSpaces)
                for (match in PATH_TOKEN_REGEX.findAll(stitched)) {
                    val startCol = colOffsets[match.range.first]
                    val endColExclusive = colOffsets[match.range.last + 1]
                    if (mappedCol in startCol until endColExclusive && match.range.first < prevTrimEnd.length) {
                        resolveCandidatePath(match.value, baseDir)?.let { return it }
                    }
                }
            }
        }

        return null
    }

    private fun resolveCandidatePath(rawMatch: String, baseDir: Path): String? {
        val candidate = stripLineSuffix(rawMatch.trimEnd('.', ',', ';', ':', ')', ']', '}', '。', '，', '；', '：'))
        if (candidate.isBlank() || candidate.startsWith("\\\\") || candidate.startsWith("//")) return null
        val p = runCatching { Paths.get(candidate) }.getOrNull() ?: return null
        val direct = runCatching {
            if (p.isAbsolute) p.normalize() else baseDir.resolve(p).normalize()
        }.getOrNull()
        if (direct != null && Files.exists(direct)) {
            return direct.toString()
        }
        // 多仓库工作区兜底：如果相对路径位于第一层子目录下（如 app_super/.doc/...），也自动解析命中
        if (!p.isAbsolute && Files.isDirectory(baseDir)) {
            runCatching {
                Files.newDirectoryStream(baseDir).use { stream ->
                    for (child in stream) {
                        if (!Files.isDirectory(child)) continue
                        val name = child.fileName?.toString() ?: continue
                        if (name.startsWith(".") || name == "node_modules" || name == "build") continue
                        val sub = child.resolve(p).normalize()
                        if (Files.exists(sub)) return sub.toString()
                    }
                }
            }
        }
        return null
    }

    /** 为字符串每个 UTF-16 下标计算对应的终端显示列偏移（中文/全角/Emoji 占 2 列，ASCII 占 1 列） */
    internal fun buildDisplayColumnOffsets(text: String): IntArray {
        val offsets = IntArray(text.length + 1)
        var col = 0
        var i = 0
        while (i < text.length) {
            offsets[i] = col
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val width = displayWidthOf(cp)
            if (charCount == 2 && i + 1 < text.length) {
                offsets[i + 1] = col
            }
            col += width
            i += charCount
        }
        offsets[text.length] = col
        return offsets
    }

    private fun displayWidthOf(cp: Int): Int {
        if (cp < 0x20 || cp == 0x7F) return 0
        if (cp < 0x7F) return 1
        // 常见 CJK、全角符号与 Emoji 宽字符（占 2 终端列）
        return when {
            cp in 0x1100..0x115F -> 2
            cp in 0x2E80..0xA4CF && cp != 0x303F -> 2
            cp in 0xAC00..0xD7A3 -> 2
            cp in 0xF900..0xFAFF -> 2
            cp in 0xFE10..0xFE19 -> 2
            cp in 0xFE30..0xFE6F -> 2
            cp in 0xFF00..0xFF60 -> 2
            cp in 0xFFE0..0xFFE6 -> 2
            cp in 0x1F300..0x1FAFF -> 2
            cp in 0x20000..0x3FFFD -> 2
            else -> 1
        }
    }

    fun stripLineSuffix(raw: String): String {
        var s = raw
        val hashIdx = s.indexOf("#L")
        if (hashIdx > 0) s = s.substring(0, hashIdx)
        // Strip :line or :line:col (keep drive letter C:)
        val colonMatch = Regex(""":\d+(?::\d+)?$""").find(s)
        if (colonMatch != null && colonMatch.range.first > 1) {
            s = s.substring(0, colonMatch.range.first)
        }
        return s
    }
}
