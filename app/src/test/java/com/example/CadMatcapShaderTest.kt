package com.example

import androidx.compose.ui.graphics.Color
import com.example.cad.CadMatcapShader
import com.example.data.MatcapCategory
import com.example.data.MatcapPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CadMatcapShaderTest {

    @Test
    fun matcapCatalog_coversAllCategoriesAndPreservesLegacyIds() {
        val categoriesPresent = MatcapPreset.entries.map { it.category }.toSet()
        assertEquals(MatcapCategory.entries.toSet(), categoriesPresent)

        val uniqueIds = MatcapPreset.entries.map { it.id }.toSet()
        assertEquals(MatcapPreset.entries.size, uniqueIds.size)

        // Legacy saved Firestore project IDs
        assertEquals(MatcapPreset.TITANIUM, MatcapPreset.fromId("titanium"))
        assertEquals(MatcapPreset.CLAY, MatcapPreset.fromId("clay"))
        assertEquals(MatcapPreset.OBSIDIAN, MatcapPreset.fromId("obsidian"))
        assertEquals(MatcapPreset.EMERALD, MatcapPreset.fromId("emerald"))

        // New gallery IDs + unknown fallback
        assertEquals(MatcapPreset.CHROME, MatcapPreset.fromId("chrome"))
        assertEquals(MatcapPreset.SILICONE, MatcapPreset.fromId("silicone"))
        assertEquals(MatcapPreset.PORCELAIN, MatcapPreset.fromId("porcelain"))
        assertEquals(MatcapPreset.TITANIUM, MatcapPreset.fromId("unknown_material"))
    }

    @Test
    fun matcapShader_producesValidColorsForEveryPresetAndNormal() {
        val sampleNormals = listOf(
            Triple(0f, 0f, 1f),
            Triple(-0.44f, 0.66f, 0.61f),
            Triple(0.95f, 0f, 0.31f),
            Triple(0f, -0.92f, 0.39f),
        )
        val base = Color(0xFF4A90E2)

        for (preset in MatcapPreset.entries) {
            for ((nx, ny, nz) in sampleNormals) {
                val c = CadMatcapShader.evaluate(nx, ny, nz, base, preset, blendBaseColor = true)
                assertTrue("${preset.id} red out of range", c.red in 0f..1f && !c.red.isNaN())
                assertTrue("${preset.id} green out of range", c.green in 0f..1f && !c.green.isNaN())
                assertTrue("${preset.id} blue out of range", c.blue in 0f..1f && !c.blue.isNaN())
                assertEquals(1f, c.alpha, 1e-4f)
            }
        }
    }

    @Test
    fun matcapCategories_exhibitDistinctOpticalSignatures() {
        val keyNormal = Triple(-0.44f, 0.66f, 0.61f)
        val grazingNormal = Triple(0.996f, 0f, 0.08f)
        val shadowNormal = Triple(0.55f, -0.75f, 0.36f)

        val chromePeak = CadMatcapShader.evaluate(
            keyNormal.first,
            keyNormal.second,
            keyNormal.third,
            Color.White,
            MatcapPreset.CHROME,
            blendBaseColor = false,
        )
        val clayPeak = CadMatcapShader.evaluate(
            keyNormal.first,
            keyNormal.second,
            keyNormal.third,
            Color.White,
            MatcapPreset.CLAY,
            blendBaseColor = false,
        )
        assertTrue(
            "Chrome specular peak should be significantly brighter than matte clay",
            luminance(chromePeak) > luminance(clayPeak) + 0.15f,
        )

        val porcelainFront = CadMatcapShader.evaluate(0f, 0f, 1f, Color.White, MatcapPreset.PORCELAIN, false)
        val obsidianCore = CadMatcapShader.evaluate(
            shadowNormal.first,
            shadowNormal.second,
            shadowNormal.third,
            Color.White,
            MatcapPreset.OBSIDIAN,
            false,
        )
        val obsidianRim = CadMatcapShader.evaluate(
            grazingNormal.first,
            grazingNormal.second,
            grazingNormal.third,
            Color.White,
            MatcapPreset.OBSIDIAN,
            false,
        )
        assertTrue(luminance(porcelainFront) > luminance(obsidianCore) + 0.4f)
        assertTrue(
            "Rubber grazing Fresnel rim should brighten edges over shadowed core",
            luminance(obsidianRim) > luminance(obsidianCore) + 0.08f,
        )

        val brassCenter = CadMatcapShader.evaluate(0f, 0.15f, 0.98f, Color.White, MatcapPreset.BRASS, false)
        val cobaltCenter = CadMatcapShader.evaluate(0f, 0.15f, 0.98f, Color.White, MatcapPreset.COBALT, false)
        assertTrue(brassCenter.red > brassCenter.blue + 0.2f)
        assertTrue(cobaltCenter.blue > cobaltCenter.red + 0.25f)
    }

    private fun luminance(c: Color): Float = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
}
