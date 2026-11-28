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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.RRect as SkiaRRect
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
uniform float uUndulate;
uniform float uCurtain;
uniform float uDepth;
uniform float uIntensity;
uniform float uSpeed;

float hash(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123);
}

// 超顺滑五次 Hermite 噪声（零锯齿、零块状感）
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// Interleaved Gradient Noise（IGN）：在任意屏幕分辨率下均无精度退化，彻底消除暗部 8-bit 色带割裂
float ign(float2 p) {
    float3 magic = float3(0.06711056, 0.00583715, 52.9829189);
    return fract(magic.z * fract(dot(p, magic.xy)));
}

// 3 层低频丝绒烟气 fBM（带旋转打破网格轴向）
float fbm(float2 p) {
    float2x2 rot = float2x2(0.80, -0.60, 0.60, 0.80);
    float v = 0.0;
    float a = 0.54;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = rot * p * 2.02 + float2(1.7, 9.2);
        a *= 0.48;
    }
    return v;
}

// 1:1 对齐 Gemini App 思考态四色吸顶流转：钴蓝 → 翠绿 → 琥珀金 → 珊瑚紫红 → 钴蓝
float3 geminiPalette(float phase) {
    float p = fract(phase) * 4.0;
    float3 cBlue  = float3(0.07, 0.34, 1.00);
    float3 cGreen = float3(0.03, 0.66, 0.28);
    float3 cAmber = float3(0.88, 0.62, 0.04);
    float3 cCoral = float3(0.80, 0.20, 0.42);

    if (p < 1.0) return mix(cBlue,  cGreen, smoothstep(0.0, 1.0, p));
    if (p < 2.0) return mix(cGreen, cAmber, smoothstep(0.0, 1.0, p - 1.0));
    if (p < 3.0) return mix(cAmber, cCoral, smoothstep(0.0, 1.0, p - 2.0));
    return mix(cCoral, cBlue, smoothstep(0.0, 1.0, p - 3.0));
}

half4 main(float2 fragCoord) {
    // Skia 坐标系：y=0 在顶部，y=1 在底部
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float t = iTime * uSpeed;

    // 1. 四色流转（主色 + 错相邻色 + 深层底雾）
    float cyclePhase = t * 0.085;
    float3 mainColor = geminiPalette(cyclePhase);
    float3 auxColor  = geminiPalette(cyclePhase + 0.16);
    float3 deepColor = geminiPalette(cyclePhase - 0.10) * 0.65;

    // 2. 低频域扭曲（Domain Warping）：制造轻盈翻涌的烟气流动感
    float2 smokeCoord = float2(uv.x * 2.15, uv.y * 1.45);
    float warpX = fbm(smokeCoord + float2(t * 0.14, -t * 0.09)) - 0.5;
    float warpY = fbm(smokeCoord * 1.15 + float2(-t * 0.11, t * 0.12) + 4.3) - 0.5;
    float2 warpedUv = uv + float2(warpX * 0.16, warpY * 0.14) * uUndulate;

    // 3. 顶部极光下边缘有机波浪起伏（双叶垂落 + 烟气缺口）
    float wave1 = sin(uv.x * 4.2 + t * 0.48) * 0.075;
    float wave2 = cos(uv.x * 7.6 - t * 0.34 + 1.4) * 0.045;
    float smokeEdge = (fbm(float2(uv.x * 2.4 + t * 0.16, t * 0.10)) - 0.48) * 0.24;
    float edgeDepth = uDepth + (wave1 + wave2 + smokeEdge) * uUndulate;

    float primaryVeil = 1.0 - smoothstep(0.02, max(edgeDepth + 0.18, 0.08), warpedUv.y);
    primaryVeil = pow(clamp(primaryVeil, 0.0, 1.0), 1.35);

    // 第二层错位烟雾副幕
    float smokeEdge2 = (fbm(float2(uv.x * 2.9 - t * 0.13 + 7.1, t * 0.12)) - 0.5) * 0.26;
    float edgeDepth2 = uDepth * 0.88 + (cos(uv.x * 5.0 - t * 0.42) * 0.07 + smokeEdge2) * uUndulate;
    float auxVeil = 1.0 - smoothstep(0.04, max(edgeDepth2 + 0.20, 0.10), warpedUv.y + warpY * 0.06 * uUndulate);
    auxVeil = pow(clamp(auxVeil, 0.0, 1.0), 1.55);

    // 4. 纵向极光垂幕光柱褶皱（宽柔过渡，避免局部过陡的亮暗断崖）
    float curtainNoise1 = fbm(float2(warpedUv.x * 3.2 + t * 0.13, warpedUv.y * 0.72 - t * 0.11));
    float curtainNoise2 = fbm(float2(warpedUv.x * 4.8 - t * 0.10 + 3.2, warpedUv.y * 0.90 - t * 0.14));
    float curtainFolds = mix(1.0, 0.52 + 0.82 * smoothstep(0.12, 0.90, curtainNoise1 * 0.65 + curtainNoise2 * 0.35), uCurtain * 0.85);

    float wisp = smoothstep(0.24, 0.84, fbm(float2(warpedUv.x * 3.6 - t * 0.15, warpedUv.y * 2.0 - t * 0.12)));
    float edgeBand = primaryVeil * (1.0 - smoothstep(0.0, 0.38, uv.y) * 0.25);

    float xGlow = 0.72 + 0.28 * exp(-pow((uv.x - (0.50 + 0.18 * sin(t * 0.25))) * 1.4, 2.0));

    // 5. 体积感混色
    float3 topLight = float3(0.0);
    topLight += deepColor * (primaryVeil * 0.32);
    topLight += mainColor * (edgeBand * curtainFolds * xGlow * 0.56);
    topLight += auxColor  * (auxVeil * (0.45 + 0.55 * wisp) * 0.32);

    float topCrown = exp(-uv.y * 6.5) * (0.55 + 0.45 * curtainNoise1);
    topLight += mix(mainColor, float3(0.92, 0.96, 1.0), 0.28) * (topCrown * 0.16);

    topLight *= uIntensity;
    topLight *= (1.0 - smoothstep(0.32, 0.92, uv.y));

    float3 col;
    if (uLightMode > 0.5) {
        float lum = clamp(length(topLight) * 0.48, 0.0, 0.46);
        col = mix(uBaseColor, mix(float3(1.0), mainColor, 0.48), lum);
    } else {
        col = uBaseColor + topLight;
        col = col / (1.0 + col * 0.35);
    }

    // 三角分布 IGN 抖动（±1.25/255），彻底消除暗部琥珀/深蓝渐变 8-bit 色带割裂线
    float d1 = ign(fragCoord + float2(fract(iTime) * 17.0, 0.0));
    float d2 = ign(fragCoord + float2(0.0, fract(iTime) * 23.0 + 13.7));
    float dither = (d1 + d2 - 1.0) * (1.25 / 255.0);
    col = clamp(col + dither, 0.0, 1.0);

    return half4(half3(col), 1.0);
}
""".trimIndent()

/**
 * Gemini App 思考态吸顶极光垂幕 + 烟气起伏着色器（SkSL GPU Fragment Shader）：
 * - 低频 3 层域扭曲丝绒 fBM 雕塑有机起伏的下边缘与纵向极光垂幕；
 * - 支持在设置面板中实时调节边缘起伏、垂幕纹理、垂落深度、亮度与速度。
 */
@Composable
fun AmbientMeshBackground(
    bundle: AppThemeBundle,
    aurora: com.agentmanager.model.AuroraConfig = com.agentmanager.model.AuroraConfig.Default,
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
            builder.uniform("uUndulate", aurora.undulate)
            builder.uniform("uCurtain", aurora.curtain)
            builder.uniform("uDepth", aurora.depth)
            builder.uniform("uIntensity", aurora.intensity)
            builder.uniform("uSpeed", aurora.speed)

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
 * 微软 Fluent Design — Reveal Highlight（指针动态点光源全局状态）：
 * 仅在窗口根部写入坐标，各控件在 Draw 阶段读取，鼠标移动全程零 Compose 重组。
 */
class RevealPointerState {
    var positionInWindow by mutableStateOf(Offset.Unspecified)
    var enabled by mutableStateOf(true)
    var liquidGlassEnabled by mutableStateOf(true)
    var lightMode by mutableStateOf(false)
}

val LocalRevealPointer = compositionLocalOf { RevealPointerState() }

/**
 * Fluent Reveal Highlight 修饰符（邻近边缘高光 + 悬停柔和聚光）：
 * - 鼠标靠近控件（即使在外部）时，使用以指针为圆心的 GPU 径向渐变精准照亮圆角边框；
 * - 鼠标进入控件内部时，额外叠加一层柔和跟随指针的径向表面光斑；
 * - 超出照射半径直接跳过绘制，零多余 GPU 开销。
 */
fun Modifier.fluentRevealHighlight(
    cornerRadius: Dp,
    borderRadius: Dp = 165.dp,
    surfaceRadius: Dp = 130.dp,
    borderAlpha: Float = 0.56f,
    surfaceAlpha: Float = 0.11f,
    strokeWidth: Dp = 1.25.dp,
): Modifier = composed {
    val revealState = LocalRevealPointer.current
    var originInWindow by remember { mutableStateOf(Offset.Zero) }

    this
        .onGloballyPositioned { coords ->
            originInWindow = coords.positionInWindow()
        }
        .drawWithContent {
            drawContent()
            if (!revealState.enabled) return@drawWithContent
            val global = revealState.positionInWindow
            if (!global.isSpecified) return@drawWithContent

            val local = global - originInWindow
            val borderR = borderRadius.toPx()
            val nearestX = local.x.coerceIn(0f, size.width)
            val nearestY = local.y.coerceIn(0f, size.height)
            val dx = local.x - nearestX
            val dy = local.y - nearestY
            if (dx * dx + dy * dy > borderR * borderR) return@drawWithContent

            val isLight = revealState.lightMode
            val glowColor = if (isLight) Color(0xFF1A1D26) else Color.White
            val effBorderAlpha = if (isLight) borderAlpha * 0.52f else borderAlpha
            val effSurfaceAlpha = if (isLight) surfaceAlpha * 0.65f else surfaceAlpha
            val cr = CornerRadius(cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f))

            // 1. 悬停表面柔和聚光（仅当指针进入或紧贴控件表面时绘制）
            val surfaceR = surfaceRadius.toPx()
            if (effSurfaceAlpha > 0.005f && dx * dx + dy * dy < surfaceR * surfaceR * 0.36f) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = effSurfaceAlpha),
                            glowColor.copy(alpha = effSurfaceAlpha * 0.35f),
                            Color.Transparent,
                        ),
                        center = local,
                        radius = surfaceR,
                    ),
                    cornerRadius = cr,
                )
            }

            // 2. 邻近边缘探照灯高光（圆心可在控件外，自动照亮最靠近指针的一段圆角边框）
            val sw = strokeWidth.toPx()
            val inset = sw * 0.5f
            drawRoundRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to glowColor.copy(alpha = effBorderAlpha),
                        0.45f to glowColor.copy(alpha = effBorderAlpha * 0.42f),
                        1.0f to Color.Transparent,
                    ),
                    center = local,
                    radius = borderR,
                ),
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(
                    (size.width - sw).coerceAtLeast(0f),
                    (size.height - sw).coerceAtLeast(0f),
                ),
                cornerRadius = cr,
                style = Stroke(width = sw),
            )
        }
}

/**
 * 苹果 Liquid Glass 级液态玻璃光学折射着色器（SkSL RuntimeShader + Backdrop ImageFilter）：
 * - 基于圆角矩形精确有向距离场（SDF）计算厚边曲率与法线；
 * - 边缘 24px 弧形倒角对背后实时画面（极光垂幕 + 终端内容）执行真实透镜折射位移 + 微弱 RGB 棱镜色散；
 * - 中心区域保持 0 畸变，确保终端文字与控件绝对锐利；
 * - 叠加双层菲涅耳液态高光环（左上主高光 + 右下内部焦散反光 + 鼠标点光源实时反射）。
 */
internal val LIQUID_GLASS_BACKDROP_SKSL = """
uniform shader content;
uniform float2 uSize;
uniform float uCornerRadius;
uniform float uBezelWidth;
uniform float uRefract;
uniform float uDispersion;
uniform float4 uTintColor;
uniform float uLightMode;
uniform float2 uPointer;

// 圆角矩形精确 SDF（负值在内部，0 在边界）
float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

half4 main(float2 coord) {
    float2 halfSize = max(uSize * 0.5, float2(1.0));
    float r = min(uCornerRadius, min(halfSize.x, halfSize.y));
    float2 p = coord - halfSize;

    float d = sdRoundBox(p, halfSize, r);
    float distFromEdge = max(-d, 0.0);

    // 数值梯度求精确外法线（指向玻璃边界外侧）
    float eps = 1.0;
    float gx = sdRoundBox(p + float2(eps, 0.0), halfSize, r) - sdRoundBox(p - float2(eps, 0.0), halfSize, r);
    float gy = sdRoundBox(p + float2(0.0, eps), halfSize, r) - sdRoundBox(p - float2(0.0, eps), halfSize, r);
    float2 normal = normalize(float2(gx, gy) + float2(1e-5, 0.0));

    // 弧形玻璃厚边折射剖面：边缘处弯曲折射，内部平坦无畸变
    float edgeT = clamp(1.0 - distFromEdge / max(uBezelWidth, 1.0), 0.0, 1.0);
    float lensCurve = edgeT * edgeT * (3.0 - 2.0 * edgeT);
    float2 refractOffset = -normal * (lensCurve * uRefract);

    // 真实光学 RGB 棱镜色散（仅在弯曲厚边处生效，中心零色边）
    float2 posR = clamp(coord + refractOffset * (1.0 + uDispersion), float2(0.5), uSize - float2(0.5));
    float2 posG = clamp(coord + refractOffset,                       float2(0.5), uSize - float2(0.5));
    float2 posB = clamp(coord + refractOffset * (1.0 - uDispersion), float2(0.5), uSize - float2(0.5));

    float3 refracted = float3(
        content.eval(posR).r,
        content.eval(posG).g,
        content.eval(posB).b
    );

    // 混合液态玻璃通透本体着色（深色模式保留黑曜石压暗以保障终端文字对比度）
    float3 glassBody = mix(refracted, uTintColor.rgb, uTintColor.a);

    // 内部微弱顶部通透光泽（模拟穹顶天光透入玻璃体）
    float topSheen = exp(-coord.y / max(uSize.y * 0.24, 24.0)) * (uLightMode > 0.5 ? 0.14 : 0.045);
    glassBody += float3(topSheen);

    // 菲涅耳液态边缘高光（左上主光 + 右下内部焦散回光）
    float rimPow = pow(edgeT, 3.0);
    float keyLight = max(dot(normal, normalize(float2(-0.55, -0.83))), 0.0);
    float bounceLight = max(dot(normal, normalize(float2(0.52, 0.85))), 0.0);
    float rimIntensity = rimPow * (0.16 + 0.56 * keyLight + 0.26 * bounceLight);

    // 鼠标点光源在液态玻璃厚边上的实时反射高光
    if (uPointer.x > -5000.0) {
        float distPtr = length(coord - uPointer);
        float ptrGlow = exp(-distPtr / 150.0) * rimPow * 0.65;
        rimIntensity += ptrGlow;
    }

    // 1.5px 锐利水晶外切边高光
    float hairline = smoothstep(2.2, 0.0, distFromEdge) * (0.24 + 0.42 * keyLight + 0.18 * bounceLight);

    // 边缘极细微冷暖玻璃色散泛光
    float3 specTint = mix(float3(0.86, 0.94, 1.0), float3(1.0, 0.94, 0.98), bounceLight);
    if (uLightMode > 0.5) {
        glassBody += float3(1.0) * (rimIntensity * 0.48 + hairline * 0.55);
    } else {
        glassBody += specTint * (rimIntensity * 0.34 + hairline * 0.36);
    }

    return half4(half3(clamp(glassBody, 0.0, 1.0)), 1.0);
}
""".trimIndent()

private val sharedLiquidGlassEffect: RuntimeEffect? by lazy {
    runCatching { RuntimeEffect.makeForShader(LIQUID_GLASS_BACKDROP_SKSL) }.getOrNull()
}

/**
 * 液态玻璃容器（Liquid Glass）：
 * - 开启液态玻璃时：通过 Skia 原生 `SaveLayerRec(backdrop = ImageFilter.makeRuntimeShader)` 实时采样背后画面，
 *   对圆角厚边执行真实光学折射 + 轻柔霜化 + RGB 棱镜色散 + 菲涅耳液态高光环（并响应鼠标点光源）；
 * - 关闭液态玻璃或回退时：平滑退化为轻盈高光描边毛玻璃容器。
 */
@Composable
fun GlassContainer(
    bundle: AppThemeBundle,
    backgroundColor: Color,
    shape: Shape = RoundedCornerShape(20.dp),
    cornerRadius: Dp = 20.dp,
    frostRadius: Dp = 8.dp,
    refractStrength: Float = 14f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val revealState = LocalRevealPointer.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    var originInWindow by remember { mutableStateOf(Offset.Zero) }

    val borderBrush = remember(bundle.specularTopBorder, bundle.specularBottomBorder) {
        Brush.verticalGradient(
            colors = listOf(bundle.specularTopBorder, bundle.specularBottomBorder),
        )
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                originInWindow = coords.positionInWindow()
            }
            .clip(shape)
            .drawWithContent {
                val effect = sharedLiquidGlassEffect
                val useLiquid = revealState.liquidGlassEnabled && effect != null && size.width > 4f && size.height > 4f
                if (useLiquid) {
                    val safeEffect = effect!!
                    val radiusPx = (cornerRadius.toPx()).coerceAtMost(minOf(size.width, size.height) * 0.5f)
                    val sigma = (frostRadius.toPx() * 0.65f).coerceAtLeast(0.5f)
                    val blurFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP)
                    val builder = RuntimeShaderBuilder(safeEffect).apply {
                        uniform("uSize", size.width, size.height)
                        uniform("uCornerRadius", radiusPx)
                        uniform("uBezelWidth", 22f * density)
                        uniform("uRefract", refractStrength * density)
                        uniform("uDispersion", 0.14f)
                        uniform(
                            "uTintColor",
                            backgroundColor.red,
                            backgroundColor.green,
                            backgroundColor.blue,
                            (backgroundColor.alpha * 0.78f).coerceIn(0.18f, 0.88f),
                        )
                        uniform("uLightMode", if (bundle.mode == com.agentmanager.model.ThemeMode.LIGHT) 1f else 0f)
                        val ptr = revealState.positionInWindow
                        if (revealState.enabled && ptr.isSpecified) {
                            val localPtr = ptr - originInWindow
                            uniform("uPointer", localPtr.x, localPtr.y)
                        } else {
                            uniform("uPointer", -9999f, -9999f)
                        }
                    }
                    val liquidFilter = ImageFilter.makeRuntimeShader(builder, "content", blurFilter)
                    try {
                        drawIntoCanvas { canvas ->
                            val skia = canvas.skiaCanvas
                            val saveCount = skia.save()
                            try {
                                skia.clipRRect(SkiaRRect.makeXYWH(0f, 0f, size.width, size.height, radiusPx), true)
                                val bounds = SkiaRect.makeWH(size.width, size.height)
                                skia.saveLayer(SkiaCanvas.SaveLayerRec(bounds = bounds, backdrop = liquidFilter))
                                skia.restore()
                            } finally {
                                skia.restoreToCount(saveCount)
                            }
                        }
                    } finally {
                        liquidFilter.close()
                        blurFilter.close()
                    }
                } else {
                    drawRect(color = backgroundColor)
                }
                drawContent()
            }
            .then(
                if (!revealState.liquidGlassEnabled) {
                    Modifier.border(width = 1.dp, brush = borderBrush, shape = shape)
                } else {
                    Modifier
                },
            ),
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
            .fluentRevealHighlight(
                cornerRadius = corner,
                borderRadius = 155.dp,
                surfaceRadius = 120.dp,
                borderAlpha = if (enabled) 0.58f else 0.16f,
                surfaceAlpha = if (enabled) 0.13f else 0f,
            )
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
