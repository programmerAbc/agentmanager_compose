package com.agentmanager.model

import kotlinx.serialization.Serializable

@Serializable
data class Project(
    val id: String,
    val name: String,
    val path: String,
    val createdAt: Long,
    val lastOpenedAt: Long? = null,
    val starred: Boolean = false,
)

@Serializable
data class WindowState(
    val x: Int? = null,
    val y: Int? = null,
    val width: Int = 1380,
    val height: Int = 880,
    val maximized: Boolean = false,
)

enum class SidebarGroup(val id: String, val label: String) {
    ACTIVE("active", "活跃"),
    STARRED("starred", "收藏"),
    PROJECTS("projects", "项目");

    companion object {
        fun fromId(id: String): SidebarGroup? = entries.find { it.id == id }
    }
}

enum class CursorStyle(val id: String, val label: String) {
    BAR("bar", "竖线"),
    UNDERLINE("underline", "下划线"),
    BLOCK("block", "方块");

    companion object {
        fun fromId(id: String): CursorStyle = entries.find { it.id == id } ?: BAR
    }
}

enum class ShellId(val id: String, val label: String) {
    AUTO("auto", "自动"),
    PWSH("pwsh", "PowerShell 7"),
    POWERSHELL("powershell", "Windows PowerShell"),
    CMD("cmd", "命令提示符"),
    GITBASH("gitbash", "Git Bash");

    companion object {
        fun fromId(id: String): ShellId = entries.find { it.id == id } ?: AUTO
    }
}

enum class ShellFamily {
    POWERSHELL,
    CMD,
    BASH,
}

data class ShellInfo(
    val id: ShellId,
    val path: String?,
    val family: ShellFamily,
)

enum class ThemeMode {
    LIGHT,
    BLACK,
    DARK;

    companion object {
        const val DEFAULT_SEED = "#D97757"
        const val SEED_WHITE = "#FFFFFF"
        const val SEED_BLACK = "#000000"

        fun of(seed: String): ThemeMode = when (seed.uppercase()) {
            SEED_WHITE -> LIGHT
            SEED_BLACK -> BLACK
            else -> DARK
        }
    }
}

data class AuroraConfig(
    val undulate: Float = 1.00f,
    val curtain: Float = 0.85f,
    val depth: Float = 0.58f,
    val intensity: Float = 0.78f,
    val speed: Float = 1.00f,
) {
    companion object {
        val Default = AuroraConfig()
    }
}

@Serializable
data class AppSettings(
    val version: Int = 1,
    val gitPanelExpanded: Boolean? = null,
    val sidebarWidth: Int = DEFAULT_SIDEBAR_WIDTH,
    val fontSize: Int = DEFAULT_FONT_SIZE,
    val fontFamily: String = DEFAULT_FONT_FAMILY,
    val lineHeight: Double = DEFAULT_LINE_HEIGHT,
    val cursorStyle: String = CursorStyle.BAR.id,
    val shell: String = ShellId.AUTO.id,
    val themeSeed: String = ThemeMode.DEFAULT_SEED,
    val auroraUndulate: Double = DEFAULT_AURORA_UNDULATE,
    val auroraCurtain: Double = DEFAULT_AURORA_CURTAIN,
    val auroraDepth: Double = DEFAULT_AURORA_DEPTH,
    val auroraIntensity: Double = DEFAULT_AURORA_INTENSITY,
    val auroraSpeed: Double = DEFAULT_AURORA_SPEED,
    val pointerRevealEnabled: Boolean = true,
    val liquidGlassEnabled: Boolean = true,
    val claudeCommand: String = DEFAULT_CLAUDE_COMMAND,
    val codexCommand: String = DEFAULT_CODEX_COMMAND,
    val agyCommand: String = DEFAULT_AGY_COMMAND,
    val collapsedGroups: List<String> = emptyList(),
    val lastProjectId: String? = null,
    val window: WindowState? = null,
) {
    val cursorStyleEnum: CursorStyle get() = CursorStyle.fromId(cursorStyle)
    val shellEnum: ShellId get() = ShellId.fromId(shell)
    val themeMode: ThemeMode get() = ThemeMode.of(themeSeed)
    val auroraConfig: AuroraConfig
        get() = AuroraConfig(
            undulate = auroraUndulate.toFloat(),
            curtain = auroraCurtain.toFloat(),
            depth = auroraDepth.toFloat(),
            intensity = auroraIntensity.toFloat(),
            speed = auroraSpeed.toFloat(),
        )

    fun sanitized(): AppSettings {
        val validGroups = collapsedGroups.mapNotNull { SidebarGroup.fromId(it)?.id }.distinct()
        val cleanSeed = if (THEME_SEED_REGEX.matches(themeSeed)) themeSeed.uppercase() else ThemeMode.DEFAULT_SEED
        val cleanFont = if (fontFamily.isNotBlank() && fontFamily.length <= 100) fontFamily.trim() else DEFAULT_FONT_FAMILY
        return copy(
            version = 1,
            sidebarWidth = sidebarWidth.coerceIn(MIN_SIDEBAR_WIDTH, MAX_SIDEBAR_WIDTH),
            fontSize = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
            fontFamily = cleanFont,
            lineHeight = lineHeight.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT),
            cursorStyle = CursorStyle.fromId(cursorStyle).id,
            shell = ShellId.fromId(shell).id,
            themeSeed = cleanSeed,
            auroraUndulate = auroraUndulate.coerceIn(0.0, 1.6),
            auroraCurtain = auroraCurtain.coerceIn(0.0, 1.5),
            auroraDepth = auroraDepth.coerceIn(0.35, 0.82),
            auroraIntensity = auroraIntensity.coerceIn(0.35, 1.25),
            auroraSpeed = auroraSpeed.coerceIn(0.2, 2.5),
            claudeCommand = claudeCommand.trim().ifEmpty { DEFAULT_CLAUDE_COMMAND },
            codexCommand = codexCommand.trim().ifEmpty { DEFAULT_CODEX_COMMAND },
            agyCommand = agyCommand.trim().ifEmpty { DEFAULT_AGY_COMMAND },
            collapsedGroups = validGroups,
        )
    }

    companion object {
        const val DEFAULT_SIDEBAR_WIDTH = 272
        const val MIN_SIDEBAR_WIDTH = 210
        const val DEFAULT_AURORA_UNDULATE = 1.00
        const val DEFAULT_AURORA_CURTAIN = 0.85
        const val DEFAULT_AURORA_DEPTH = 0.58
        const val DEFAULT_AURORA_INTENSITY = 0.78
        const val DEFAULT_AURORA_SPEED = 1.00
        const val MAX_SIDEBAR_WIDTH = 440
        const val DEFAULT_FONT_SIZE = 15
        const val MIN_FONT_SIZE = 8
        const val MAX_FONT_SIZE = 32
        const val DEFAULT_LINE_HEIGHT = 1.15
        const val MIN_LINE_HEIGHT = 1.0
        const val MAX_LINE_HEIGHT = 1.6
        const val DEFAULT_FONT_FAMILY = "Maple Mono NF CN"
        const val DEFAULT_CLAUDE_COMMAND = "claude --permission-mode bypassPermissions"
        const val DEFAULT_CODEX_COMMAND = "codex --dangerously-bypass-approvals-and-sandbox"
        const val DEFAULT_AGY_COMMAND = "agy --dangerously-skip-permissions"
        val THEME_SEED_REGEX = Regex("^#[0-9a-fA-F]{6}$")
    }
}

enum class AgentKind(val id: String, val label: String) {
    CLAUDE("claude", "Claude"),
    CODEX("codex", "Codex"),
    AGY("agy", "AGY");

    companion object {
        fun fromId(id: String): AgentKind? = entries.find { it.id == id }
    }
}

enum class AgentStatus(val label: String) {
    NONE(""),
    READY("就绪"),
    WORKING("工作中…"),
    WAITING("等待确认"),
    DONE("已完成");

    val isBusy: Boolean get() = this == WORKING || this == WAITING
}

data class AgentState(
    val agent: AgentKind,
    val status: AgentStatus,
) {
    fun displayLabel(): String = when (status) {
        AgentStatus.NONE -> ""
        else -> "${agent.label} ${status.label}"
    }
}

enum class AgentHookEvent {
    SessionStart,
    UserPromptSubmit,
    PreInvocation,
    PreToolUse,
    PostToolUse,
    PermissionRequest,
    Notification,
    PreCompact,
    PostCompact,
    SubagentStart,
    SubagentStop,
    Stop,
    Interrupt,
    SessionEnd,
}

data class AgentEvent(
    val agent: AgentKind,
    val name: AgentHookEvent,
    val notificationType: String? = null,
    val trigger: String? = null, // "manual" | "auto"
)

enum class TerminalState {
    IDLE,
    RUNNING,
    EXITED,
}

enum class RepoBranchState {
    BRANCH,
    UNBORN,
    DETACHED,
    ERROR,
}

data class RepositoryBranch(
    val id: String,
    val relativePath: String,
    val branch: String? = null,
    val shortOid: String? = null,
    val state: RepoBranchState = RepoBranchState.BRANCH,
    val dirtyCount: Int? = null,
    val stagedCount: Int = 0,
    val modifiedCount: Int = 0,
    val untrackedCount: Int = 0,
    val error: String? = null,
    val lastSuccessAt: Long? = null,
)

enum class GitScanState {
    SCANNING,
    READY,
    PARTIAL,
    ERROR,
    MISSING_GIT,
}

enum class GitMonitorState {
    WATCHING,
    POLLING,
}

data class GitSnapshot(
    val projectId: String,
    val revision: Long = 0,
    val scanState: GitScanState = GitScanState.SCANNING,
    val monitorState: GitMonitorState = GitMonitorState.WATCHING,
    val scannedDirectories: Int = 0,
    val skippedPaths: List<String> = emptyList(),
    val error: String? = null,
    val repositories: List<RepositoryBranch> = emptyList(),
    val checkedAt: Long? = null,
)
