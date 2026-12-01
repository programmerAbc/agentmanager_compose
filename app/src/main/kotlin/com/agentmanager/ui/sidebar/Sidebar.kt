package com.agentmanager.ui.sidebar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import com.agentmanager.data.AppPaths
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AgentState
import com.agentmanager.model.AgentStatus
import com.agentmanager.model.Project
import com.agentmanager.model.SidebarGroup
import com.agentmanager.ui.theme.AppThemeBundle
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.ExpressivePillButton
import com.agentmanager.ui.theme.GlassContainer
import com.agentmanager.ui.theme.fluentRevealHighlight
import com.agentmanager.ui.topbar.ProjectStatusGlyph

private data class DisplayProjectItem(
    val project: Project,
    val group: SidebarGroup,
    val match: FuzzyMatchResult? = null,
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Sidebar(
    bundle: AppThemeBundle,
    projects: List<Project>,
    activeIds: List<String>,
    selectedProjectId: String?,
    searchQuery: String,
    searchFocusRequester: FocusRequester,
    collapsedGroups: Set<String>,
    runningProjectIds: Set<String>,
    hasTerminalProjectIds: Set<String>,
    agentStates: Map<String, AgentState>,
    onSearchQueryChange: (String) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    onSearchEscapeToTerminal: () -> Unit,
    onSelectProject: (String) -> Unit,
    onAddProject: () -> Unit,
    onToggleGroup: (SidebarGroup) -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onRemoveFromActive: (String) -> Unit,
    onLaunchAgent: (String, AgentKind) -> Unit,
    onRenameProject: (Project) -> Unit,
    onOpenInExplorer: (Project) -> Unit,
    onCopyPath: (Project) -> Unit,
    onEndTerminal: (String) -> Unit,
    onRemoveProject: (Project) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    showBrandHeader: Boolean = true,
    hideBrandForSplash: Boolean = false,
    onBrandIconPositioned: (Offset) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isSearching = searchQuery.isNotBlank()
    val projectById = remember(projects) { projects.associateBy { it.id } }

    val activeItems = remember(activeIds, projectById, isSearching) {
        if (isSearching) emptyList()
        else activeIds.mapNotNull { projectById[it]?.let { p -> DisplayProjectItem(p, SidebarGroup.ACTIVE) } }
    }
    val starredItems = remember(projects, searchQuery) {
        val base = projects.filter { it.starred }
        if (searchQuery.isBlank()) {
            base.map { DisplayProjectItem(it, SidebarGroup.STARRED) }
        } else {
            base.mapNotNull { p -> FuzzyMatcher.matchProject(p, searchQuery)?.let { p to it } }
                .sortedByDescending { it.second.score }
                .map { (p, m) -> DisplayProjectItem(p, SidebarGroup.STARRED, m) }
        }
    }
    val normalItems = remember(projects, searchQuery) {
        val base = projects.filter { !it.starred }
        if (searchQuery.isBlank()) {
            base.map { DisplayProjectItem(it, SidebarGroup.PROJECTS) }
        } else {
            base.mapNotNull { p -> FuzzyMatcher.matchProject(p, searchQuery)?.let { p to it } }
                .sortedByDescending { it.second.score }
                .map { (p, m) -> DisplayProjectItem(p, SidebarGroup.PROJECTS, m) }
        }
    }

    val visibleFlatIds = remember(activeItems, starredItems, normalItems, collapsedGroups, isSearching) {
        buildList {
            if (activeItems.isNotEmpty() && (isSearching || SidebarGroup.ACTIVE.id !in collapsedGroups)) {
                addAll(activeItems.map { it.project.id })
            }
            if (starredItems.isNotEmpty() && (isSearching || SidebarGroup.STARRED.id !in collapsedGroups)) {
                addAll(starredItems.map { it.project.id })
            }
            if (normalItems.isNotEmpty() && (isSearching || SidebarGroup.PROJECTS.id !in collapsedGroups)) {
                addAll(normalItems.map { it.project.id })
            }
        }
    }

    GlassContainer(
        bundle = bundle,
        backgroundColor = bundle.glassSidebar,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxHeight()
            .padding(start = 10.dp, top = 8.dp, bottom = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            // 0. 品牌头部（启用 JBR 自定义标题栏时已归入顶部标题栏，此处隐藏避免重复）
            if (showBrandHeader) {
                val logoHover = remember { MutableInteractionSource() }
                val isLogoHovered by logoHover.collectIsHoveredAsState()
                val logoRotation by animateFloatAsState(
                    targetValue = if (isLogoHovered) 16f else 0f,
                    animationSpec = ExpressiveMotion.spatialSpring(),
                    label = "sidebar-logo-rot",
                )
                val logoScale by animateFloatAsState(
                    targetValue = if (isLogoHovered) 1.08f else 1f,
                    animationSpec = ExpressiveMotion.spatialSpring(),
                    label = "sidebar-logo-scale",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .hoverable(logoHover)
                        .clickable(onClick = onOpenAbout)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .onGloballyPositioned { coords ->
                                onBrandIconPositioned(coords.positionInWindow())
                            }
                            .alpha(if (hideBrandForSplash) 0f else 1f)
                            .graphicsLayer {
                                rotationZ = logoRotation
                                scaleX = logoScale
                                scaleY = logoScale
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = "AgentManager",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (hideBrandForSplash) 0f else 1f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "v${AppPaths.APP_VERSION}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
            }

            // 1. MD3 Expressive 扩展 FAB：添加项目（按压圆角形变 + 回弹）
            ExpressivePillButton(
                onClick = onAddProject,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                hoverContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                height = 48.dp,
                restCornerRadius = 18.dp,
                pressedCornerRadius = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "添加项目",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(21.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "添加项目",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // 2. 毛玻璃胶囊搜索框
            if (projects.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                var searchFocused by remember { mutableStateOf(false) }
                val searchBorderColor by animateColorAsState(
                    targetValue = if (searchFocused) MaterialTheme.colorScheme.primary else bundle.subtleBorder,
                    animationSpec = ExpressiveMotion.effectsSpring(),
                    label = "search-border",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                        .border(1.dp, searchBorderColor, RoundedCornerShape(21.dp))
                        .fluentRevealHighlight(cornerRadius = 21.dp, borderAlpha = 0.45f, surfaceAlpha = 0.08f)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "搜索",
                        tint = if (searchFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "搜索项目 (Ctrl+Shift+F)",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.5.sp,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged {
                                    val focused = it.hasFocus
                                    searchFocused = focused
                                    onSearchFocusChanged(focused)
                                }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.key) {
                                        Key.Escape -> {
                                            if (searchQuery.isNotEmpty()) {
                                                onSearchQueryChange("")
                                            } else {
                                                onSearchEscapeToTerminal()
                                            }
                                            true
                                        }
                                        Key.Enter -> {
                                            val target = if (selectedProjectId in visibleFlatIds) {
                                                selectedProjectId
                                            } else {
                                                visibleFlatIds.firstOrNull()
                                            }
                                            if (target != null) onSelectProject(target)
                                            onSearchEscapeToTerminal()
                                            true
                                        }
                                        Key.DirectionDown -> {
                                            if (visibleFlatIds.isNotEmpty()) {
                                                val idx = visibleFlatIds.indexOf(selectedProjectId)
                                                val next = visibleFlatIds[(idx + 1).coerceAtMost(visibleFlatIds.lastIndex)]
                                                onSelectProject(next)
                                            }
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            if (visibleFlatIds.isNotEmpty()) {
                                                val idx = visibleFlatIds.indexOf(selectedProjectId)
                                                val prev = if (idx <= 0) visibleFlatIds.first() else visibleFlatIds[idx - 1]
                                                onSelectProject(prev)
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空搜索",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 3. 分组项目列表
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val allEmpty = activeItems.isEmpty() && starredItems.isEmpty() && normalItems.isEmpty()
                if (projects.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "点击上方「添加项目」开始",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.5.sp,
                        )
                    }
                } else if (isSearching && allEmpty) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "没有匹配的项目",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.5.sp,
                        )
                    }
                } else {
                    val listScrollState = rememberScrollState()
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(listScrollState)
                                .padding(end = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (activeItems.isNotEmpty()) {
                                val collapsed = !isSearching && SidebarGroup.ACTIVE.id in collapsedGroups
                                GroupHeader(
                                    group = SidebarGroup.ACTIVE,
                                    count = activeItems.size,
                                    collapsed = collapsed,
                                    disabled = isSearching,
                                    onClick = { onToggleGroup(SidebarGroup.ACTIVE) },
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !collapsed,
                                    enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                                    exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (entry in activeItems) {
                                            ProjectRow(
                                                bundle = bundle,
                                                entry = entry,
                                                selected = entry.project.id == selectedProjectId,
                                                isTerminalRunning = entry.project.id in runningProjectIds,
                                                hasTerminal = entry.project.id in hasTerminalProjectIds,
                                                agentState = agentStates[entry.project.id],
                                                onClick = { onSelectProject(entry.project.id) },
                                                onToggleStar = { onToggleStar(entry.project.id, !entry.project.starred) },
                                                onRemoveFromActive = { onRemoveFromActive(entry.project.id) },
                                                onLaunchAgent = { agent -> onLaunchAgent(entry.project.id, agent) },
                                                onRename = { onRenameProject(entry.project) },
                                                onOpenInExplorer = { onOpenInExplorer(entry.project) },
                                                onCopyPath = { onCopyPath(entry.project) },
                                                onEndTerminal = { onEndTerminal(entry.project.id) },
                                                onRemove = { onRemoveProject(entry.project) },
                                            )
                                        }
                                    }
                                }
                            }

                            if (starredItems.isNotEmpty()) {
                                val collapsed = !isSearching && SidebarGroup.STARRED.id in collapsedGroups
                                GroupHeader(
                                    group = SidebarGroup.STARRED,
                                    count = starredItems.size,
                                    collapsed = collapsed,
                                    disabled = isSearching,
                                    onClick = { onToggleGroup(SidebarGroup.STARRED) },
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !collapsed,
                                    enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                                    exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (entry in starredItems) {
                                            ProjectRow(
                                                bundle = bundle,
                                                entry = entry,
                                                selected = entry.project.id == selectedProjectId,
                                                isTerminalRunning = entry.project.id in runningProjectIds,
                                                hasTerminal = entry.project.id in hasTerminalProjectIds,
                                                agentState = agentStates[entry.project.id],
                                                onClick = { onSelectProject(entry.project.id) },
                                                onToggleStar = { onToggleStar(entry.project.id, !entry.project.starred) },
                                                onRemoveFromActive = null,
                                                onLaunchAgent = { agent -> onLaunchAgent(entry.project.id, agent) },
                                                onRename = { onRenameProject(entry.project) },
                                                onOpenInExplorer = { onOpenInExplorer(entry.project) },
                                                onCopyPath = { onCopyPath(entry.project) },
                                                onEndTerminal = { onEndTerminal(entry.project.id) },
                                                onRemove = { onRemoveProject(entry.project) },
                                            )
                                        }
                                    }
                                }
                            }

                            if (normalItems.isNotEmpty()) {
                                val collapsed = !isSearching && SidebarGroup.PROJECTS.id in collapsedGroups
                                GroupHeader(
                                    group = SidebarGroup.PROJECTS,
                                    count = normalItems.size,
                                    collapsed = collapsed,
                                    disabled = isSearching,
                                    onClick = { onToggleGroup(SidebarGroup.PROJECTS) },
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !collapsed,
                                    enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                                    exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (entry in normalItems) {
                                            ProjectRow(
                                                bundle = bundle,
                                                entry = entry,
                                                selected = entry.project.id == selectedProjectId,
                                                isTerminalRunning = entry.project.id in runningProjectIds,
                                                hasTerminal = entry.project.id in hasTerminalProjectIds,
                                                agentState = agentStates[entry.project.id],
                                                onClick = { onSelectProject(entry.project.id) },
                                                onToggleStar = { onToggleStar(entry.project.id, !entry.project.starred) },
                                                onRemoveFromActive = null,
                                                onLaunchAgent = { agent -> onLaunchAgent(entry.project.id, agent) },
                                                onRename = { onRenameProject(entry.project) },
                                                onOpenInExplorer = { onOpenInExplorer(entry.project) },
                                                onCopyPath = { onCopyPath(entry.project) },
                                                onEndTerminal = { onEndTerminal(entry.project.id) },
                                                onRemove = { onRemoveProject(entry.project) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listScrollState),
                            style = LocalScrollbarStyle.current.copy(
                                thickness = 6.dp,
                                shape = RoundedCornerShape(999.dp),
                                unhoverColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                hoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                minimalHeight = 28.dp,
                            ),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }

            // 4. 底部设置入口
            HorizontalDivider(color = bundle.subtleBorder)
            Spacer(Modifier.height(8.dp))
            val settingsHover = remember { MutableInteractionSource() }
            val isSettingsHovered by settingsHover.collectIsHoveredAsState()
            val settingsBg by animateColorAsState(
                targetValue = if (isSettingsHovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f) else Color.Transparent,
                animationSpec = ExpressiveMotion.effectsSpring(),
                label = "settings-bg",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(settingsBg)
                    .fluentRevealHighlight(cornerRadius = 14.dp, borderAlpha = 0.50f, surfaceAlpha = 0.10f)
                    .hoverable(settingsHover)
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "设置",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "Ctrl+,",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(
    group: SidebarGroup,
    count: Int,
    collapsed: Boolean,
    disabled: Boolean,
    onClick: () -> Unit,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (collapsed) -90f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "group-arrow",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !disabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (collapsed) "${group.label} ($count)" else group.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (!disabled) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (collapsed) "展开" else "折叠",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = arrowRotation },
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ProjectRow(
    bundle: AppThemeBundle,
    entry: DisplayProjectItem,
    selected: Boolean,
    isTerminalRunning: Boolean,
    hasTerminal: Boolean,
    agentState: AgentState?,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onRemoveFromActive: (() -> Unit)?,
    onLaunchAgent: (AgentKind) -> Unit,
    onRename: () -> Unit,
    onOpenInExplorer: () -> Unit,
    onCopyPath: () -> Unit,
    onEndTerminal: () -> Unit,
    onRemove: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val isPressed by interaction.collectIsPressedAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val project = entry.project
    val isAgentRunning = agentState != null && agentState.status != AgentStatus.NONE

    val rowBg by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f)
            isHovered -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
            else -> Color.Transparent
        },
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "row-bg",
    )
    val rowCorner by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 18.dp,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "row-corner",
    )
    val rowScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "row-scale",
    )
    val indicatorHeight by animateDpAsState(
        targetValue = if (selected) 22.dp else 0.dp,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "row-indicator",
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val nameText = remember(project.name, entry.match, primaryColor) {
        buildHighlightedText(project.name, entry.match?.nameIndices.orEmpty(), primaryColor)
    }
    val abbrPath = remember(project.path) { FuzzyMatcher.abbreviatePath(project.path) }
    val pathText = remember(abbrPath, entry.match, primaryColor) {
        buildHighlightedText(abbrPath, entry.match?.pathIndices.orEmpty(), primaryColor)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .scale(rowScale)
            .clip(RoundedCornerShape(rowCorner))
            .background(rowBg)
            .fluentRevealHighlight(
                cornerRadius = rowCorner,
                borderRadius = 165.dp,
                surfaceRadius = 130.dp,
                borderAlpha = 0.54f,
                surfaceAlpha = 0.10f,
            )
            .hoverable(interaction)
            .onPointerEvent(PointerEventType.Press) { ev ->
                if (ev.buttons.isSecondaryPressed) {
                    menuExpanded = true
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // MD3 Expressive 左侧选中指示条
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(indicatorHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(primaryColor),
            )
            Spacer(Modifier.width(if (selected) 8.dp else 4.dp))

            ProjectStatusGlyph(
                isTerminalRunning = isTerminalRunning,
                agentState = agentState,
                size = 22.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = nameText,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = pathText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (project.starred || isHovered) {
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = if (project.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (project.starred) "取消星标" else "加星标",
                        tint = if (project.starred) Color(0xFFF0B443) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(1.dp, bundle.subtleBorder),
            modifier = Modifier.width(216.dp),
        ) {
            ContextMenuSectionLabel("启动 Agent")
            ContextMenuActionItem(
                label = "启动 Claude",
                icon = Icons.Rounded.AutoAwesome,
                enabled = !isAgentRunning,
                onClick = { menuExpanded = false; onLaunchAgent(AgentKind.CLAUDE) },
            )
            ContextMenuActionItem(
                label = "启动 Codex",
                icon = Icons.Rounded.Terminal,
                enabled = !isAgentRunning,
                onClick = { menuExpanded = false; onLaunchAgent(AgentKind.CODEX) },
            )
            ContextMenuActionItem(
                label = "启动 AGY",
                icon = Icons.Rounded.SmartToy,
                enabled = !isAgentRunning,
                onClick = { menuExpanded = false; onLaunchAgent(AgentKind.AGY) },
            )
            HorizontalDivider(
                color = bundle.subtleBorder,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
            ContextMenuActionItem(
                label = if (project.starred) "取消星标" else "加星标",
                icon = if (project.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                iconTint = if (project.starred) Color(0xFFF0B443) else null,
                onClick = { menuExpanded = false; onToggleStar() },
            )
            if (onRemoveFromActive != null) {
                ContextMenuActionItem(
                    label = "移出「活跃」",
                    icon = Icons.Rounded.RemoveCircleOutline,
                    onClick = { menuExpanded = false; onRemoveFromActive() },
                )
            }
            ContextMenuActionItem(
                label = "重命名",
                icon = Icons.Rounded.DriveFileRenameOutline,
                onClick = { menuExpanded = false; onRename() },
            )
            ContextMenuActionItem(
                label = "在资源管理器中打开",
                icon = Icons.Rounded.FolderOpen,
                onClick = { menuExpanded = false; onOpenInExplorer() },
            )
            ContextMenuActionItem(
                label = "复制路径",
                icon = Icons.Rounded.ContentCopy,
                onClick = { menuExpanded = false; onCopyPath() },
            )
            HorizontalDivider(
                color = bundle.subtleBorder,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
            ContextMenuActionItem(
                label = "结束终端",
                icon = Icons.Rounded.StopCircle,
                enabled = hasTerminal,
                onClick = { menuExpanded = false; onEndTerminal() },
            )
            ContextMenuActionItem(
                label = "移除项目",
                icon = Icons.Rounded.DeleteOutline,
                destructive = true,
                onClick = { menuExpanded = false; onRemove() },
            )
        }
    }
}

@Composable
private fun ContextMenuSectionLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun ContextMenuActionItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    destructive: Boolean = false,
    iconTint: Color? = null,
    onClick: () -> Unit,
) {
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val hoverBg = when {
        !enabled -> Color.Transparent
        hovered && destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        hovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val resolvedIconTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
        iconTint != null -> iconTint
        destructive -> MaterialTheme.colorScheme.error
        hovered -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(hoverBg)
            .hoverable(hoverSource)
            .clickable(enabled = enabled, interactionSource = hoverSource, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = resolvedIconTint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = if (destructive) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun buildHighlightedText(text: String, hitIndices: Set<Int>, highlightColor: Color) =
    buildAnnotatedString {
        if (hitIndices.isEmpty()) {
            append(text)
            return@buildAnnotatedString
        }
        for (i in text.indices) {
            if (i in hitIndices) {
                withStyle(
                    SpanStyle(
                        color = highlightColor,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                    ),
                ) {
                    append(text[i])
                }
            } else {
                append(text[i])
            }
        }
    }
