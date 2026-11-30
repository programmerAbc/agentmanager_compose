package com.agentmanager.ui.terminal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AppSettings
import com.agentmanager.model.CursorStyle
import com.agentmanager.model.Project
import com.agentmanager.model.TerminalState
import com.agentmanager.service.LinkOpener
import com.agentmanager.service.ManagedTerminal
import com.agentmanager.ui.theme.AppThemeBundle
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.ExpressivePillButton
import com.agentmanager.ui.theme.GlassContainer
import com.winterm.core.model.CursorShape
import com.winterm.ui.TerminalView
import java.awt.Window as AwtWindow

@Composable
fun TerminalArea(
    bundle: AppThemeBundle,
    project: Project?,
    managedTerminal: ManagedTerminal?,
    hostWindow: AwtWindow?,
    settings: AppSettings,
    isTerminalInputEnabled: Boolean,
    onStartTerminal: () -> Unit,
    onLaunchAgent: (AgentKind) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassContainer(
        bundle = bundle,
        backgroundColor = bundle.glassCard,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
    ) {
        when {
            project == null -> {
                EmptyProjectState()
            }
            managedTerminal == null -> {
                IdleTerminalPanel(
                    project = project,
                    onStartTerminal = onStartTerminal,
                    onLaunchAgent = onLaunchAgent,
                )
            }
            else -> {
                val cursorShape = when (settings.cursorStyleEnum) {
                    CursorStyle.BAR -> CursorShape.BAR
                    CursorStyle.UNDERLINE -> CursorShape.UNDERLINE
                    CursorStyle.BLOCK -> CursorShape.BLOCK
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        key(managedTerminal.session) {
                            TerminalView(
                                session = managedTerminal.session,
                                hostWindow = hostWindow,
                                theme = bundle.terminalTheme,
                                fontFamily = settings.fontFamily,
                                fontSizePx = settings.fontSize.toFloat(),
                                lineHeightMultiplier = settings.lineHeight.toFloat(),
                                preferredCursorShape = cursorShape,
                                transparentBackground = true,
                                isInputEnabled = isTerminalInputEnabled && managedTerminal.state == TerminalState.RUNNING,
                                onCtrlClickLink = { url ->
                                    LinkOpener.openUrl(url).onFailure { err ->
                                        onToast(err.message ?: "无法打开链接")
                                    }
                                },
                                onCtrlClickCell = { absRow, col ->
                                    val eng = managedTerminal.session.engine
                                    val maxC = (eng.cols - 1).coerceAtLeast(0)
                                    val prev = if (absRow > 0) eng.extractText(absRow - 1, 0, absRow - 1, maxC) else null
                                    val curr = eng.extractText(absRow, 0, absRow, maxC)
                                    val next = eng.extractText(absRow + 1, 0, absRow + 1, maxC)
                                    val target = LinkOpener.findExistingPathInLines(prev, curr, next, col, project.path)
                                    if (target != null) {
                                        LinkOpener.openLocalPath(target).onFailure { err ->
                                            onToast(err.message ?: "无法打开文件")
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                },
                                onCanCtrlClickCell = { absRow, col ->
                                    val eng = managedTerminal.session.engine
                                    val maxC = (eng.cols - 1).coerceAtLeast(0)
                                    val prev = if (absRow > 0) eng.extractText(absRow - 1, 0, absRow - 1, maxC) else null
                                    val curr = eng.extractText(absRow, 0, absRow, maxC)
                                    val next = eng.extractText(absRow + 1, 0, absRow + 1, maxC)
                                    LinkOpener.findExistingPathInLines(prev, curr, next, col, project.path) != null
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    if (managedTerminal.state == TerminalState.EXITED) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "终端进程已退出（退出码 ${managedTerminal.exitCode ?: 0}）",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            ExpressivePillButton(
                                onClick = onStartTerminal,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                height = 36.dp,
                                horizontalPadding = 14.dp,
                                restCornerRadius = 12.dp,
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("重新启动", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyProjectState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "AgentManager",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "在左侧添加项目，即可为每个项目开启独立的保活高性能终端",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.5.sp,
            )
        }
    }
}

@Composable
private fun IdleTerminalPanel(
    project: Project,
    onStartTerminal: () -> Unit,
    onLaunchAgent: (AgentKind) -> Unit,
) {
    val heroHover = remember { MutableInteractionSource() }
    val isHeroHovered by heroHover.collectIsHoveredAsState()
    val heroRotation by animateFloatAsState(
        targetValue = if (isHeroHovered) 10f else 0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "hero-rot",
    )
    val heroScale by animateFloatAsState(
        targetValue = if (isHeroHovered) 1.08f else 1f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "hero-scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onStartTerminal),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .graphicsLayer {
                        rotationZ = heroRotation
                        scaleX = heroScale
                        scaleY = heroScale
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                    .hoverable(heroHover),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "终端尚未启动",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = project.path,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.5.sp,
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressivePillButton(
                    onClick = onStartTerminal,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    height = 44.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 22.dp,
                    pressedCornerRadius = 12.dp,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("启动终端", color = MaterialTheme.colorScheme.onPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                ExpressivePillButton(
                    onClick = { onLaunchAgent(AgentKind.CLAUDE) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    height = 44.dp,
                    horizontalPadding = 18.dp,
                    restCornerRadius = 22.dp,
                    pressedCornerRadius = 12.dp,
                ) {
                    Text("启动 Claude", color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                ExpressivePillButton(
                    onClick = { onLaunchAgent(AgentKind.CODEX) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    height = 44.dp,
                    horizontalPadding = 18.dp,
                    restCornerRadius = 22.dp,
                    pressedCornerRadius = 12.dp,
                ) {
                    Text("启动 Codex", color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                ExpressivePillButton(
                    onClick = { onLaunchAgent(AgentKind.AGY) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    height = 44.dp,
                    horizontalPadding = 18.dp,
                    restCornerRadius = 22.dp,
                    pressedCornerRadius = 12.dp,
                ) {
                    Text("启动 AGY", color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
