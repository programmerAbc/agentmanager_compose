package com.agentmanager.ui.theme

import org.jetbrains.skia.RuntimeEffect
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class GeminiAuroraShaderTest {
    @Test
    fun `SkSL Gemini aurora fragment shader compiles cleanly in Skia`() {
        val effect = RuntimeEffect.makeForShader(GEMINI_AURORA_SKSL)
        assertNotNull(effect)
        effect.close()
    }

    @Test
    fun `SkSL Liquid Glass optical refraction backdrop shader compiles cleanly in Skia`() {
        val effect = RuntimeEffect.makeForShader(LIQUID_GLASS_BACKDROP_SKSL)
        assertNotNull(effect)
        effect.close()
    }
}
