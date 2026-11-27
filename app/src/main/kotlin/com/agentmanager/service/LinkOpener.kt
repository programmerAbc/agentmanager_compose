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

    // 匹配 Windows 绝对路径或相对路径（可带 :line / :line:col / #L20）
    private val PATH_TOKEN_REGEX = Regex("""(?:[A-Za-z]:[\\/][^\s"'<>|()\[\]]+|[A-Za-z0-9._-]+(?:[\\/][A-Za-z0-9._-]+)+(?::\d+(?::\d+)?)?(?:#L\d+)?|[A-Za-z0-9._-]+\.[A-Za-z0-9]{1,8}(?::\d+(?::\d+)?)?(?:#L\d+)?)""")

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

    /** 从终端一行文本的指定列位置提取存在的本机文件路径 */
    fun findExistingPathAt(lineText: String, col: Int, projectDir: String): String? {
        if (lineText.isBlank() || col < 0) return null
        val baseDir = runCatching { Paths.get(projectDir) }.getOrNull() ?: return null
        for (match in PATH_TOKEN_REGEX.findAll(lineText)) {
            if (col in match.range) {
                val candidate = stripLineSuffix(match.value.trimEnd('.', ',', ';', ':', ')', ']', '}'))
                if (candidate.startsWith("\\\\") || candidate.startsWith("//")) continue
                val resolved = runCatching {
                    val p = Paths.get(candidate)
                    if (p.isAbsolute) p.normalize() else baseDir.resolve(p).normalize()
                }.getOrNull() ?: continue
                if (Files.exists(resolved)) {
                    return resolved.toString()
                }
            }
        }
        return null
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
