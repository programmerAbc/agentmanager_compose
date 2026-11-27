package com.agentmanager.ui.topbar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.AgentKind
import com.agentmanager.model.AgentState
import com.agentmanager.model.AgentStatus
import com.agentmanager.model.Project
import com.agentmanager.ui.theme.AppThemeBundle
import com.agentmanager.ui.theme.ExpressiveIconButton
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.ExpressivePillButton
import com.agentmanager.ui.theme.GlassContainer

@Composable
fun TopBar(
    bundle: AppThemeBundle,
    project: Project?,
    hasTerminal: Boolean,
    agentState: AgentState?,
    gitPanelExpanded: Boolean,
    onLaunchAgent: (AgentKind) -> Unit,
    onEndTerminal: () -> Unit,
    onOpenInExplorer: () -> Unit,
    onToggleGitPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAgentRunning = agentState != null && agentState.status != AgentStatus.NONE

    GlassContainer(
        bundle = bundle,
        backgroundColor = bundle.glassTopBar,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (project != null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = project.path,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(14.dp))

                // 助手运行时平滑切换为状态胶囊，未运行时显示启动按钮组（M15）
                AnimatedContent(
                    targetState = if (isAgentRunning) agentState else null,
                    transitionSpec = {
                        (fadeIn(ExpressiveMotion.effectsSpring()) + scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.92f))
                            .togetherWith(
                                fadeOut(ExpressiveMotion.effectsSpring()) + scaleOut(ExpressiveMotion.effectsSpring(), targetScale = 0.92f),
                            )
                    },
                    label = "topbar-agent-switch",
                ) { activeState ->
                    if (activeState != null) {
                        TopBarAgentStatusPill(agentState = activeState)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LaunchAgentPill("启动 Claude") { onLaunchAgent(AgentKind.CLAUDE) }
                            LaunchAgentPill("启动 Codex") { onLaunchAgent(AgentKind.CODEX) }
                            LaunchAgentPill("启动 AGY") { onLaunchAgent(AgentKind.AGY) }
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                if (hasTerminal) {
                    ExpressiveIconButton(
                        icon = Icons.Rounded.Stop,
                        contentDescription = "结束终端",
                        tint = MaterialTheme.colorScheme.error,
                        hoverBackground = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        size = 38.dp,
                        iconSize = 21.dp,
                        onClick = onEndTerminal,
                    )
                    Spacer(Modifier.width(4.dp))
                }

                ExpressiveIconButton(
                    icon = Icons.Rounded.FolderOpen,
                    contentDescription = "在资源管理器中打开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 38.dp,
                    iconSize = 20.dp,
                    onClick = onOpenInExplorer,
                )

                Spacer(Modifier.width(8.dp))

                ExpressivePillButton(
                    onClick = onToggleGitPanel,
                    containerColor = if (gitPanelExpanded) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                    },
                    contentColor = if (gitPanelExpanded) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    height = 38.dp,
                    horizontalPadding = 14.dp,
                    restCornerRadius = 14.dp,
                    pressedCornerRadius = 9.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountTree,
                        contentDescription = "仓库",
                        tint = if (gitPanelExpanded) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "仓库",
                        color = if (gitPanelExpanded) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    text = "请选择或添加一个项目开始工作",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun LaunchAgentPill(
    label: String,
    onClick: () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
    val fg = MaterialTheme.colorScheme.onSecondaryContainer
    ExpressivePillButton(
        onClick = onClick,
        containerColor = bg,
        contentColor = fg,
        hoverContainerColor = MaterialTheme.colorScheme.primaryContainer,
        height = 38.dp,
        horizontalPadding = 14.dp,
        restCornerRadius = 14.dp,
        pressedCornerRadius = 9.dp,
    ) {
        Text(label, color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
