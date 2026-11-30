package com.agentmanager.ui.splash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.ShellInfo
import com.agentmanager.service.ShellDetector
import com.agentmanager.ui.theme.AmbientMeshBackground
import com.agentmanager.ui.theme.AppThemeBundle
import com.winterm.nativebridge.NativeLoader
import com.winterm.render.FontManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 启动转场共享状态，由 SplashChoreography 驱动主界面揭幕与左上角 Logo 无缝交接：
 * - [isActive]：启动转场是否仍在进行
 * - [hideSidebarBrand]：飞行/微振阶段隐藏主界面真实左上角 Logo
 * - [revealActive]：是否处于 Act 6 极光羽化圆形揭幕阶段
 * - [revealRadiusPx] / [revealFeatherPx] / [revealCenterPx]：主界面径向羽化遮罩参数
 */
data class SplashRevealState(
    val isActive: Boolean = true,
    val hideSidebarBrand: Boolean = true,
    val revealActive: Boolean = false,
    val revealRadiusPx: Float = 0f,
    val revealFeatherPx: Float = 110f,
    val revealCenterPx: Offset = Offset(45f, 45f),
)

/**
 * 六幕电影级共享元素启动页 + 全链路硬件预热：
 * 1. Logo 单独淡入回弹（640ms）
 * 2. Logo 微微上抬 + 四色进度条淡入（580ms）
 * 3. 预热加载（1450ms，并行完成 Skia Blur PSO / NativeLoader / ShellDetector / FontManager）
 * 4. 进度条消隐 + Logo 一气呵成向下兜弧回旋飞入左上角并连续形变（1280ms）
 * 5. 落位压缩微振聚能（280ms）
 * 6. 弹性挣开 + 宽幅四色极光涟漪羽化圆形揭幕主界面（1380ms）
 */
@Composable
fun SplashChoreographyOverlay(
    bundle: AppThemeBundle,
    targetBrandIconPosPx: Offset?,
    onRevealStateChange: (SplashRevealState) -> Unit,
    onWarmupComplete: (shells: List<ShellInfo>) -> Unit,
    awaitBackendReady: suspend () -> Unit = {},
) {
    val density = LocalDensity.current.density

    var phase by remember { mutableIntStateOf(1) }
    var warmupBlurRadius by remember { mutableStateOf(4.dp) }

    // 飞行 Logo 动画状态（单位：dp / sp / px）
    var logoAlpha by remember { mutableFloatStateOf(0f) }
    var logoXpx by remember { mutableFloatStateOf(0f) }
    var logoYpx by remember { mutableFloatStateOf(0f) }
    var logoScale by remember { mutableFloatStateOf(0.88f) }
    var logoTiltDeg by remember { mutableFloatStateOf(0f) }
    var squircleScale by remember { mutableFloatStateOf(1f) }
    var squircleRotDeg by remember { mutableFloatStateOf(0f) }
    var iconSizeDp by remember { mutableFloatStateOf(68f) }
    var glyphSizeDp by remember { mutableFloatStateOf(36f) }
    var iconRadiusDp by remember { mutableFloatStateOf(22f) }
    var titleSizeSp by remember { mutableFloatStateOf(30f) }
    var logoGapDp by remember { mutableFloatStateOf(16f) }
    var chargeGlowAlpha by remember { mutableFloatStateOf(0f) }

    // 进度条动画状态
    var progressAlpha by remember { mutableFloatStateOf(0f) }
    var progressOffsetYdp by remember { mutableFloatStateOf(56f) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("正在唤醒终端内核…") }

    // 遮罩与极光波前状态
    var backdropAlpha by remember { mutableFloatStateOf(1f) }
    var revealProgress by remember { mutableFloatStateOf(0f) }
    var revealRadiusPx by remember { mutableFloatStateOf(0f) }
    var revealFeatherPx by remember { mutableFloatStateOf(110f * density) }
    var revealCenterPx by remember { mutableStateOf(Offset(45f * density, 45f * density)) }
    var chargeOrbProgress by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val vwPx = maxWidth.value * density
        val vhPx = maxHeight.value * density

        LaunchedEffect(vwPx, vhPx) {
            if (vwPx <= 0f || vhPx <= 0f) return@LaunchedEffect

            // 启动后台真实预热任务（与动画并行）
            val warmupDeferred = async(Dispatchers.IO) {
                coroutineScope {
                    val nativeTask = async { runCatching { NativeLoader.ensureLoaded() } }
                    val shellTask = async { ShellDetector.detectAll() }
                    val fontTask = async { runCatching { FontManager.availableMonospaceFonts() } }
                    nativeTask.await()
                    val shells = shellTask.await()
                    fontTask.await()
                    shells
                }
            }

            // Skia Blur 多档卷积核 PSO 后台扫频预热
            val blurJob = async {
                warmupBlurRadius = 4.dp
                delay(320L)
                warmupBlurRadius = 9.dp
                delay(320L)
                warmupBlurRadius = 14.dp
            }

            // 估算起始中心 Logo 宽（68dp icon + 16dp gap + ~205dp title = ~289dp）
            val startWidthPx = 289f * density
            val startHeightPx = 68f * density
            val startX = (vwPx - startWidthPx) * 0.5f
            val startY = (vhPx - startHeightPx) * 0.5f

            logoXpx = startX
            logoYpx = startY

            // === Act 1: 单独淡入 Logo（640ms） ===
            phase = 1
            runFrameTween(640L) { raw ->
                logoAlpha = easeOutCubic(raw)
                logoScale = lerp(0.88f, 1.0f, easeOutBack(raw))
            }
            delay(200L)

            // === Act 2: Logo 微微上抬 + 进度条淡入（580ms） ===
            phase = 2
            val liftY = startY - 28f * density
            runFrameTween(580L) { raw ->
                val e = easeOutCubic(raw)
                logoYpx = lerp(startY, liftY, e)
                logoScale = 1f
                progressAlpha = e
                progressOffsetYdp = lerp(56f, 36f, e)
            }

            // === Act 3: 进度条走完（1450ms） ===
            phase = 3
            runFrameTween(1450L) { raw ->
                val e = easeInOutQuart(raw)
                progressFraction = e
                statusText = when {
                    raw < 0.35f -> "正在唤醒终端内核…"
                    raw < 0.72f -> "正在预热 Skia GPU 渲染管线…"
                    raw < 0.94f -> "正在加载本机编程字体…"
                    else -> "就绪"
                }
            }
            val detectedShells = warmupDeferred.await()
            awaitBackendReady()
            blurJob.await()
            delay(140L)

            // 读取真实左上角 Sidebar Logo 坐标（带合理兜底）
            val endPos = targetBrandIconPosPx ?: Offset(30f * density, 26f * density)
            val endX = endPos.x
            val endY = endPos.y
            val centerPt = Offset(endX + 15f * density, endY + 15f * density)
            revealCenterPx = centerPt

            // === Act 4: 一气呵成！进度条消隐 + 单条三次贝塞尔曲线向下兜弧回旋飞入左上角（1280ms） ===
            phase = 4
            val p1x = startX + 24f * density
            val p1y = liftY + 235f * density
            val p2x = (endX - 42f * density).coerceAtLeast(6f * density)
            val p2y = liftY + 165f * density

            runFrameTween(1280L) { raw ->
                val progFade = (raw / 0.26f).coerceIn(0f, 1f)
                progressAlpha = 1f - easeOutCubic(progFade)
                progressOffsetYdp = lerp(36f, 56f, easeOutCubic(progFade))

                val e = easeInOutCubic(raw)
                logoXpx = cubicBezier(startX, p1x, p2x, endX, e)
                logoYpx = cubicBezier(liftY, p1y, p2y, endY, e)

                val morphT = easeInOutSine(((e - 0.22f) / 0.78f).coerceIn(0f, 1f))
                iconSizeDp = lerp(68f, 30f, morphT)
                glyphSizeDp = lerp(36f, 18f, morphT)
                iconRadiusDp = lerp(22f, 10f, morphT)
                titleSizeSp = lerp(30f, 16f, morphT)
                logoGapDp = lerp(16f, 10f, morphT)
                logoTiltDeg = (sin(e * PI) * -6.0).toFloat()
            }
            logoTiltDeg = 0f

            // === Act 5: 落位压缩微振聚能（280ms） ===
            phase = 5
            runFrameTween(280L) { raw ->
                val e = easeInOutSine(raw)
                chargeOrbProgress = e
                chargeGlowAlpha = e
                squircleScale = lerp(1.0f, 0.82f, e)
                val env = sin(raw * PI).toFloat()
                val vibX = (sin(raw * PI * 7.5) * 1.8 * env).toFloat() * density
                val vibY = (cos(raw * PI * 6.5) * 1.4 * env).toFloat() * density
                squircleRotDeg = (sin(raw * PI * 7.0) * 3.5 * env).toFloat()
                logoXpx = endX + vibX
                logoYpx = endY + vibY
            }
            squircleRotDeg = 0f
            logoXpx = endX
            logoYpx = endY

            // === Act 6: 瞬间挣开弹射 + 从左上角 Logo 原点绽放宽幅四色极光涟漪羽化揭幕（1480ms） ===
            phase = 6
            chargeOrbProgress = 0f
            val maxR = hypot((vwPx - centerPt.x).toDouble(), (vhPx - centerPt.y).toDouble()).toFloat() + 340f * density
            var handedOff = false

            runFrameTween(1480L) { raw ->
                // 先蓄势起步（清晰看见光环紧贴左上角 Logo 诞生并扫过侧边栏），再平滑加速席卷全屏
                val e = revealWaveEase(raw)
                val r = lerp(16f * density, maxR, e)
                val feather = lerp(28f * density, 300f * density, easeOutCubic(e))
                revealProgress = raw
                revealRadiusPx = r
                revealFeatherPx = feather
                backdropAlpha = (1f - ((raw - 0.78f) / 0.22f).coerceIn(0f, 1f))

                if (!handedOff) {
                    if (raw < 0.20f) {
                        val pt = raw / 0.20f
                        squircleScale = if (pt < 0.45f) {
                            lerp(0.82f, 1.24f, easeOutCubic(pt / 0.45f))
                        } else {
                            lerp(1.24f, 1.0f, easeOutCubic((pt - 0.45f) / 0.55f))
                        }
                        chargeGlowAlpha = (1f - pt).coerceAtLeast(0f)
                    } else {
                        handedOff = true
                        squircleScale = 1f
                        chargeGlowAlpha = 0f
                        logoAlpha = 0f
                    }
                }

                onRevealStateChange(
                    SplashRevealState(
                        isActive = true,
                        hideSidebarBrand = !handedOff,
                        revealActive = true,
                        revealRadiusPx = r,
                        revealFeatherPx = feather,
                        revealCenterPx = centerPt,
                    ),
                )
            }

            onRevealStateChange(
                SplashRevealState(
                    isActive = false,
                    hideSidebarBrand = false,
                    revealActive = false,
                ),
            )
            onWarmupComplete(detectedShells)
        }

        // 1. 启动页深邃极光背景（Act 1-5 完整覆盖，Act 6 在极光波前圆内同步挖空，确保 Logo 处即刻清晰揭幕）
        if (backdropAlpha > 0.005f) {
            val backdropModifier = Modifier
                .fillMaxSize()
                .alpha(backdropAlpha)
                .then(
                    if (phase == 6) {
                        Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val r = revealRadiusPx.coerceAtLeast(1f)
                                val innerR = (r - revealFeatherPx).coerceAtLeast(0f)
                                val innerStop = (innerR / r).coerceIn(0f, 0.98f)
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colorStops = arrayOf(
                                            0f to Color.Black,
                                            innerStop to Color.Black,
                                            1f to Color.Transparent,
                                        ),
                                        center = revealCenterPx,
                                        radius = r,
                                    ),
                                    blendMode = BlendMode.DstOut,
                                )
                            }
                    } else {
                        Modifier
                    },
                )
            Box(modifier = backdropModifier) {
                AmbientMeshBackground(bundle = bundle)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0x2810121C), Color(0x9A000000)),
                            ),
                        ),
                )
                // 隐形 Skia Blur 多档卷积核 PSO 预热层
                if (phase <= 3) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.015f)
                            .blur(warmupBlurRadius)
                            .background(bundle.colorScheme.primary.copy(alpha = 0.25f)),
                    )
                }
            }
        }

        // 2. Act 5 聚能微光 & Act 6 宽幅四色极光涟漪能量波前（纯 Skia GPU 绘制）
        if (phase == 5 || phase == 6) {
            AuroraRevealWavefrontCanvas(
                phase = phase,
                centerPx = revealCenterPx,
                chargeProgress = chargeOrbProgress,
                revealProgress = revealProgress,
                revealRadiusPx = revealRadiusPx,
                revealFeatherPx = revealFeatherPx,
                density = density,
            )
        }

        // 3. 进度条区域（屏幕中心偏下，Act 2 淡入 → Act 4 消隐）
        if (progressAlpha > 0.005f) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .offset(y = progressOffsetYdp.dp)
                        .alpha(progressAlpha)
                        .width(280.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(280.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.12f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .width((280f * progressFraction).dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFF2E6BFF),
                                            Color(0xFF14B866),
                                            Color(0xFFE5A93B),
                                            Color(0xFFD94660),
                                        ),
                                    ),
                                ),
                        )
                    }
                    Text(
                        text = statusText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        // 4. 共享元素飞行 Logo（全程精准映射物理像素坐标，从中心飞入左侧栏左上角）
        if (logoAlpha > 0.005f) {
            Row(
                modifier = Modifier
                    .offset { IntOffset(logoXpx.roundToInt(), logoYpx.roundToInt()) }
                    .graphicsLayer {
                        alpha = logoAlpha
                        scaleX = logoScale
                        scaleY = logoScale
                        rotationZ = logoTiltDeg
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(logoGapDp.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(iconSizeDp.dp)
                        .graphicsLayer {
                            scaleX = squircleScale
                            scaleY = squircleScale
                            rotationZ = squircleRotDeg
                        }
                        .clip(RoundedCornerShape(iconRadiusDp.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = (0.16f + chargeGlowAlpha * 0.48f).coerceIn(0f, 0.7f)),
                            shape = RoundedCornerShape(iconRadiusDp.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(glyphSizeDp.dp),
                    )
                }
                Text(
                    text = "AgentManager",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = titleSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * 纯 Compose + Skia GPU 极光能量波前渲染：
 * - Act 5：聚能微光点向左上角 Logo 圆心收缩；
 * - Act 6：超宽极光光带 + 柔焦四色流转 SweepGradient 极光环 + 柔和中心亮带（全程 BlendMode.Plus 叠加）。
 */
@Composable
private fun AuroraRevealWavefrontCanvas(
    phase: Int,
    centerPx: Offset,
    chargeProgress: Float,
    revealProgress: Float,
    revealRadiusPx: Float,
    revealFeatherPx: Float,
    density: Float,
) {
    val raw = revealProgress.coerceIn(0f, 1f)
    val e = revealWaveEase(raw)
    val fadeIn = easeOutCubic((raw / 0.06f).coerceIn(0f, 1f))
    val fadeOut = easeInOutSine((1f - ((raw - 0.68f) / 0.32f).coerceIn(0f, 1f)))
    // 从 Act 5 聚能微光无缝爆发：raw=0 即有明显亮度，紧贴 Logo 边缘绽放并随波前淡出
    val alpha = if (phase == 6) (lerp(0.58f, 0.96f, fadeIn) * fadeOut).coerceIn(0f, 1f) else 0f

    // 1. 聚能微光点（Act 5）& 超宽极光光晕波带（Act 6）
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (phase == 5 && chargeProgress > 0.01f) {
            val chargeR = lerp(52f * density, 22f * density, chargeProgress)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF78BEFF).copy(alpha = chargeProgress * 0.72f),
                        Color(0xFF9B51FF).copy(alpha = chargeProgress * 0.34f),
                        Color.Transparent,
                    ),
                    center = centerPx,
                    radius = chargeR,
                ),
                radius = chargeR,
                center = centerPx,
                blendMode = BlendMode.Plus,
            )
            return@Canvas
        }

        if (phase != 6 || alpha <= 0.005f) return@Canvas

        // 光带宽度随半径从小到大自然舒展，起点紧贴 Logo 边缘，扫过全屏时化作宽幅极光波带
        val widthGrow = easeOutCubic(e)
        val bandWidth = lerp(42f * density, 360f * density, widthGrow)
        val rInner = (revealRadiusPx - bandWidth * 0.72f).coerceAtLeast(0f)
        val rOuter = revealRadiusPx + bandWidth * 0.40f
        if (rOuter > 1f) {
            val innerStop = (rInner / rOuter).coerceIn(0f, 0.98f)
            val span = 1f - innerStop
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        innerStop to Color.Transparent,
                        (innerStop + span * 0.24f) to Color(0xFF9B51FF).copy(alpha = alpha * 0.28f),
                        (innerStop + span * 0.48f) to Color(0xFF2E8CFF).copy(alpha = alpha * 0.54f),
                        (innerStop + span * 0.68f) to Color(0xFF1BD8E8).copy(alpha = alpha * 0.44f),
                        (innerStop + span * 0.84f) to Color(0xFFFFBE5A).copy(alpha = alpha * 0.20f),
                        1f to Color.Transparent,
                    ),
                    center = centerPx,
                    radius = rOuter,
                ),
                radius = rOuter,
                center = centerPx,
                blendMode = BlendMode.Plus,
            )
        }
    }

    // 2. 宽幅柔焦四色流转极光环 + 柔和白色雾带（GPU 高斯柔焦）
    if (phase == 6 && alpha > 0.005f) {
        val widthGrow = easeOutCubic(e)
        Canvas(modifier = Modifier.fillMaxSize().blur(18.dp)) {
            val ringR = (revealRadiusPx - revealFeatherPx * 0.28f).coerceAtLeast(10f * density)
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFF2E6BFF).copy(alpha = alpha * 0.76f),
                        Color(0xFF14B866).copy(alpha = alpha * 0.68f),
                        Color(0xFFE5A93B).copy(alpha = alpha * 0.64f),
                        Color(0xFFD94660).copy(alpha = alpha * 0.70f),
                        Color(0xFF2E6BFF).copy(alpha = alpha * 0.76f),
                    ),
                    center = centerPx,
                ),
                radius = ringR,
                center = centerPx,
                style = Stroke(width = lerp(14f * density, 92f * density, widthGrow)),
                blendMode = BlendMode.Plus,
            )
            drawCircle(
                color = Color.White.copy(alpha = alpha * 0.34f),
                radius = (revealRadiusPx - revealFeatherPx * 0.24f).coerceAtLeast(10f * density),
                center = centerPx,
                style = Stroke(width = lerp(4f * density, 14f * density, widthGrow)),
                blendMode = BlendMode.Plus,
            )
        }
    }
}

private suspend fun runFrameTween(durationMs: Long, onUpdate: (Float) -> Unit) {
    val durationNanos = durationMs * 1_000_000.0
    val startNanos = withFrameNanos { it }
    while (true) {
        val now = withFrameNanos { it }
        val raw = ((now - startNanos) / durationNanos).toFloat().coerceIn(0f, 1f)
        onUpdate(raw)
        if (raw >= 1f) break
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)
private fun easeInOutCubic(t: Float): Float = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
private fun easeInOutQuart(t: Float): Float = if (t < 0.5f) 8f * t.pow(4) else 1f - (-2f * t + 2f).pow(4) / 2f
private fun easeInOutSine(t: Float): Float = (-(cos(PI * t) - 1.0) / 2.0).toFloat()

/**
 * 极光涟漪扩散曲线：前 25% 从 Logo 边缘柔和蓄势展开（让人眼清楚看见光环从 Logo 诞生），
 * 中后段舒展加速扫过整屏并优雅收尾。
 */
private fun revealWaveEase(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return cubicBezier(0f, 0.04f, 0.58f, 1f, c)
}
private fun easeOutBack(t: Float): Float {
    val c1 = 1.35f
    val c3 = c1 + 1f
    return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
}
private fun cubicBezier(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val u = 1f - t
    return u * u * u * p0 + 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t * p3
}
