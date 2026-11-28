package com.agentmanager.ui.theme

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Surface
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class GeminiAuroraShaderTest {
    @Test
    fun `SkSL Gemini aurora fragment shader compiles cleanly in Skia`() {
        val effect = RuntimeEffect.makeForShader(GEMINI_AURORA_SKSL)
        assertNotNull(effect)
        val w = 640
        val h = 360
        val surface = Surface.makeRasterN32Premul(w, h)
        val builder = RuntimeShaderBuilder(effect).apply {
            uniform("iResolution", w.toFloat(), h.toFloat())
            uniform("iTime", 10.5f)
            uniform("uBaseColor", 0f, 0f, 0f)
            uniform("uLightMode", 0f)
            uniform("uUndulate", 1.0f)
            uniform("uCurtain", 0.85f)
            uniform("uDepth", 0.58f)
            uniform("uIntensity", 0.78f)
            uniform("uSpeed", 1.0f)
        }
        val shader = builder.makeShader()
        val paint = Paint().apply { this.shader = shader }
        surface.canvas.drawRect(Rect.makeWH(w.toFloat(), h.toFloat()), paint)
        val bmp = Bitmap()
        bmp.allocN32Pixels(w, h)
        surface.readPixels(bmp, 0, 0)

        var maxDelta = 0
        var maxX = 0
        var maxY = 0
        for (y in 2 until h - 2) {
            for (x in 2 until w - 2) {
                val c1 = bmp.getColor(x, y)
                val c2 = bmp.getColor(x + 1, y)
                val dr = abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
                val dg = abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
                val db = abs((c1 and 0xFF) - (c2 and 0xFF))
                val d = maxOf(dr, dg, db)
                if (d > maxDelta) {
                    maxDelta = d
                    maxX = x
                    maxY = y
                }
            }
        }
        println("AURORA_MAX_DELTA=$maxDelta at ($maxX, $maxY)")
        bmp.close()
        paint.close()
        shader.close()
        surface.close()
        effect.close()
        assertTrue(maxDelta <= 6, "Unexpected sharp seam in aurora shader: maxDelta=$maxDelta at ($maxX,$maxY)")
    }
}
