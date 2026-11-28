package com.agentmanager.ui.topbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.AgentState
import com.agentmanager.model.AgentStatus
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun ProjectStatusGlyph(
    isTerminalRunning: Boolean,
    agentState: AgentState?,
    size: Dp = 20.dp,
    contained: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val tertiary = MaterialTheme.colorScheme.tertiary
    val warningColor = Color(0xFFF0B443)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        when (agentState?.status) {
            AgentStatus.WORKING -> {
                MorphingWorkingIndicator(
                    color = if (contained) onPrimaryContainer else primary,
                    containerColor = if (contained) primaryContainer else Color.Transparent,
                    size = size,
                )
            }
            AgentStatus.WAITING -> {
                Icon(
                    imageVector = Icons.Rounded.PanTool,
                    contentDescription = "等待确认",
                    tint = warningColor,
                    modifier = Modifier.size(size * 0.92f),
                )
            }
            AgentStatus.DONE -> {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已完成",
                    tint = tertiary,
                    modifier = Modifier.size(size * 0.95f),
                )
            }
            AgentStatus.READY -> {
                Canvas(modifier = Modifier.size(size * 0.68f)) {
                    drawCircle(
                        color = primary,
                        style = Stroke(width = 2.2.dp.toPx()),
                    )
                }
            }
            null, AgentStatus.NONE -> {
                if (isTerminalRunning) {
                    Canvas(modifier = Modifier.size(size * 0.50f)) {
                        drawCircle(color = muted)
                    }
                }
            }
        }
    }
}

/**
 * 严格遵循 Google Material Design 3 Expressive 官方 `ContainedLoadingIndicator` 规范的弹簧形变加载指示器：
 * - 外圈圆形容器（`primaryContainer`）+ 内嵌 70% 比例实心形变图形（`onPrimaryContainer`），与官网 1:1 比例一致；
 * - 6 种官方经典饱满几何体轮播：7 叶波浪曲奇 → 饱满椭圆 → 10 叶柔瓣晴日 → 真圆角五边形 → 4 叶柔曲奇 → 饱满胶囊；
 * - 每步以 `spring(dampingRatio=0.60f, stiffness=200f)` 弹性变形并叠加 `+90°` 弹簧旋转 + 4666ms/圈持续缓慢自转。
 */
@Composable
fun MorphingWorkingIndicator(
    color: Color,
    containerColor: Color = Color.Transparent,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    val shapeCount = MD3_EXPRESSIVE_SHAPES.size
    var shapeIndex by remember { mutableIntStateOf(0) }
    val morphProgress = remember { Animatable(0f) }

    // 持续舒缓基础旋转（7200ms/圈，配合每步 60° 弹簧转角，节奏与官网视频一致：约 1 秒/形变）
    val infiniteTransition = rememberInfiniteTransition(label = "md3-loading-spin")
    val baseRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "base-rotation",
    )

    // 每 ~1.0 秒以果冻弹簧连续形变到下一个饱满几何体：
    // 先完成 0->1 形变（含弹簧过冲），在目标造型上自然停顿 320ms，再在同一帧把 (step, 1f) 无缝交接为 (step+1, 0f)，零跳变。
    LaunchedEffect(Unit) {
        while (true) {
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 110f,
                ),
            )
            delay(320L)
            shapeIndex += 1
            morphProgress.snapTo(0f)
        }
    }

    val fromRadii = MD3_EXPRESSIVE_SHAPES[shapeIndex % shapeCount]
    val toRadii = MD3_EXPRESSIVE_SHAPES[(shapeIndex + 1) % shapeCount]
    val path = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outerR = minOf(cx, cy)
        val hasContainer = containerColor.alpha > 0.01f
        if (hasContainer) {
            drawCircle(
                color = containerColor,
                radius = outerR,
                center = Offset(cx, cy),
            )
        }

        val maxR = outerR * if (hasContainer) 0.72f else 0.90f
        val t = morphProgress.value
        val totalRotation = (baseRotation + (shapeIndex + t) * 60f) % 360f

        path.reset()
        val steps = MD3_SHAPE_SAMPLES
        for (i in 0 until steps) {
            val rNorm = (fromRadii[i] + (toRadii[i] - fromRadii[i]) * t).coerceIn(0.45f, 1.08f)
            val r = maxR * rNorm
            val x = cx + r * MD3_COS_TABLE[i]
            val y = cy + r * MD3_SIN_TABLE[i]
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        rotate(degrees = totalRotation, pivot = Offset(cx, cy)) {
            drawPath(path = path, color = color)
        }
    }
}

private const val MD3_SHAPE_SAMPLES = 72
private val MD3_COS_TABLE = FloatArray(MD3_SHAPE_SAMPLES) { i ->
    cos(2.0 * PI * i / MD3_SHAPE_SAMPLES).toFloat()
}
private val MD3_SIN_TABLE = FloatArray(MD3_SHAPE_SAMPLES) { i ->
    sin(2.0 * PI * i / MD3_SHAPE_SAMPLES).toFloat()
}

private fun samplePolarShape(radiusAt: (Float) -> Float): FloatArray =
    FloatArray(MD3_SHAPE_SAMPLES) { i ->
        radiusAt((2.0 * PI * i / MD3_SHAPE_SAMPLES).toFloat())
    }

/**
 * 精确采样圆角正 N 边形（直边 + 精确圆弧倒角），用于还原 MD3 官网 RoundedPentagon。
 */
private fun sampleRoundedRegularPolygon(sides: Int, cornerRadius: Float): FloatArray {
    val innerR = 1f - cornerRadius
    val step = (2.0 * PI / sides).toFloat()
    val vx = FloatArray(sides) { k -> innerR * cos(k * step) }
    val vy = FloatArray(sides) { k -> innerR * sin(k * step) }

    fun distToInnerPolygon(px: Float, py: Float): Float {
        var inside = true
        var minDistSq = Float.MAX_VALUE
        for (k in 0 until sides) {
            val nx = (k + 1) % sides
            val ax = vx[k]
            val ay = vy[k]
            val bx = vx[nx]
            val by = vy[nx]
            val ex = bx - ax
            val ey = by - ay
            // 逆时针多边形：叉积 < 0 表示在边外侧
            if (ex * (py - ay) - ey * (px - ax) < 0f) inside = false
            val lenSq = ex * ex + ey * ey
            val proj = (((px - ax) * ex + (py - ay) * ey) / lenSq).coerceIn(0f, 1f)
            val dx = px - (ax + proj * ex)
            val dy = py - (ay + proj * ey)
            val dSq = dx * dx + dy * dy
            if (dSq < minDistSq) minDistSq = dSq
        }
        return if (inside) -sqrt(minDistSq) else sqrt(minDistSq)
    }

    return samplePolarShape { theta ->
        val c = cos(theta)
        val s = sin(theta)
        var lo = 0f
        var hi = 1.15f
        repeat(18) {
            val mid = (lo + hi) * 0.5f
            if (distToInnerPolygon(mid * c, mid * s) <= cornerRadius) lo = mid else hi = mid
        }
        lo
    }
}

/**
 * 与 Material Design 3 官网 LoadingIndicator 1:1 对齐的 6 种饱满有机几何体：
 * 1. Cookie7Sided（7 叶柔波曲奇，对应官网 00:00）
 * 2. Oval（饱满椭圆，对应官网 00:01）
 * 3. SoftBurst（10 叶饱满柔瓣，对应官网 00:02）
 * 4. RoundedPentagon（直边圆角五边形，对应官网 00:03）
 * 5. Cookie4Sided（4 叶柔曲奇）
 * 6. Pill（饱满圆润胶囊）
 */
private val MD3_EXPRESSIVE_SHAPES: List<FloatArray> = listOf(
    // 1. Cookie7Sided — 7 叶柔和波浪曲奇
    samplePolarShape { theta -> 0.89f + 0.09f * cos(7f * theta) },
    // 2. Oval — 饱满柔和椭圆
    samplePolarShape { theta ->
        val c = cos(theta) / 0.96f
        val s = sin(theta) / 0.66f
        1f / sqrt(c * c + s * s)
    },
    // 3. SoftBurst — 10 叶饱满柔瓣晴日
    samplePolarShape { theta -> 0.85f + 0.13f * cos(10f * theta) },
    // 4. RoundedPentagon — 真圆角正五边形（直边 + 饱满圆角）
    sampleRoundedRegularPolygon(sides = 5, cornerRadius = 0.28f),
    // 5. Cookie4Sided — 4 叶圆润曲奇
    samplePolarShape { theta -> 0.85f + 0.13f * cos(4f * theta) },
    // 6. Pill — 饱满圆角胶囊
    samplePolarShape { theta ->
        val c = abs(cos(theta)) / 0.96f
        val s = abs(sin(theta)) / 0.64f
        1f / (c.pow(4) + s.pow(4)).pow(0.25f)
    },
)

@Composable
fun TopBarAgentStatusPill(
    agentState: AgentState,
    modifier: Modifier = Modifier,
) {
    val bgColor = when (agentState.status) {
        AgentStatus.WORKING -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        AgentStatus.WAITING -> Color(0x33F0B443)
        AgentStatus.DONE -> Color(0x338CD98A)
        AgentStatus.READY -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
        AgentStatus.NONE -> Color.Transparent
    }
    val borderColor = when (agentState.status) {
        AgentStatus.WORKING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        AgentStatus.WAITING -> Color(0x66F0B443)
        AgentStatus.DONE -> Color(0x668CD98A)
        AgentStatus.READY -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        AgentStatus.NONE -> Color.Transparent
    }
    val textColor = when (agentState.status) {
        AgentStatus.WORKING -> MaterialTheme.colorScheme.onPrimaryContainer
        AgentStatus.WAITING -> Color(0xFFF0B443)
        AgentStatus.DONE -> MaterialTheme.colorScheme.tertiary
        AgentStatus.READY -> MaterialTheme.colorScheme.onSecondaryContainer
        AgentStatus.NONE -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProjectStatusGlyph(
            isTerminalRunning = true,
            agentState = agentState,
            size = 20.dp,
            contained = false,
        )
        Text(
            text = agentState.displayLabel(),
            color = textColor,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
