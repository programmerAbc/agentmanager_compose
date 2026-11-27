package com.agentmanager.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowScope
import com.agentmanager.data.AppPaths
import java.awt.BasicStroke
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.RenderingHints
import java.awt.Window as AwtWindow
import java.awt.image.BufferedImage
import java.awt.Color as AwtColor

/**
 * MD3 Expressive 弹簧动效规范：
 * - spatialSpring：空间位移、展开、缩放、形状变换（带自然回弹）
 * - effectsSpring：颜色、透明度过渡（顺滑无过冲）
 */
object ExpressiveMotion {
    fun <T> spatialSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> effectsSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )
}

internal val GEMINI_AURORA_SKSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float3 uBaseColor;
uniform float uLightMode; // 0.0 = 深色/纯黑, 1.0 = 浅色白底

float hash(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123);
}

// 1:1 还原视频 00:06-00:11 的 Google Gemini 吸顶四色流转：钴蓝 → 翠绿 → 琥珀金 → 珊瑚紫红 → 钴蓝
float3 geminiPalette(float phase) {
    float p = fract(phase) * 4.0;
    float3 cBlue  = float3(0.08, 0.34, 1.00);
    float3 cGreen = float3(0.04, 0.62, 0.24);
    float3 cAmber = float3(0.86, 0.60, 0.04);
    float3 cCoral = float3(0.78, 0.20, 0.38);

    if (p < 1.0) return mix(cBlue,  cGreen, smoothstep(0.0, 1.0, p));
    if (p < 2.0) return mix(cGreen, cAmber, smoothstep(0.0, 1.0, p - 1.0));
    if (p < 3.0) return mix(cAmber, cCoral, smoothstep(0.0, 1.0, p - 2.0));
    return mix(cCoral, cBlue, smoothstep(0.0, 1.0, p - 3.0));
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));

    // 优雅从容的常驻流转节奏（约 12 秒完整流转四色，久看不晕）
    float cyclePhase = iTime * 0.085;
    float drift = iTime * 0.40;

    float3 mainColor = geminiPalette(cyclePhase);
    float3 auxColor  = geminiPalette(cyclePhase + 0.14);

    // 吸顶天鹅绒大气极光：柔和克制地紧贴顶部倾泻，下半屏干净没入纯黑，不干扰终端文字阅读
    float tx1 = (uv.x - (0.48 + 0.14 * sin(drift * 0.65))) * 1.15;
    float ty1 = (uv.y - 0.0) * 2.05;
    float topMain = exp(-(tx1 * tx1 * 2.1 + ty1 * ty1 * 3.4));

    float tx2 = (uv.x - (0.70 + 0.12 * cos(drift * 0.55))) * 1.25;
    float ty2 = (uv.y - 0.10) * 2.25;
    float topAux = exp(-(tx2 * tx2 * 2.6 + ty2 * ty2 * 3.9));

    // 收束在顶部区域（y > 0.58 归零），保持极佳的文字对比度
    float topMask = smoothstep(0.60, 0.06, uv.y);
    topMain *= topMask;
    topAux  *= topMask;

    float3 topLight = mainColor * (topMain * 0.46) + auxColor * (topAux * 0.26);

    float3 col;
    if (uLightMode > 0.5) {
        float lum = clamp(length(topLight) * 0.45, 0.0, 0.42);
        col = mix(uBaseColor, mix(float3(1.0), mainColor, 0.48), lum);
    } else {
        col = uBaseColor + topLight;
    }

    // 亚像素微抖动消除 8-bit 色彩断层
    float dither = (hash(fragCoord + fract(iTime)) - 0.5) / 255.0;
    col = clamp(col + dither, 0.0, 1.0);

    return half4(half3(col), 1.0);
}
""".trimIndent()

/**
 * Gemini App 原版常驻吸顶天鹅绒四色极光着色器（SkSL GPU Fragment Shader）：
 * - 极净天鹅绒高斯衰减光晕紧贴顶部向下倾泻，下半屏自然没入纯黑；
 * - 持续平滑循环 Google Gemini 四色光谱（钴蓝 → 翠绿 → 琥珀金 → 珊瑚红 → 钴蓝）。
 */
@Composable
fun AmbientMeshBackground(
    bundle: AppThemeBundle,
    modifier: Modifier = Modifier,
) {
    val runtimeEffect = remember {
        runCatching { RuntimeEffect.makeForShader(GEMINI_AURORA_SKSL) }.getOrNull()
    }
    val skiaPaint = remember { SkiaPaint() }
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    DisposableEffect(runtimeEffect, skiaPaint) {
        onDispose {
            skiaPaint.close()
            runtimeEffect?.close()
        }
    }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            elapsedSec = ((now - startNanos) / 1_000_000_000.0).toFloat()
        }
    }

    Canvas(modifier = modifier.fillMaxSize().background(bundle.windowCanvasBackground)) {
        val effect = runtimeEffect
        if (effect != null && size.width > 1f && size.height > 1f) {
            val builder = RuntimeShaderBuilder(effect)
            builder.uniform("iResolution", size.width, size.height)
            builder.uniform("iTime", elapsedSec)
            builder.uniform(
                "uBaseColor",
                bundle.windowCanvasBackground.red,
                bundle.windowCanvasBackground.green,
                bundle.windowCanvasBackground.blue,
            )
            builder.uniform("uLightMode", if (bundle.mode == com.agentmanager.model.ThemeMode.LIGHT) 1f else 0f)

            val shader = builder.makeShader()
            try {
                skiaPaint.shader = shader
                drawIntoCanvas { canvas ->
                    canvas.skiaCanvas.drawRect(SkiaRect.makeWH(size.width, size.height), skiaPaint)
                }
            } finally {
                skiaPaint.shader = null
                shader.close()
            }
        } else {
            val maxDim = maxOf(size.width, size.height)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(bundle.ambientGlowPrimary, Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.1f),
                    radius = maxDim * 0.6f,
                ),
                radius = maxDim * 0.6f,
                center = Offset(size.width * 0.5f, size.height * 0.1f),
            )
        }
    }
}

/**
 * 毛玻璃容器：半透明底层 + 顶部高光渐变描边（Specular Rim Lighting）。
 */
@Composable
fun GlassContainer(
    bundle: AppThemeBundle,
    backgroundColor: Color,
    shape: Shape = RoundedCornerShape(20.dp),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val borderBrush = remember(bundle.specularTopBorder, bundle.specularBottomBorder) {
        Brush.verticalGradient(
            colors = listOf(bundle.specularTopBorder, bundle.specularBottomBorder),
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        content = content,
    )
}

/**
 * MD3 Expressive 形状变换按钮：
 * - 按压时圆角从 18.dp 动态收缩至 10.dp + 微缩回弹；
 * - 悬停时色彩柔和提亮。
 */
@Composable
fun ExpressivePillButton(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    hoverContainerColor: Color = containerColor.copy(alpha = 0.92f),
    enabled: Boolean = true,
    height: Dp = 38.dp,
    horizontalPadding: Dp = 15.dp,
    restCornerRadius: Dp = 18.dp,
    pressedCornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = if (isPressed) pressedCornerRadius else restCornerRadius,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "btn-corner",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else if (isHovered) 1.015f else 1f,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "btn-scale",
    )
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> containerColor.copy(alpha = 0.4f)
            isHovered -> hoverContainerColor
            else -> containerColor
        },
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "btn-bg",
    )

    Row(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .hoverable(interactionSource, enabled = enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}

/**
 * MD3 Expressive 图标按钮（悬停圆角渐显 + 按压回弹）。
 */
@Composable
fun ExpressiveIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    hoverBackground: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "icon-scale",
    )
    val corner by animateDpAsState(
        targetValue = if (isPressed) 8.dp else 12.dp,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "icon-corner",
    )
    val bg by animateColorAsState(
        targetValue = if (isHovered || isPressed) hoverBackground else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "icon-bg",
    )

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * 自绘无边框毛玻璃标题栏（支持拖动、双击最大化/还原、MD3 品牌微交互与自定义最小化/最大化/关闭按钮）。
 */
@Composable
fun WindowScope.CustomTitleBar(
    bundle: AppThemeBundle,
    isMaximized: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val logoInteraction = remember { MutableInteractionSource() }
    val isLogoHovered by logoInteraction.collectIsHoveredAsState()
    val logoRotation by animateFloatAsState(
        targetValue = if (isLogoHovered) 18f else 0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "logo-rot",
    )
    val logoScale by animateFloatAsState(
        targetValue = if (isLogoHovered) 1.08f else 1f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "logo-scale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(bundle.glassTopBar)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 品牌标志（点击弹出关于，悬停弹簧微转）
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .hoverable(logoInteraction)
                .clickable(onClick = onOpenAbout)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .graphicsLayer {
                        rotationZ = logoRotation
                        scaleX = logoScale
                        scaleY = logoScale
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .background(bundle.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = bundle.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = "AgentManager",
                color = bundle.colorScheme.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(bundle.colorScheme.surfaceVariant.copy(alpha = 0.9f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "v${AppPaths.APP_VERSION}",
                    color = bundle.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 中间可拖拽区域（双击切换最大化/还原）
        WindowDraggableArea(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    var lastClickMs = 0L
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.type == PointerEventType.Press && ev.buttons.isPrimaryPressed) {
                                val now = System.currentTimeMillis()
                                if (now - lastClickMs <= 320L) {
                                    lastClickMs = 0L
                                    onToggleMaximize()
                                } else {
                                    lastClickMs = now
                                }
                            }
                        }
                    }
                },
        )

        // 右侧窗口控制按钮
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WindowControlButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "最小化",
                tint = bundle.colorScheme.onSurfaceVariant,
                hoverBg = bundle.colorScheme.surfaceVariant,
                hoverTint = bundle.colorScheme.onSurface,
                onClick = onMinimize,
            )
            WindowControlButton(
                icon = if (isMaximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                contentDescription = if (isMaximized) "还原" else "最大化",
                tint = bundle.colorScheme.onSurfaceVariant,
                hoverBg = bundle.colorScheme.surfaceVariant,
                hoverTint = bundle.colorScheme.onSurface,
                iconSize = if (isMaximized) 14.dp else 15.dp,
                onClick = onToggleMaximize,
            )
            WindowControlButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = bundle.colorScheme.onSurfaceVariant,
                hoverBg = Color(0xFFE53935),
                hoverTint = Color.White,
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun WindowControlButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    hoverBg: Color,
    hoverTint: Color,
    iconSize: Dp = 17.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val isPressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = if (isHovered || isPressed) hoverBg else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "wc-bg",
    )
    val fg by animateColorAsState(
        targetValue = if (isHovered || isPressed) hoverTint else tint,
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "wc-fg",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.snappySpring(),
        label = "wc-scale",
    )

    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 30.dp)
            .scale(scale)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * 无边框窗口 8 向边缘拖拽缩放层（使用全局屏幕坐标，零抖动）。
 */
@Composable
fun BoxScope.WindowResizeHandles(
    window: AwtWindow,
    enabled: Boolean,
) {
    if (!enabled) return
    val edge = 6.dp
    val corner = 12.dp

    // 4 条边
    ResizeZone(window, left = true, right = false, top = false, bottom = false, Cursor.W_RESIZE_CURSOR, Modifier.align(Alignment.CenterStart).fillMaxHeight().width(edge).padding(vertical = corner))
    ResizeZone(window, left = false, right = true, top = false, bottom = false, Cursor.E_RESIZE_CURSOR, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(edge).padding(vertical = corner))
    ResizeZone(window, left = false, right = false, top = true, bottom = false, Cursor.N_RESIZE_CURSOR, Modifier.align(Alignment.TopCenter).fillMaxWidth().height(edge).padding(horizontal = corner))
    ResizeZone(window, left = false, right = false, top = false, bottom = true, Cursor.S_RESIZE_CURSOR, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(edge).padding(horizontal = corner))

    // 4 个角
    ResizeZone(window, left = true, right = false, top = true, bottom = false, Cursor.NW_RESIZE_CURSOR, Modifier.align(Alignment.TopStart).size(corner))
    ResizeZone(window, left = false, right = true, top = true, bottom = false, Cursor.NE_RESIZE_CURSOR, Modifier.align(Alignment.TopEnd).size(corner))
    ResizeZone(window, left = true, right = false, top = false, bottom = true, Cursor.SW_RESIZE_CURSOR, Modifier.align(Alignment.BottomStart).size(corner))
    ResizeZone(window, left = false, right = true, top = false, bottom = true, Cursor.SE_RESIZE_CURSOR, Modifier.align(Alignment.BottomEnd).size(corner))
}

@Composable
private fun ResizeZone(
    window: AwtWindow,
    left: Boolean,
    right: Boolean,
    top: Boolean,
    bottom: Boolean,
    cursorType: Int,
    modifier: Modifier,
) {
    val cursor = remember(cursorType) { PointerIcon(Cursor.getPredefinedCursor(cursorType)) }
    Box(
        modifier = modifier
            .pointerHoverIcon(cursor)
            .pointerInput(window) {
                awaitPointerEventScope {
                    var dragging = false
                    var startMouseX = 0
                    var startMouseY = 0
                    var startX = 0
                    var startY = 0
                    var startW = 0
                    var startH = 0
                    while (true) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull() ?: continue
                        when (ev.type) {
                            PointerEventType.Press -> {
                                if (ev.buttons.isPrimaryPressed) {
                                    val pt = MouseInfo.getPointerInfo().location
                                    dragging = true
                                    startMouseX = pt.x
                                    startMouseY = pt.y
                                    startX = window.x
                                    startY = window.y
                                    startW = window.width
                                    startH = window.height
                                    change.consume()
                                }
                            }
                            PointerEventType.Move -> {
                                if (dragging) {
                                    val pt = MouseInfo.getPointerInfo().location
                                    val dx = pt.x - startMouseX
                                    val dy = pt.y - startMouseY
                                    val minW = 760
                                    val minH = 520
                                    var nx = startX
                                    var ny = startY
                                    var nw = startW
                                    var nh = startH
                                    if (right) nw = (startW + dx).coerceAtLeast(minW)
                                    if (bottom) nh = (startH + dy).coerceAtLeast(minH)
                                    if (left) {
                                        val nextW = (startW - dx).coerceAtLeast(minW)
                                        nx = startX + (startW - nextW)
                                        nw = nextW
                                    }
                                    if (top) {
                                        val nextH = (startH - dy).coerceAtLeast(minH)
                                        ny = startY + (startH - nextH)
                                        nh = nextH
                                    }
                                    window.setBounds(nx, ny, nw, nh)
                                    change.consume()
                                }
                            }
                            PointerEventType.Release -> {
                                if (dragging) {
                                    dragging = false
                                    change.consume()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            },
    )
}

/** 生成随主题色变化的窗口与任务栏矢量图标（替代默认 Java 咖啡杯图标） */
fun createAppIconPainter(bgRgb: Int = 0xD97757, fgRgb: Int = 0x181412): Painter {
    val size = 64
    val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = AwtColor((bgRgb shr 16) and 0xFF, (bgRgb shr 8) and 0xFF, bgRgb and 0xFF)
    g.fillRoundRect(4, 4, size - 8, size - 8, 18, 18)
    g.color = AwtColor((fgRgb shr 16) and 0xFF, (fgRgb shr 8) and 0xFF, fgRgb and 0xFF)
    g.stroke = BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    // Draw ">_"
    g.drawLine(17, 23, 29, 32)
    g.drawLine(29, 32, 17, 41)
    g.drawLine(34, 41, 47, 41)
    g.dispose()
    return BitmapPainter(img.toComposeImageBitmap())
}
