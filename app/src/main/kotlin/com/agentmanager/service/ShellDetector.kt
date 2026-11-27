package com.agentmanager.service

import com.agentmanager.model.ShellFamily
import com.agentmanager.model.ShellId
import com.agentmanager.model.ShellInfo
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

data class ResolvedShell(
    val id: ShellId,
    val file: String,
    val args: List<String>,
    val family: ShellFamily,
    val extraEnv: Map<String, String> = emptyMap(),
) {
    fun buildCommandLine(): String {
        val quotedFile = if (file.contains(' ') && !file.startsWith("\"")) "\"$file\"" else file
        return if (args.isEmpty()) quotedFile else "$quotedFile ${args.joinToString(" ")}"
    }
}

object ShellDetector {
    fun detectAll(): List<ShellInfo> {
        val pwsh = findPwsh()
        val powershell = findWindowsPowerShell()
        val cmd = findCmd()
        val gitbash = findGitBash()
        val autoPath = pwsh ?: powershell
        val autoFamily = ShellFamily.POWERSHELL
        return listOf(
            ShellInfo(ShellId.AUTO, autoPath, autoFamily),
            ShellInfo(ShellId.PWSH, pwsh, ShellFamily.POWERSHELL),
            ShellInfo(ShellId.POWERSHELL, powershell, ShellFamily.POWERSHELL),
            ShellInfo(ShellId.CMD, cmd, ShellFamily.CMD),
            ShellInfo(ShellId.GITBASH, gitbash, ShellFamily.BASH),
        )
    }

    fun resolve(id: ShellId): ResolvedShell {
        when (id) {
            ShellId.CMD -> findCmd()?.let {
                return ResolvedShell(ShellId.CMD, it, emptyList(), ShellFamily.CMD)
            }
            ShellId.GITBASH -> findGitBash()?.let {
                return ResolvedShell(
                    id = ShellId.GITBASH,
                    file = it,
                    args = listOf("--login", "-i"),
                    family = ShellFamily.BASH,
                    extraEnv = mapOf("CHERE_INVOKING" to "1"),
                )
            }
            ShellId.POWERSHELL -> findWindowsPowerShell()?.let {
                return ResolvedShell(ShellId.POWERSHELL, it, listOf("-NoLogo"), ShellFamily.POWERSHELL)
            }
            ShellId.PWSH -> findPwsh()?.let {
                return ResolvedShell(ShellId.PWSH, it, listOf("-NoLogo"), ShellFamily.POWERSHELL)
            }
            ShellId.AUTO -> Unit
        }
        findPwsh()?.let {
            return ResolvedShell(ShellId.PWSH, it, listOf("-NoLogo"), ShellFamily.POWERSHELL)
        }
        return ResolvedShell(
            id = ShellId.POWERSHELL,
            file = findWindowsPowerShell() ?: "powershell.exe",
            args = listOf("-NoLogo"),
            family = ShellFamily.POWERSHELL,
        )
    }

    /**
     * 构造终端子进程环境变量：
     * - 继承系统环境，剥离父 Claude Code 会话标记（以及来自 Claude Code 的 NO_COLOR）；
     * - 设置 TERM / COLORTERM / FORCE_HYPERLINK=1（若未显式设置）；
     * - 合并 shell 额外变量（如 CHERE_INVOKING）与 hooks 环境变量。
     */
    fun buildTerminalEnvironment(
        shell: ResolvedShell,
        hookEnv: Map<String, String>,
    ): Map<String, String> {
        val base = System.getenv()
        val launchedFromClaude = base.keys.any { it.equals("CLAUDECODE", ignoreCase = true) }
        val result = LinkedHashMap<String, String>(base.size + 8)
        for ((k, v) in base) {
            val upper = k.uppercase()
            if (upper == "CLAUDECODE" ||
                upper == "CLAUDE_PID" ||
                upper == "CLAUDE_CODE_CHILD_SESSION" ||
                upper == "CLAUDE_CODE_ENTRYPOINT" ||
                upper.startsWith("CLAUDE_CODE_SESSION_") ||
                upper.startsWith("CLAUDE_CODE_MESSAGING_")
            ) {
                continue
            }
            if (launchedFromClaude && upper == "NO_COLOR") {
                continue
            }
            result[k] = v
        }
        result["TERM"] = "xterm-256color"
        result["COLORTERM"] = "truecolor"
        if (result.keys.none { it.equals("FORCE_HYPERLINK", ignoreCase = true) }) {
            result["FORCE_HYPERLINK"] = "1"
        }
        for ((k, v) in shell.extraEnv) {
            result[k] = v
        }
        for ((k, v) in hookEnv) {
            result[k] = v
        }
        return result
    }

    fun findInPath(exe: String): String? {
        val pathEnv = System.getenv("PATH") ?: return null
        for (raw in pathEnv.split(';')) {
            val dir = raw.trim().trim('"')
            if (dir.isEmpty()) continue
            val candidate = runCatching { Paths.get(dir, exe) }.getOrNull() ?: continue
            if (existsNoFollow(candidate)) return candidate.toString()
        }
        return null
    }

    private fun findPwsh(): String? {
        return findInPath("pwsh.exe")
            ?: existingPath(Paths.get(programFiles(), "PowerShell", "7", "pwsh.exe"))
            ?: System.getenv("LOCALAPPDATA")?.let {
                existingPath(Paths.get(it, "Microsoft", "WindowsApps", "pwsh.exe"))
            }
    }

    private fun findWindowsPowerShell(): String? {
        return existingPath(Paths.get(systemRoot(), "System32", "WindowsPowerShell", "v1.0", "powershell.exe"))
            ?: findInPath("powershell.exe")
    }

    private fun findCmd(): String? {
        val comSpec = System.getenv("ComSpec")?.takeIf { it.isNotBlank() }?.let { Paths.get(it) }
        return (comSpec?.let { existingPath(it) })
            ?: existingPath(Paths.get(systemRoot(), "System32", "cmd.exe"))
    }

    private fun findGitBash(): String? {
        val candidates = mutableListOf(
            Paths.get(programFiles(), "Git", "bin", "bash.exe"),
            Paths.get(System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)", "Git", "bin", "bash.exe"),
        )
        System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let {
            candidates.add(Paths.get(it, "Programs", "Git", "bin", "bash.exe"))
        }
        findInPath("git.exe")?.let { git ->
            val dir = Paths.get(git).parent
            if (dir != null) {
                candidates.add(dir.resolve("..").resolve("bin").resolve("bash.exe").normalize())
                candidates.add(dir.resolve("..").resolve("..").resolve("bin").resolve("bash.exe").normalize())
            }
        }
        for (c in candidates) {
            existingPath(c)?.let { return it }
        }
        return null
    }

    private fun existingPath(path: Path): String? = if (existsNoFollow(path)) path.toString() else null

    /** WindowsApps 执行别名需使用 NOFOLLOW_LINKS 判定存在 */
    private fun existsNoFollow(path: Path): Boolean = runCatching {
        Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.exists(path)
    }.getOrDefault(false)

    private fun systemRoot(): String = System.getenv("SystemRoot") ?: "C:\\Windows"
    private fun programFiles(): String = System.getenv("ProgramFiles") ?: "C:\\Program Files"
}
