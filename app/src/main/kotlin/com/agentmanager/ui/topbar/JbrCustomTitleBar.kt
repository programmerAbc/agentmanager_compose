package com.agentmanager.ui.topbar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.ui.theme.ExpressiveMotion
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations
import java.awt.Frame

/**
 * JBR 25 原生自定义标题栏控制器（保留 Win11 原生圆角、阴影、Aero Snap 与 Snap Layouts 悬浮分屏）。
 * 若运行在非 JBR JVM 上则安全降级为系统默认标题栏。
 */
class JbrTitleBarController private constructor(
    val supported: Boolean,
    val heightDp: Dp,
    private val customTitleBar: WindowDecorations.CustomTitleBar?,
) {
    val rightInsetDp: Dp
        get() = (customTitleBar?.rightInset?.takeIf { it > 0f } ?: 138f).dp

    fun setDarkControls(dark: Boolean) {
        val bar = customTitleBar ?: return
        runCatching {
            bar.putProperty("controls.dark", dark)
        }
    }

    /**
     * 告知 JBR 当前指针所在位置是客户区交互控件（`client = true`，由 Compose 接收点击）
     * 还是原生可拖拽标题栏（`client = false`，由 Windows `WM_NCHITTEST` 返回 `HTCAPTION` 支持拖拽与双击最大化）。
     */
    fun forceHitTest(client: Boolean) {
        val bar = customTitleBar ?: return
        runCatching {
            bar.forceHitTest(client)
        }
    }

    companion object {
        const val DEFAULT_HEIGHT_DP = 38f

        fun attach(frame: Frame, darkControls: Boolean): JbrTitleBarController {
            return runCatching {
                if (!JBR.isWindowDecorationsSupported()) {
                    return JbrTitleBarController(false, 0.dp, null)
                }
                val decorations = JBR.getWindowDecorations()
                val bar = decorations.createCustomTitleBar()
                bar.height = DEFAULT_HEIGHT_DP
                bar.putProperty("controls.dark", darkControls)
                decorations.setCustomTitleBar(frame, bar)
                JbrTitleBarController(
                    supported = true,
                    heightDp = DEFAULT_HEIGHT_DP.dp,
                    customTitleBar = bar,
                )
            }.getOrElse {
                JbrTitleBarController(false, 0.dp, null)
            }
        }
    }
}

/**
 * 与极光背景融合的原生标题栏（38dp）：
 * - 左侧归并原侧栏的品牌徽章（`>_ AgentManager` + `v2.0.8` 胶囊，点击打开「关于」）；
 * - 其余空白区域全部通过 `forceHitTest(false)` 交给 Windows 原生标题栏，支持拖拽移动、双击最大化与 Aero Snap；
 * - 不重复展示项目名（项目信息已由下方工具栏完整展示）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomTitleBarStrip(
    controller: JbrTitleBarController,
    appVersion: String,
    onOpenAbout: () -> Unit,
    onDoubleClickTitleBar: () -> Unit = {},
    hideBrandForSplash: Boolean = false,
    onBrandIconPositioned: (Offset) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val brandHover = remember { MutableInteractionSource() }
    val isBrandHovered by brandHover.collectIsHoveredAsState()
    val logoRotation by animateFloatAsState(
        targetValue = if (isBrandHovered) 16f else 0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "titlebar-logo-rot",
    )
    val logoScale by animateFloatAsState(
        targetValue = if (isBrandHovered) 1.08f else 1f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "titlebar-logo-scale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(controller.heightDp)
            // Initial 阶段默认声明为原生可拖拽标题栏；内部可点击胶囊会在 Main 阶段覆写为 client = true
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        when (ev.type) {
                            PointerEventType.Move,
                            PointerEventType.Enter,
                            PointerEventType.Press,
                            PointerEventType.Release,
                            -> controller.forceHitTest(false)
                            else -> Unit
                        }
                    }
                }
            }
            .padding(start = 10.dp, end = controller.rightInsetDp + 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        // 品牌 + 版本号胶囊（点击打开「关于」，悬停时由 Main 阶段声明 client = true 允许点击）
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .hoverable(brandHover)
                .pointerInput(controller) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            if (ev.type == PointerEventType.Move || ev.type == PointerEventType.Enter) {
                                controller.forceHitTest(true)
                            }
                        }
                    }
                }
                .clickable(onClick = onOpenAbout)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .onGloballyPositioned { coords ->
                        onBrandIconPositioned(coords.positionInWindow())
                    }
                    .alpha(if (hideBrandForSplash) 0f else 1f)
                    .graphicsLayer {
                        rotationZ = logoRotation
                        scaleX = logoScale
                        scaleY = logoScale
                    }
                    .clip(RoundedCornerShape(7.dp))
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(14.dp),
                )
            }

            Text(
                text = "AgentManager",
                color = cs.onSurface,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.alpha(if (hideBrandForSplash) 0f else 1f),
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(cs.surfaceVariant.copy(alpha = 0.85f))
                    .padding(horizontal = 7.dp, vertical = 1.5.dp),
            ) {
                Text(
                    text = "v$appVersion",
                    color = cs.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // 空白拖拽区（同时挂 Compose 双击兜底，确保双击标题栏 100% 切换最大化/还原）
        Box(
            modifier = Modifier
                .weight(1f)
                .height(controller.heightDp)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onDoubleClick = onDoubleClickTitleBar,
                ),
        )
    }
}
