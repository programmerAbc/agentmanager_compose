package com.agentmanager

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.agentmanager.data.AppPaths
import com.agentmanager.data.ProjectStore
import com.agentmanager.data.SettingsStore
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AgentState
import com.agentmanager.model.AppSettings
import com.agentmanager.model.GitSnapshot
import com.agentmanager.model.Project
import com.agentmanager.model.ThemeMode
import com.agentmanager.model.WindowState
import com.agentmanager.service.AgentStatusTracker
import com.agentmanager.service.AotCacheManager
import com.agentmanager.service.GitRepositoryMonitor
import com.agentmanager.service.HookServer
import com.agentmanager.service.LinkOpener
import com.agentmanager.service.ShellDetector
import com.agentmanager.service.TerminalSessionManager
import com.agentmanager.ui.git.GitRepositoriesPanel
import com.agentmanager.ui.settings.AboutDialog
import com.agentmanager.ui.settings.ConfirmDialog
import com.agentmanager.ui.settings.RenameProjectDialog
import com.agentmanager.ui.settings.SettingsDialog
import com.agentmanager.ui.sidebar.ActiveList
import com.agentmanager.ui.sidebar.Sidebar
import com.agentmanager.ui.splash.SplashChoreographyOverlay
import com.agentmanager.ui.splash.SplashRevealState
import com.agentmanager.ui.terminal.TerminalArea
import androidx.compose.ui.graphics.toArgb
import com.agentmanager.ui.theme.AgentManagerTheme
import com.agentmanager.ui.theme.AmbientMeshBackground
import com.agentmanager.ui.theme.AppThemeFactory
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.GlassContainer
import com.agentmanager.ui.theme.LocalRevealPointer
import com.agentmanager.ui.theme.RevealPointerState
import com.agentmanager.ui.theme.createAppIconPainter
import com.agentmanager.ui.topbar.CustomTitleBarStrip
import com.agentmanager.ui.topbar.JbrTitleBarController
import com.agentmanager.ui.topbar.TopBar
import com.winterm.nativebridge.Win32DialogNative
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.Cursor
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.Window as AwtWindow
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent as AwtKeyEvent
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

fun main(args: Array<String>) {
    val aotTrainingMode = "--aot-train" in args
    val appPaths = AppPaths()
    appPaths.ensureDirectories()
    val settingsStore = SettingsStore(appPaths.settingsFile)
    val initialSettings = settingsStore.get()

    application {
        val savedWin = initialSettings.window
        val windowState = rememberWindowState(
            placement = if (!aotTrainingMode && savedWin?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
            size = if (aotTrainingMode) DpSize(400.dp, 300.dp) else DpSize((savedWin?.width ?: 1380).dp, (savedWin?.height ?: 880).dp),
            position = when {
                aotTrainingMode -> WindowPosition((-32000).dp, (-32000).dp)
                savedWin?.x != null && savedWin.y != null -> WindowPosition(savedWin.x.dp, savedWin.y.dp)
                else -> WindowPosition.Aligned(Alignment.Center)
            },
        )
        var settings by remember { mutableStateOf(initialSettings) }
        val themeBundle = remember(settings.themeSeed) { AppThemeFactory.create(settings.themeSeed) }
        val appIcon = remember(themeBundle.colorScheme.primary, themeBundle.colorScheme.onPrimary) {
            createAppIconPainter(
                bgRgb = themeBundle.colorScheme.primary.toArgb() and 0xFFFFFF,
                fgRgb = themeBundle.colorScheme.onPrimary.toArgb() and 0xFFFFFF,
            )
        }
        var projectStore by remember { mutableStateOf<ProjectStore?>(null) }
        var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
        var selectedProjectId by remember { mutableStateOf<String?>(initialSettings.lastProjectId) }
        val backendReady = remember { CompletableDeferred<Unit>() }
        var searchQuery by remember { mutableStateOf("") }
        var isSidebarSearchFocused by remember { mutableStateOf(false) }
        var isGitSearchFocused by remember { mutableStateOf(false) }
        var terminalStateVersion by remember { mutableIntStateOf(0) }
        var agentStates by remember { mutableStateOf<Map<String, AgentState>>(emptyMap()) }
        val activeList = remember { ActiveList(maxSize = 10) }
        var activeIds by remember { mutableStateOf<List<String>>(emptyList()) }
        var gitSnapshot by remember { mutableStateOf<GitSnapshot?>(null) }
        var toastMessage by remember { mutableStateOf<String?>(null) }

        var showSettingsDialog by remember { mutableStateOf(false) }
        var showAboutDialog by remember { mutableStateOf(false) }
        var renamingProject by remember { mutableStateOf<Project?>(null) }
        var removingProject by remember { mutableStateOf<Project?>(null) }
        var showExitConfirm by remember { mutableStateOf(false) }

        var splashReveal by remember { mutableStateOf(SplashRevealState()) }
        var targetBrandIconPosPx by remember { mutableStateOf<Offset?>(null) }
        var shells by remember { mutableStateOf<List<com.agentmanager.model.ShellInfo>>(emptyList()) }
        val searchFocusRequester = remember { FocusRequester() }

        fun showToast(msg: String) {
            toastMessage = msg
        }

        fun updateSettings(transform: (AppSettings) -> AppSettings) {
            settings = settingsStore.update(transform)
        }

        val agentStatusTracker = remember {
            AgentStatusTracker { pid, nextState ->
                SwingUtilities.invokeLater {
                    agentStates = if (nextState == null) {
                        agentStates - pid
                    } else {
                        agentStates + (pid to nextState)
                    }
                    val busy = nextState?.status?.isBusy == true
                    if (activeList.update(pid, busy)) {
                        activeIds = activeList.ids()
                    }
                }
            }
        }

        val hookServer = remember {
            HookServer(appPaths.agentHooksDir) { sessionId, event ->
                agentStatusTracker.handleEvent(sessionId, event)
            }
        }

        // 出窗后在 IO 线程并行加载 SQLite 与启动 HookServer，避免阻塞冷启动首次弹窗
        LaunchedEffect(Unit) {
            val (openedStore, loadedProjects) = withContext(Dispatchers.IO) {
                runCatching { hookServer.start() }
                val store = ProjectStore(appPaths.dbFile)
                val list = store.list()
                store to list
            }
            projectStore = openedStore
            projects = loadedProjects
            val savedId = initialSettings.lastProjectId
            val valid = savedId != null && loadedProjects.any { it.id == savedId }
            selectedProjectId = if (valid) savedId else loadedProjects.firstOrNull()?.id
            backendReady.complete(Unit)
        }

        val terminalManager = remember {
            TerminalSessionManager(
                hookServer = hookServer,
                agentStatusTracker = agentStatusTracker,
                onStateChanged = {
                    SwingUtilities.invokeLater { terminalStateVersion++ }
                },
            )
        }

        val gitMonitor = remember {
            GitRepositoryMonitor { snap ->
                SwingUtilities.invokeLater { gitSnapshot = snap }
            }
        }

        val exiting = remember { AtomicBoolean(false) }
        var activeWindowRef by remember { mutableStateOf<AwtWindow?>(null) }

        fun shutdownAndExit() {
            if (!exiting.compareAndSet(false, true)) return
            val isMax = windowState.placement == WindowPlacement.Maximized
            val pos = windowState.position
            val x = (pos as? WindowPosition.Absolute)?.x?.value?.toInt()
            val y = (pos as? WindowPosition.Absolute)?.y?.value?.toInt()
            runCatching {
                settingsStore.update {
                    it.copy(
                        lastProjectId = selectedProjectId,
                        window = WindowState(
                            x = if (isMax) it.window?.x else x,
                            y = if (isMax) it.window?.y else y,
                            width = if (isMax) (it.window?.width ?: 1380) else windowState.size.width.value.toInt().coerceAtLeast(760),
                            height = if (isMax) (it.window?.height ?: 880) else windowState.size.height.value.toInt().coerceAtLeast(520),
                            maximized = isMax,
                        ),
                    )
                }
            }
            // 立刻隐藏窗口（0ms 体感瞬退），后台线程并行释放全部 ConPTY 与资源
            runCatching { activeWindowRef?.isVisible = false }
            val storeToClose = projectStore
            Thread({
                runCatching { gitMonitor.close() }
                runCatching { terminalManager.close() }
                runCatching { hookServer.close() }
                runCatching { storeToClose?.close() }
                SwingUtilities.invokeLater { exitApplication() }
            }, "agentmanager-shutdown").apply { isDaemon = true }.start()
        }

        fun requestExit() {
            if (terminalManager.runningCount() > 0) {
                showExitConfirm = true
            } else {
                shutdownAndExit()
            }
        }

        LaunchedEffect(toastMessage) {
            if (toastMessage != null) {
                delay(2800L)
                toastMessage = null
            }
        }

        // Project Leyden AOT 缓存训练模式：完成真实首帧渲染与后台初始化后自动优雅退出（不改动用户窗口配置）
        if (aotTrainingMode) {
            LaunchedEffect(Unit) {
                runCatching { backendReady.await() }
                delay(1200L)
                runCatching { activeWindowRef?.isVisible = false }
                val storeToClose = projectStore
                withContext(Dispatchers.IO) {
                    runCatching { gitMonitor.close() }
                    runCatching { terminalManager.close() }
                    runCatching { hookServer.close() }
                    runCatching { storeToClose?.close() }
                }
                exitApplication()
                kotlin.system.exitProcess(0)
            }
        } else {
            LaunchedEffect(Unit) {
                AotCacheManager.ensureAotCacheAsync()
            }
        }

        Window(
            onCloseRequest = ::requestExit,
            state = windowState,
            title = AppPaths.APP_NAME,
            icon = appIcon,
            undecorated = aotTrainingMode,
            focusable = !aotTrainingMode,
        ) {
            val hostWindow = this.window
            activeWindowRef = hostWindow

            // 接入 JBR 25 原生自定义标题栏（支持 Win11 圆角/阴影/Aero Snap/Snap Layouts）
            val titleBarController = remember(hostWindow) {
                JbrTitleBarController.attach(
                    frame = hostWindow,
                    darkControls = themeBundle.mode != ThemeMode.LIGHT,
                )
            }

            // 同步原生窗口控制按钮明暗与 Windows 11 DWM 边框/标题栏主题色
            LaunchedEffect(titleBarController, themeBundle.mode, themeBundle.windowCanvasBackground, themeBundle.colorScheme.onSurface, themeBundle.dwmBorderRgb) {
                titleBarController.setDarkControls(themeBundle.mode != ThemeMode.LIGHT)
                delay(40L)
                Win32DialogNative.applyTitleBarTheme(
                    windowTitle = AppPaths.APP_NAME,
                    darkMode = themeBundle.mode != ThemeMode.LIGHT,
                    captionRgb = themeBundle.windowCanvasBackground.toArgb() and 0xFFFFFF,
                    textRgb = themeBundle.colorScheme.onSurface.toArgb() and 0xFFFFFF,
                    borderRgb = themeBundle.dwmBorderRgb,
                )
            }

            val selectedProject = remember(projects, selectedProjectId) {
                projects.find { it.id == selectedProjectId }
            }

            LaunchedEffect(selectedProjectId, projectStore) {
                val pid = selectedProjectId
                val store = projectStore
                if (pid != null && store != null) {
                    agentStatusTracker.markViewed(pid)
                    store.touch(pid)
                    updateSettings { it.copy(lastProjectId = pid) }
                }
            }

            DisposableEffect(hostWindow, selectedProject, showSettingsDialog, showAboutDialog, renamingProject, removingProject, showExitConfirm) {
                val kfm = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                val dispatcher = KeyEventDispatcher { awt ->
                    if (!hostWindow.isActive || awt.id != AwtKeyEvent.KEY_PRESSED) {
                        return@KeyEventDispatcher false
                    }
                    if (awt.keyCode == AwtKeyEvent.VK_ESCAPE) {
                        when {
                            showSettingsDialog -> { showSettingsDialog = false; return@KeyEventDispatcher true }
                            showAboutDialog -> { showAboutDialog = false; return@KeyEventDispatcher true }
                            renamingProject != null -> { renamingProject = null; return@KeyEventDispatcher true }
                            removingProject != null -> { removingProject = null; return@KeyEventDispatcher true }
                            showExitConfirm -> { showExitConfirm = false; return@KeyEventDispatcher true }
                        }
                    }
                    if (awt.isControlDown && awt.isShiftDown && awt.keyCode == AwtKeyEvent.VK_F) {
                        if (!showSettingsDialog && !showAboutDialog) {
                            runCatching { searchFocusRequester.requestFocus() }
                        }
                        return@KeyEventDispatcher true
                    }
                    if (awt.isControlDown && !awt.isShiftDown && !awt.isAltDown) {
                        when (awt.keyCode) {
                            AwtKeyEvent.VK_COMMA -> {
                                showSettingsDialog = !showSettingsDialog
                                return@KeyEventDispatcher true
                            }
                            AwtKeyEvent.VK_EQUALS, AwtKeyEvent.VK_PLUS, AwtKeyEvent.VK_ADD -> {
                                updateSettings { it.copy(fontSize = (it.fontSize + 1).coerceAtMost(AppSettings.MAX_FONT_SIZE)) }
                                return@KeyEventDispatcher true
                            }
                            AwtKeyEvent.VK_MINUS, AwtKeyEvent.VK_SUBTRACT -> {
                                updateSettings { it.copy(fontSize = (it.fontSize - 1).coerceAtLeast(AppSettings.MIN_FONT_SIZE)) }
                                return@KeyEventDispatcher true
                            }
                            AwtKeyEvent.VK_0, AwtKeyEvent.VK_NUMPAD0 -> {
                                updateSettings { it.copy(fontSize = AppSettings.DEFAULT_FONT_SIZE) }
                                return@KeyEventDispatcher true
                            }
                        }
                    }
                    if (awt.keyCode == AwtKeyEvent.VK_F2 && !showSettingsDialog && !showAboutDialog) {
                        if (selectedProject != null) {
                            renamingProject = selectedProject
                            return@KeyEventDispatcher true
                        }
                    }
                    false
                }
                kfm.addKeyEventDispatcher(dispatcher)
                onDispose { kfm.removeKeyEventDispatcher(dispatcher) }
            }

            val folderPickerBusy = remember { AtomicBoolean(false) }

            fun pickAndAddProject() {
                if (!folderPickerBusy.compareAndSet(false, true)) return
                Win32DialogNative.pickFolderAsync(title = "选择项目目录") { dir ->
                    folderPickerBusy.set(false)
                    if (!dir.isNullOrBlank()) {
                        SwingUtilities.invokeLater {
                            val store = projectStore ?: return@invokeLater
                            val added = store.add(dir)
                            projects = store.list()
                            selectedProjectId = added.id
                        }
                    }
                }
            }

            fun copyToClipboard(text: String, successMsg: String) {
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                    showToast(successMsg)
                }.onFailure {
                    showToast("复制失败")
                }
            }

            fun launchAgentFor(projectId: String, agent: AgentKind) {
                val proj = projects.find { it.id == projectId } ?: return
                selectedProjectId = proj.id
                terminalManager.launchAgent(proj, agent, settings).onFailure { err ->
                    showToast("启动 ${agent.label} 失败：${err.message}")
                }
            }

            AgentManagerTheme(bundle = themeBundle) {
                val anyModalOpen = showSettingsDialog || showAboutDialog ||
                    renamingProject != null || removingProject != null || showExitConfirm
                val backdropBlur by animateDpAsState(
                    targetValue = if (anyModalOpen) 14.dp else 0.dp,
                    animationSpec = ExpressiveMotion.effectsSpring(),
                    label = "backdrop-blur",
                )

                val revealPointerState = remember { RevealPointerState() }
                revealPointerState.enabled = settings.pointerRevealEnabled
                revealPointerState.lightMode = themeBundle.mode == ThemeMode.LIGHT

                CompositionLocalProvider(LocalRevealPointer provides revealPointerState) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(revealPointerState) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    when (ev.type) {
                                        PointerEventType.Move,
                                        PointerEventType.Enter,
                                        PointerEventType.Press,
                                        -> {
                                            val pos = ev.changes.firstOrNull()?.position
                                            if (pos != null) revealPointerState.positionInWindow = pos
                                        }
                                        PointerEventType.Exit -> {
                                            revealPointerState.positionInWindow = Offset.Unspecified
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                        },
                ) {
                    // 1. 主界面（Act 1-5 隐身等待布局坐标；Act 6 以左上角 Logo 为圆心羽化圆形展开揭幕；平时零额外离屏开销）
                    val workspaceModifier = Modifier
                        .fillMaxSize()
                        .then(if (backdropBlur > 0.5.dp) Modifier.blur(backdropBlur) else Modifier)
                        .then(
                            when {
                                splashReveal.isActive && !splashReveal.revealActive -> Modifier.alpha(0f)
                                splashReveal.revealActive -> Modifier
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        val r = splashReveal.revealRadiusPx.coerceAtLeast(1f)
                                        val innerR = (r - splashReveal.revealFeatherPx).coerceAtLeast(0f)
                                        val innerStop = (innerR / r).coerceIn(0f, 0.98f)
                                        val midStop = (innerStop + (1f - innerStop) * 0.48f).coerceIn(innerStop, 0.99f)
                                        drawRect(
                                            brush = Brush.radialGradient(
                                                colorStops = arrayOf(
                                                    0f to Color.Black,
                                                    innerStop to Color.Black,
                                                    midStop to Color.Black.copy(alpha = 0.68f),
                                                    1f to Color.Transparent,
                                                ),
                                                center = splashReveal.revealCenterPx,
                                                radius = r,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                else -> Modifier
                            },
                        )

                    Box(modifier = workspaceModifier) {
                        AmbientMeshBackground(bundle = themeBundle, aurora = settings.auroraConfig)

                        Column(modifier = Modifier.fillMaxSize()) {
                            if (titleBarController.supported) {
                                CustomTitleBarStrip(
                                    controller = titleBarController,
                                    appVersion = AppPaths.APP_VERSION,
                                    onOpenAbout = { showAboutDialog = true },
                                    onDoubleClickTitleBar = {
                                        windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                                            WindowPlacement.Floating
                                        } else {
                                            WindowPlacement.Maximized
                                        }
                                    },
                                    hideBrandForSplash = splashReveal.hideSidebarBrand,
                                    onBrandIconPositioned = { pos ->
                                        targetBrandIconPosPx = pos
                                    },
                                )
                            }

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                val isNarrowWindow = maxWidth <= 1160.dp
                                val gitPanelOpen = settings.gitPanelExpanded ?: !isNarrowWindow

                                LaunchedEffect(gitPanelOpen, selectedProject?.id, selectedProject?.path) {
                                    val proj = selectedProject
                                    if (gitPanelOpen && proj != null) {
                                        gitMonitor.startMonitoring(proj.id, proj.path)
                                    } else {
                                        gitMonitor.stopMonitoring()
                                        gitSnapshot = null
                                    }
                                }

                                @Suppress("UNUSED_VARIABLE")
                                val tv = terminalStateVersion
                                val runningIds = remember(projects, tv) {
                                    projects.map { it.id }.filter { terminalManager.isRunning(it) }.toSet()
                                }
                                val hasTerminalIds = remember(projects, tv) {
                                    projects.map { it.id }.filter { terminalManager.hasTerminal(it) }.toSet()
                                }

                                val sidebarWidthState = remember(settings.sidebarWidth) {
                                    mutableFloatStateOf(settings.sidebarWidth.toFloat())
                                }
                                val density = LocalDensity.current.density
                                val focusManager = LocalFocusManager.current

                                Row(modifier = Modifier.fillMaxSize()) {
                                    // 左侧毛玻璃导航抽屉（layout 阶段读宽，拖拽零重组）
                                    Sidebar(
                                        bundle = themeBundle,
                                        projects = projects,
                                        activeIds = activeIds,
                                        selectedProjectId = selectedProjectId,
                                        searchQuery = searchQuery,
                                        searchFocusRequester = searchFocusRequester,
                                        collapsedGroups = settings.collapsedGroups.toSet(),
                                        runningProjectIds = runningIds,
                                        hasTerminalProjectIds = hasTerminalIds,
                                        agentStates = agentStates,
                                        onSearchQueryChange = { searchQuery = it },
                                        onSearchFocusChanged = { isSidebarSearchFocused = it },
                                        onSearchEscapeToTerminal = { focusManager.clearFocus() },
                                        onSelectProject = { pid ->
                                            selectedProjectId = pid
                                            focusManager.clearFocus()
                                        },
                                        onAddProject = ::pickAndAddProject,
                                        onToggleGroup = { group ->
                                            updateSettings { cur ->
                                                val set = cur.collapsedGroups.toMutableSet()
                                                if (!set.add(group.id)) set.remove(group.id)
                                                cur.copy(collapsedGroups = set.toList())
                                            }
                                        },
                                        onToggleStar = { pid, starred ->
                                            val store = projectStore ?: return@Sidebar
                                            store.setStarred(pid, starred)
                                            projects = store.list()
                                        },
                                        onRemoveFromActive = { pid ->
                                            if (activeList.remove(pid)) {
                                                activeIds = activeList.ids()
                                            }
                                        },
                                        onLaunchAgent = { pid, agent -> launchAgentFor(pid, agent) },
                                        onRenameProject = { proj -> renamingProject = proj },
                                        onOpenInExplorer = { proj ->
                                            LinkOpener.openDirectoryInExplorer(proj.path).onFailure {
                                                showToast(it.message ?: "无法打开目录")
                                            }
                                        },
                                        onCopyPath = { proj -> copyToClipboard(proj.path, "已复制路径：${proj.path}") },
                                        onEndTerminal = { pid -> terminalManager.end(pid) },
                                        onRemoveProject = { proj -> removingProject = proj },
                                        onOpenSettings = { showSettingsDialog = true },
                                        onOpenAbout = { showAboutDialog = true },
                                        showBrandHeader = !titleBarController.supported,
                                        hideBrandForSplash = splashReveal.hideSidebarBrand,
                                        onBrandIconPositioned = { pos -> targetBrandIconPosPx = pos },
                                        modifier = Modifier.layout { measurable, constraints ->
                                            val w = sidebarWidthState.floatValue.dp.roundToPx()
                                                .coerceIn(constraints.minWidth, constraints.maxWidth)
                                            val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                            layout(w, placeable.height) { placeable.placeRelative(0, 0) }
                                        },
                                    )

                                    // 6dp 隐形拖拽条（窗口绝对坐标 + 悬停发光细线）
                                    val dividerHoverSource = remember { MutableInteractionSource() }
                                    val isDividerHovered by dividerHoverSource.collectIsHoveredAsState()
                                    var isDividerDragging by remember { mutableStateOf(false) }
                                    val resizeCursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }
                                    var dividerXInWindow by remember { mutableFloatStateOf(0f) }

                                    Box(
                                        modifier = Modifier
                                            .width(6.dp)
                                            .fillMaxHeight()
                                            .hoverable(dividerHoverSource)
                                            .pointerHoverIcon(resizeCursor)
                                            .onGloballyPositioned { coords ->
                                                dividerXInWindow = coords.positionInWindow().x
                                            }
                                            .pointerInput(density, sidebarWidthState) {
                                                awaitPointerEventScope {
                                                    var dragging = false
                                                    var startWindowX = 0f
                                                    var startWidthDp = 0f
                                                    while (true) {
                                                        val ev = awaitPointerEvent()
                                                        val change = ev.changes.firstOrNull() ?: continue
                                                        when (ev.type) {
                                                            PointerEventType.Press -> {
                                                                if (ev.buttons.isPrimaryPressed) {
                                                                    dragging = true
                                                                    isDividerDragging = true
                                                                    startWindowX = dividerXInWindow + change.position.x
                                                                    startWidthDp = sidebarWidthState.floatValue
                                                                    change.consume()
                                                                }
                                                            }
                                                            PointerEventType.Move -> {
                                                                if (dragging) {
                                                                    val curWindowX = dividerXInWindow + change.position.x
                                                                    val deltaDp = (curWindowX - startWindowX) / density
                                                                    sidebarWidthState.floatValue = (startWidthDp + deltaDp).coerceIn(
                                                                        AppSettings.MIN_SIDEBAR_WIDTH.toFloat(),
                                                                        AppSettings.MAX_SIDEBAR_WIDTH.toFloat(),
                                                                    )
                                                                    change.consume()
                                                                }
                                                            }
                                                            PointerEventType.Release -> {
                                                                if (dragging) {
                                                                    dragging = false
                                                                    isDividerDragging = false
                                                                    val finalWidth = sidebarWidthState.floatValue.roundToInt()
                                                                    updateSettings { it.copy(sidebarWidth = finalWidth) }
                                                                    change.consume()
                                                                }
                                                            }
                                                            else -> Unit
                                                        }
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isDividerHovered || isDividerDragging) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .fillMaxHeight(0.32f)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(
                                                        if (isDividerDragging) themeBundle.colorScheme.primary
                                                        else themeBundle.colorScheme.primary.copy(alpha = 0.55f),
                                                    ),
                                            )
                                        }
                                    }

                                    // 主工作区
                                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        TopBar(
                                            bundle = themeBundle,
                                            project = selectedProject,
                                            hasTerminal = selectedProject != null && selectedProject.id in hasTerminalIds,
                                            agentState = selectedProject?.let { agentStates[it.id] },
                                            gitPanelExpanded = gitPanelOpen,
                                            onLaunchAgent = { agent ->
                                                selectedProject?.let { launchAgentFor(it.id, agent) }
                                            },
                                            onEndTerminal = {
                                                selectedProject?.let { terminalManager.end(it.id) }
                                            },
                                            onOpenInExplorer = {
                                                selectedProject?.let { proj ->
                                                    LinkOpener.openDirectoryInExplorer(proj.path).onFailure {
                                                        showToast(it.message ?: "无法打开目录")
                                                    }
                                                }
                                            },
                                            onToggleGitPanel = {
                                                updateSettings { it.copy(gitPanelExpanded = !gitPanelOpen) }
                                            },
                                        )

                                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                            val inputBlocked = anyModalOpen ||
                                                (isNarrowWindow && gitPanelOpen) ||
                                                isSidebarSearchFocused ||
                                                isGitSearchFocused

                                            Row(modifier = Modifier.fillMaxSize()) {
                                                TerminalArea(
                                                    bundle = themeBundle,
                                                    project = selectedProject,
                                                    managedTerminal = selectedProject?.let { terminalManager.get(it.id) },
                                                    hostWindow = hostWindow,
                                                    settings = settings,
                                                    isTerminalInputEnabled = !inputBlocked,
                                                    onStartTerminal = {
                                                        selectedProject?.let { proj ->
                                                            runCatching { terminalManager.openOrGet(proj, settings) }
                                                                .onFailure { err -> showToast("启动终端失败：${err.message}") }
                                                        }
                                                    },
                                                    onLaunchAgent = { agent ->
                                                        selectedProject?.let { launchAgentFor(it.id, agent) }
                                                    },
                                                    onToast = ::showToast,
                                                    modifier = Modifier.weight(1f),
                                                )

                                                // 宽屏模式下平滑弹簧展开/收起的毛玻璃 Git 右栏
                                                AnimatedVisibility(
                                                    visible = !isNarrowWindow && gitPanelOpen && selectedProject != null,
                                                    enter = expandHorizontally(ExpressiveMotion.spatialSpring()) + fadeIn(ExpressiveMotion.effectsSpring()),
                                                    exit = shrinkHorizontally(ExpressiveMotion.effectsSpring()) + fadeOut(ExpressiveMotion.effectsSpring()),
                                                ) {
                                                    GitRepositoriesPanel(
                                                        bundle = themeBundle,
                                                        snapshot = gitSnapshot,
                                                        onRefresh = { gitMonitor.refreshNow() },
                                                        onClose = { updateSettings { it.copy(gitPanelExpanded = false) } },
                                                        onCopyBranch = { branch -> copyToClipboard(branch, "已复制分支：$branch") },
                                                        onSearchFocusChanged = { isGitSearchFocused = it },
                                                    )
                                                }
                                            }

                                            // 窄屏模式下 Git 浮层
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = isNarrowWindow && gitPanelOpen && selectedProject != null,
                                                enter = fadeIn(ExpressiveMotion.effectsSpring()),
                                                exit = fadeOut(ExpressiveMotion.effectsSpring()),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.45f))
                                                        .clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null,
                                                        ) {
                                                            updateSettings { it.copy(gitPanelExpanded = false) }
                                                        },
                                                    contentAlignment = Alignment.CenterEnd,
                                                ) {
                                                    GitRepositoriesPanel(
                                                        bundle = themeBundle,
                                                        snapshot = gitSnapshot,
                                                        onRefresh = { gitMonitor.refreshNow() },
                                                        onClose = { updateSettings { it.copy(gitPanelExpanded = false) } },
                                                        onCopyBranch = { branch -> copyToClipboard(branch, "已复制分支：$branch") },
                                                        onSearchFocusChanged = { isGitSearchFocused = it },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. 右下角毛玻璃 Toast 提示（弹簧滑入）
                    AnimatedVisibility(
                        visible = toastMessage != null,
                        enter = slideInVertically(ExpressiveMotion.spatialSpring()) { it / 2 } + fadeIn(ExpressiveMotion.effectsSpring()),
                        exit = slideOutVertically(ExpressiveMotion.effectsSpring()) { it / 2 } + fadeOut(ExpressiveMotion.effectsSpring()),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp),
                    ) {
                        toastMessage?.let { msg ->
                            GlassContainer(
                                bundle = themeBundle,
                                backgroundColor = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                )
                            }
                        }
                    }

                    // 3. 窗口内毛玻璃模态弹层（覆盖在实时高斯模糊的背景上）
                    if (showSettingsDialog) {
                        SettingsDialog(
                            bundle = themeBundle,
                            settings = settings,
                            shells = shells,
                            appPaths = appPaths,
                            onUpdateSettings = ::updateSettings,
                            onOpenDir = { dir ->
                                LinkOpener.openDirectoryInExplorer(dir).onFailure {
                                    showToast(it.message ?: "无法打开目录")
                                }
                            },
                            onDismiss = { showSettingsDialog = false },
                        )
                    }

                    if (showAboutDialog) {
                        AboutDialog(
                            bundle = themeBundle,
                            appPaths = appPaths,
                            onOpenDir = { dir ->
                                LinkOpener.openDirectoryInExplorer(dir).onFailure {
                                    showToast(it.message ?: "无法打开目录")
                                }
                            },
                            onDismiss = { showAboutDialog = false },
                        )
                    }

                    renamingProject?.let { proj ->
                        RenameProjectDialog(
                            bundle = themeBundle,
                            initialName = proj.name,
                            onConfirm = { newName ->
                                val store = projectStore
                                if (store != null) {
                                    store.rename(proj.id, newName)
                                    projects = store.list()
                                }
                                renamingProject = null
                            },
                            onDismiss = { renamingProject = null },
                        )
                    }

                    removingProject?.let { proj ->
                        ConfirmDialog(
                            bundle = themeBundle,
                            title = "移除项目",
                            message = "确定要从列表中移除「${proj.name}」吗？（不会删除磁盘上的目录；若终端正在运行将会被结束）",
                            confirmLabel = "移除",
                            isDestructive = true,
                            onConfirm = {
                                terminalManager.end(proj.id)
                                val store = projectStore
                                if (store != null) {
                                    store.remove(proj.id)
                                    projects = store.list()
                                }
                                activeList.retain(projects.map { it.id }.toSet())
                                activeIds = activeList.ids()
                                if (selectedProjectId == proj.id) {
                                    selectedProjectId = projects.firstOrNull()?.id
                                }
                                removingProject = null
                            },
                            onDismiss = { removingProject = null },
                        )
                    }

                    if (showExitConfirm) {
                        ConfirmDialog(
                            bundle = themeBundle,
                            title = "确认退出",
                            message = "当前还有 ${terminalManager.runningCount()} 个终端正在运行，退出将结束这些终端及其中的程序。确定要退出吗？",
                            confirmLabel = "退出",
                            isDestructive = true,
                            onConfirm = {
                                showExitConfirm = false
                                shutdownAndExit()
                            },
                            onDismiss = { showExitConfirm = false },
                        )
                    }

                    // 4. 六幕共享元素启动转场（承载全链路 GPU / JNI / 字体 / Shell / SQLite 预热）
                    if (splashReveal.isActive) {
                        SplashChoreographyOverlay(
                            bundle = themeBundle,
                            targetBrandIconPosPx = targetBrandIconPosPx,
                            onRevealStateChange = { splashReveal = it },
                            onWarmupComplete = { detectedShells ->
                                shells = detectedShells
                            },
                            awaitBackendReady = { backendReady.await() },
                        )
                    }
                }
                }
            }
        }
    }
}
