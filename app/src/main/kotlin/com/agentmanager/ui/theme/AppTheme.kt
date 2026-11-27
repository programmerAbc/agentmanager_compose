package com.agentmanager.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.agentmanager.model.ThemeMode
import com.winterm.ui.TerminalTheme
import java.awt.Color as AwtColor

data class AppThemeBundle(
    val mode: ThemeMode,
    val colorScheme: ColorScheme,
    val terminalTheme: TerminalTheme,
    val windowCanvasBackground: Color,
    val ambientGlowPrimary: Color,
    val ambientGlowSecondary: Color,
    val auroraColor1: Color,
    val auroraColor2: Color,
    val auroraColor3: Color,
    val auroraIntensity: Float,
    val glassSidebar: Color,
    val glassTopBar: Color,
    val glassCard: Color,
    val glassOverlay: Color,
    val specularTopBorder: Color,
    val specularBottomBorder: Color,
    val subtleBorder: Color,
    val dwmBorderRgb: Int,
)

object AppThemeFactory {
    val PRESET_SEEDS = listOf(
        "#D97757" to "Claude 橙",
        "#6750A4" to "靛紫",
        "#386A20" to "森林绿",
        "#0061A4" to "海洋蓝",
        "#9C4146" to "玫瑰红",
        "#006A6A" to "青碧",
        "#FFFFFF" to "白色（浅色）",
        "#000000" to "黑色（纯黑）",
    )

    private val LIGHT_ANSI_16 = intArrayOf(
        0xFF1F1F1F.toInt(), 0xFFCD3131.toInt(), 0xFF008000.toInt(), 0xFF949800.toInt(),
        0xFF0451A5.toInt(), 0xFFBC05BC.toInt(), 0xFF0598BC.toInt(), 0xFF555555.toInt(),
        0xFF666666.toInt(), 0xFFCD3131.toInt(), 0xFF14CE14.toInt(), 0xFFB5BA00.toInt(),
        0xFF0451A5.toInt(), 0xFFBC05BC.toInt(), 0xFF0598BC.toInt(), 0xFF1F1F1F.toInt(),
    )

    private val DARK_ANSI_16 = intArrayOf(
        0xFF282C34.toInt(), 0xFFE06C75.toInt(), 0xFF98C379.toInt(), 0xFFE5C07B.toInt(),
        0xFF61AFEF.toInt(), 0xFFC678DD.toInt(), 0xFF56B6C2.toInt(), 0xFFABB2BF.toInt(),
        0xFF7D8798.toInt(), 0xFFE06C75.toInt(), 0xFF98C379.toInt(), 0xFFE5C07B.toInt(),
        0xFF61AFEF.toInt(), 0xFFC678DD.toInt(), 0xFF56B6C2.toInt(), 0xFFFFFFFF.toInt(),
    )

    fun create(seedHex: String): AppThemeBundle {
        return when (ThemeMode.of(seedHex)) {
            ThemeMode.LIGHT -> createWhiteLightTheme()
            ThemeMode.BLACK -> createPureBlackTheme()
            ThemeMode.DARK -> createDynamicDarkTheme(seedHex)
        }
    }

    private fun createWhiteLightTheme(): AppThemeBundle {
        val scheme = lightColorScheme(
            primary = Color(0xFF1B1B1F),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE6E6EC),
            onPrimaryContainer = Color(0xFF111114),
            secondary = Color(0xFF4B4B54),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFECECF1),
            onSecondaryContainer = Color(0xFF1B1B1F),
            tertiary = Color(0xFF237A46),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFF6F6F9),
            onBackground = Color(0xFF18181B),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF18181B),
            surfaceVariant = Color(0xFFEEEEF3),
            onSurfaceVariant = Color(0xFF585862),
            outline = Color(0xFFCCCCD6),
            outlineVariant = Color(0xFFE2E2EA),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            inverseSurface = Color(0xFF242428),
            inverseOnSurface = Color(0xFFF6F6F9),
        )
        val term = TerminalTheme(
            name = "White Light",
            background = Color(0xD8FFFFFF),
            foreground = Color(0xFF1F1F1F),
            cursor = Color(0xFF1A1A1A),
            selectionBackground = Color(0x440061A4),
            tabBarBackground = Color(0xFFF5F5F8),
            activeTabBackground = Color(0xFFFFFFFF),
            searchMatchBackground = Color(0x55E5C07B),
            searchCurrentBackground = Color(0xBBE5C07B),
            ansi16 = LIGHT_ANSI_16,
        )
        return AppThemeBundle(
            mode = ThemeMode.LIGHT,
            colorScheme = scheme,
            terminalTheme = term,
            windowCanvasBackground = Color(0xFFF2F5FC),
            ambientGlowPrimary = Color(0x483B82F6),
            ambientGlowSecondary = Color(0x3CA855F7),
            auroraColor1 = Color(0xFF7CB8FF),
            auroraColor2 = Color(0xFFC59BFF),
            auroraColor3 = Color(0xFF7BE8E0),
            auroraIntensity = 0.55f,
            glassSidebar = Color(0x94FFFFFF),
            glassTopBar = Color(0x8CFFFFFF),
            glassCard = Color(0x9EFFFFFF),
            glassOverlay = Color(0xDCFFFFFF),
            specularTopBorder = Color(0xFFFFFFFF),
            specularBottomBorder = Color(0x1F000000),
            subtleBorder = Color(0x1E000000),
            dwmBorderRgb = 0xD4D4DC,
        )
    }

    private fun createPureBlackTheme(): AppThemeBundle {
        val scheme = darkColorScheme(
            primary = Color(0xFFFFFFFF),
            onPrimary = Color(0xFF0A0A0C),
            primaryContainer = Color(0xFF2A2A30),
            onPrimaryContainer = Color(0xFFFFFFFF),
            secondary = Color(0xFFC4C4CC),
            onSecondary = Color(0xFF0A0A0C),
            secondaryContainer = Color(0xFF1E1E24),
            onSecondaryContainer = Color(0xFFF0F0F5),
            tertiary = Color(0xFF8CD98A),
            onTertiary = Color(0xFF08200A),
            background = Color(0xFF000000),
            onBackground = Color(0xFFF0F0F4),
            surface = Color(0xFF070709),
            onSurface = Color(0xFFF0F0F4),
            surfaceVariant = Color(0xFF16161B),
            onSurfaceVariant = Color(0xFFA0A0AA),
            outline = Color(0xFF3A3A44),
            outlineVariant = Color(0xFF24242C),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            inverseSurface = Color(0xFFF2F2F7),
            inverseOnSurface = Color(0xFF121216),
        )
        val term = TerminalTheme(
            name = "Pure Black",
            background = Color(0xCC040508),
            foreground = Color(0xFFECECF0),
            cursor = Color(0xFFFFFFFF),
            selectionBackground = Color(0x66555566),
            tabBarBackground = Color(0xFF000000),
            activeTabBackground = Color(0xFF16161B),
            searchMatchBackground = Color(0x55E5C07B),
            searchCurrentBackground = Color(0xBBE5C07B),
            ansi16 = DARK_ANSI_16,
        )
        return AppThemeBundle(
            mode = ThemeMode.BLACK,
            colorScheme = scheme,
            terminalTheme = term,
            windowCanvasBackground = Color(0xFF000000),
            ambientGlowPrimary = Color(0x525B6CFF),
            ambientGlowSecondary = Color(0x40A855F7),
            auroraColor1 = Color(0xFF2E6BFF), // Gemini Electric Sapphire
            auroraColor2 = Color(0xFF9B51FF), // Gemini Luminous Violet
            auroraColor3 = Color(0xFF1BD8E8), // Gemini Iridescent Cyan
            auroraIntensity = 0.72f,
            glassSidebar = Color(0xBA06070B),
            glassTopBar = Color(0x6606070B),
            glassCard = Color(0x52000000),
            glassOverlay = Color(0xDC0E0F15),
            specularTopBorder = Color(0x38FFFFFF),
            specularBottomBorder = Color(0x10FFFFFF),
            subtleBorder = Color(0x26FFFFFF),
            dwmBorderRgb = 0x2A2A36,
        )
    }

    private fun createDynamicDarkTheme(seedHex: String): AppThemeBundle {
        val seedColor = parseHexColor(seedHex)
        val hsb = FloatArray(3)
        AwtColor.RGBtoHSB(
            (seedColor.red * 255).toInt(),
            (seedColor.green * 255).toInt(),
            (seedColor.blue * 255).toInt(),
            hsb,
        )
        val hue = hsb[0]
        val sat = hsb[1].coerceAtLeast(0.28f)
        val tertiaryHue = (hue + 0.16f) % 1f

        val primary = hsbColor(hue, (sat * 0.62f).coerceIn(0.32f, 0.72f), 0.94f)
        val onPrimary = hsbColor(hue, (sat * 0.78f).coerceIn(0.32f, 0.84f), 0.18f)
        val primaryContainer = hsbColor(hue, (sat * 0.56f).coerceIn(0.26f, 0.64f), 0.34f)
        val onPrimaryContainer = hsbColor(hue, (sat * 0.25f).coerceIn(0.12f, 0.36f), 0.97f)
        val secondaryContainer = hsbColor(hue, (sat * 0.28f).coerceIn(0.12f, 0.34f), 0.26f)
        val onSecondaryContainer = hsbColor(hue, (sat * 0.18f).coerceIn(0.08f, 0.24f), 0.94f)

        val surfaceBase = hsbColor(hue, (sat * 0.16f).coerceIn(0.05f, 0.14f), 0.085f)
        val surfaceLow = hsbColor(hue, (sat * 0.17f).coerceIn(0.06f, 0.15f), 0.115f)
        val surfaceHigh = hsbColor(hue, (sat * 0.18f).coerceIn(0.07f, 0.17f), 0.165f)
        val outline = hsbColor(hue, (sat * 0.16f).coerceIn(0.06f, 0.16f), 0.34f)
        val outlineVariant = hsbColor(hue, (sat * 0.16f).coerceIn(0.06f, 0.16f), 0.23f)

        val scheme = darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = hsbColor(hue, (sat * 0.34f).coerceIn(0.16f, 0.42f), 0.84f),
            onSecondary = onPrimary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = Color(0xFF98D487),
            onTertiary = Color(0xFF10280E),
            background = surfaceBase,
            onBackground = Color(0xFFF2ECE8),
            surface = surfaceLow,
            onSurface = Color(0xFFF2ECE8),
            surfaceVariant = surfaceHigh,
            onSurfaceVariant = Color(0xFFC2B9B2),
            outline = outline,
            outlineVariant = outlineVariant,
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            inverseSurface = Color(0xFFF2ECE8),
            inverseOnSurface = Color(0xFF1C1917),
        )

        val termBg = hsbColor(hue, (sat * 0.13f).coerceIn(0.04f, 0.11f), 0.085f)
        val term = TerminalTheme(
            name = "Dynamic Dark",
            background = termBg.copy(alpha = 0.80f),
            foreground = Color(0xFFEBE5E0),
            cursor = primary,
            selectionBackground = Color((0x55 shl 24) or (primary.toArgb() and 0x00FFFFFF)),
            tabBarBackground = surfaceBase,
            activeTabBackground = surfaceHigh,
            searchMatchBackground = Color(0x55E5C07B),
            searchCurrentBackground = Color(0xBBE5C07B),
            ansi16 = DARK_ANSI_16,
        )

        val glowPrimary = hsbColor(hue, (sat * 0.85f).coerceIn(0.45f, 0.92f), 0.92f).copy(alpha = 0.44f)
        val glowSecondary = hsbColor(tertiaryHue, (sat * 0.72f).coerceIn(0.38f, 0.82f), 0.85f).copy(alpha = 0.34f)
        val aurora1 = hsbColor(hue, (sat * 0.90f).coerceIn(0.55f, 0.95f), 0.96f)
        val aurora2 = hsbColor((hue + 0.14f) % 1f, (sat * 0.82f).coerceIn(0.48f, 0.90f), 0.92f)
        val aurora3 = hsbColor((hue + 0.84f) % 1f, (sat * 0.78f).coerceIn(0.45f, 0.88f), 0.88f)

        return AppThemeBundle(
            mode = ThemeMode.DARK,
            colorScheme = scheme,
            terminalTheme = term,
            windowCanvasBackground = surfaceBase,
            ambientGlowPrimary = glowPrimary,
            ambientGlowSecondary = glowSecondary,
            auroraColor1 = aurora1,
            auroraColor2 = aurora2,
            auroraColor3 = aurora3,
            auroraIntensity = 0.68f,
            glassSidebar = surfaceLow.copy(alpha = 0.74f),
            glassTopBar = surfaceLow.copy(alpha = 0.44f),
            glassCard = termBg.copy(alpha = 0.42f),
            glassOverlay = surfaceHigh.copy(alpha = 0.86f),
            specularTopBorder = Color.White.copy(alpha = 0.24f),
            specularBottomBorder = Color.White.copy(alpha = 0.06f),
            subtleBorder = outlineVariant.copy(alpha = 0.75f),
            dwmBorderRgb = outlineVariant.toArgb() and 0xFFFFFF,
        )
    }

    fun parseHexColor(hex: String): Color {
        val clean = hex.trim().removePrefix("#")
        val rgb = clean.toLongOrNull(16) ?: 0xD97757L
        return Color(0xFF000000L or (rgb and 0xFFFFFFL))
    }

    private fun hsbColor(h: Float, s: Float, b: Float): Color {
        val awt = AwtColor.getHSBColor(h, s.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
        return Color(awt.red, awt.green, awt.blue)
    }
}

@Composable
fun AgentManagerTheme(
    bundle: AppThemeBundle,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = bundle.colorScheme,
        content = content,
    )
}
