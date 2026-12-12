package com.example.cad

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.example.data.MatcapCategory
import com.example.data.MatcapPreset
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Procedural Matcap (Material Capture) shader engine shared 1:1 between:
 * 1) Real-time 3D CAD mesh triangle shading in [CadViewportRenderer], and
 * 2) Pre-rendered 3D sphere swatch previews inside the Matcap Shader Gallery.
 */
object CadMatcapShader {

    data class MatcapProfile(
        val shadowColor: Color,
        val midColor: Color,
        val highlightColor: Color,
        val rimColor: Color,
        val specularColor: Color,
        val specPower: Float,
        val specIntensity: Float,
        val rimPower: Float,
        val rimIntensity: Float,
        val horizonBandStrength: Float,
        val baseColorTintWeight: Float,
        val wrapDiffuse: Float,
    )

    private val sphereCache = ConcurrentHashMap<MatcapPreset, ImageBitmap>()

    fun profileFor(preset: MatcapPreset): MatcapProfile = when (preset) {
        // --- METALLIC ---
        MatcapPreset.TITANIUM -> MatcapProfile(
            shadowColor = Color(0xFF1A2230),
            midColor = Color(0xFF6B7F99),
            highlightColor = Color(0xFFE6F0FA),
            rimColor = Color(0xFFB5D2EE),
            specularColor = Color(0xFFF6FAFF),
            specPower = 26f,
            specIntensity = 0.78f,
            rimPower = 2.4f,
            rimIntensity = 0.34f,
            horizonBandStrength = 0.55f,
            baseColorTintWeight = 0.24f,
            wrapDiffuse = 0.10f,
        )
        MatcapPreset.CHROME -> MatcapProfile(
            shadowColor = Color(0xFF0E131D),
            midColor = Color(0xFF8394AA),
            highlightColor = Color(0xFFFFFFFF),
            rimColor = Color(0xFFD9EBFF),
            specularColor = Color(0xFFFFFFFF),
            specPower = 44f,
            specIntensity = 0.96f,
            rimPower = 2.8f,
            rimIntensity = 0.48f,
            horizonBandStrength = 0.92f,
            baseColorTintWeight = 0.12f,
            wrapDiffuse = 0.04f,
        )
        MatcapPreset.BRASS -> MatcapProfile(
            shadowColor = Color(0xFF2B1E0B),
            midColor = Color(0xFFB88A3B),
            highlightColor = Color(0xFFFFF0B8),
            rimColor = Color(0xFFFFD878),
            specularColor = Color(0xFFFFF8DC),
            specPower = 28f,
            specIntensity = 0.82f,
            rimPower = 2.3f,
            rimIntensity = 0.38f,
            horizonBandStrength = 0.62f,
            baseColorTintWeight = 0.18f,
            wrapDiffuse = 0.08f,
        )
        MatcapPreset.COPPER -> MatcapProfile(
            shadowColor = Color(0xFF2B130E),
            midColor = Color(0xFFC16448),
            highlightColor = Color(0xFFFFDFCC),
            rimColor = Color(0xFFFFA585),
            specularColor = Color(0xFFFFEFE6),
            specPower = 24f,
            specIntensity = 0.78f,
            rimPower = 2.2f,
            rimIntensity = 0.38f,
            horizonBandStrength = 0.58f,
            baseColorTintWeight = 0.18f,
            wrapDiffuse = 0.10f,
        )

        // --- CLAY ---
        MatcapPreset.CLAY -> MatcapProfile(
            shadowColor = Color(0xFF3E231C),
            midColor = Color(0xFFBA6D57),
            highlightColor = Color(0xFFFFD6C7),
            rimColor = Color(0xFFE59D88),
            specularColor = Color(0xFFFFEAE2),
            specPower = 5f,
            specIntensity = 0.08f,
            rimPower = 2.2f,
            rimIntensity = 0.14f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.16f,
            wrapDiffuse = 0.38f,
        )
        MatcapPreset.STUDIO_CLAY -> MatcapProfile(
            shadowColor = Color(0xFF2E323A),
            midColor = Color(0xFF8C929C),
            highlightColor = Color(0xFFE7ECF2),
            rimColor = Color(0xFFBCC4CF),
            specularColor = Color(0xFFF3F6FA),
            specPower = 6f,
            specIntensity = 0.09f,
            rimPower = 2.1f,
            rimIntensity = 0.15f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.20f,
            wrapDiffuse = 0.40f,
        )
        MatcapPreset.PUTTY -> MatcapProfile(
            shadowColor = Color(0xFF3B352A),
            midColor = Color(0xFFAC9E84),
            highlightColor = Color(0xFFF6EBD4),
            rimColor = Color(0xFFD6C7AA),
            specularColor = Color(0xFFFFF7E8),
            specPower = 5.5f,
            specIntensity = 0.07f,
            rimPower = 2.1f,
            rimIntensity = 0.13f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.16f,
            wrapDiffuse = 0.42f,
        )

        // --- RUBBER ---
        MatcapPreset.OBSIDIAN -> MatcapProfile(
            shadowColor = Color(0xFF090C12),
            midColor = Color(0xFF1F2633),
            highlightColor = Color(0xFF47556B),
            rimColor = Color(0xFF8FB8DA),
            specularColor = Color(0xFF9AC5E8),
            specPower = 7f,
            specIntensity = 0.24f,
            rimPower = 1.55f,
            rimIntensity = 0.56f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.14f,
            wrapDiffuse = 0.18f,
        )
        MatcapPreset.SILICONE -> MatcapProfile(
            shadowColor = Color(0xFF181C24),
            midColor = Color(0xFF3A4352),
            highlightColor = Color(0xFF7B8BA3),
            rimColor = Color(0xFFC2D4EA),
            specularColor = Color(0xFFDDE8F5),
            specPower = 6.5f,
            specIntensity = 0.22f,
            rimPower = 1.50f,
            rimIntensity = 0.60f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.28f,
            wrapDiffuse = 0.26f,
        )
        MatcapPreset.NEOPRENE -> MatcapProfile(
            shadowColor = Color(0xFF0A1D21),
            midColor = Color(0xFF194B54),
            highlightColor = Color(0xFF3E8C98),
            rimColor = Color(0xFF8FEAEF),
            specularColor = Color(0xFFB5F2F5),
            specPower = 6.5f,
            specIntensity = 0.22f,
            rimPower = 1.55f,
            rimIntensity = 0.58f,
            horizonBandStrength = 0.0f,
            baseColorTintWeight = 0.18f,
            wrapDiffuse = 0.22f,
        )

        // --- CERAMIC ---
        MatcapPreset.PORCELAIN -> MatcapProfile(
            shadowColor = Color(0xFF6F7A8C),
            midColor = Color(0xFFDCE3ED),
            highlightColor = Color(0xFFFFFFFF),
            rimColor = Color(0xFFFFFFFF),
            specularColor = Color(0xFFFFFFFF),
            specPower = 54f,
            specIntensity = 0.92f,
            rimPower = 2.6f,
            rimIntensity = 0.42f,
            horizonBandStrength = 0.16f,
            baseColorTintWeight = 0.14f,
            wrapDiffuse = 0.30f,
        )
        MatcapPreset.COBALT -> MatcapProfile(
            shadowColor = Color(0xFF0B1C42),
            midColor = Color(0xFF1E56B5),
            highlightColor = Color(0xFF8CC2FF),
            rimColor = Color(0xFFE3F2FF),
            specularColor = Color(0xFFFFFFFF),
            specPower = 50f,
            specIntensity = 0.94f,
            rimPower = 2.5f,
            rimIntensity = 0.46f,
            horizonBandStrength = 0.18f,
            baseColorTintWeight = 0.14f,
            wrapDiffuse = 0.24f,
        )
        MatcapPreset.EMERALD -> MatcapProfile(
            shadowColor = Color(0xFF082722),
            midColor = Color(0xFF178971),
            highlightColor = Color(0xFF9DF5DE),
            rimColor = Color(0xFFE4FFF7),
            specularColor = Color(0xFFFFFFFF),
            specPower = 48f,
            specIntensity = 0.92f,
            rimPower = 2.5f,
            rimIntensity = 0.44f,
            horizonBandStrength = 0.18f,
            baseColorTintWeight = 0.14f,
            wrapDiffuse = 0.26f,
        )
    }

    /**
     * Evaluates the view-space normal (nx, ny, nz) against the selected [MatcapPreset].
     * View space convention: +nx is right, +ny is up, +nz points toward the camera.
     */
    fun evaluate(
        nx: Float,
        ny: Float,
        nz: Float,
        baseColor: Color,
        preset: MatcapPreset,
        blendBaseColor: Boolean = true,
    ): Color {
        val cnx = nx.coerceIn(-1f, 1f)
        val cny = ny.coerceIn(-1f, 1f)
        val cnz = nz.coerceIn(0f, 1f)

        val profile = profileFor(preset)
        val tintedMid = if (blendBaseColor) {
            lerp(profile.midColor, baseColor, profile.baseColorTintWeight)
        } else {
            profile.midColor
        }

        // Key-lit directional lobe (upper-left studio softbox)
        val keyDot = (cnx * -0.44f + cny * 0.66f + cnz * 0.61f).coerceIn(-1f, 1f)
        val fillDot = (cnx * 0.62f + cny * 0.24f + cnz * 0.45f).coerceIn(-1f, 1f)

        val diffuseFactor = when (preset.category) {
            MatcapCategory.METALLIC -> {
                // Studio horizon sweep + metallic reflection bounce
                val verticalBand = ((cny + 1f) * 0.5f).coerceIn(0f, 1f)
                val horizonGlint = (1f - (abs(cny - 0.14f) * 3.8f)).coerceIn(0f, 1f).pow(2.1f) *
                    profile.horizonBandStrength
                val studioKey = ((keyDot + profile.wrapDiffuse) / (1f + profile.wrapDiffuse)).coerceIn(0f, 1f)
                (verticalBand * 0.42f + studioKey * 0.44f + horizonGlint * 0.55f).coerceIn(0f, 1f)
            }
            MatcapCategory.CLAY -> {
                // Broad wrapped Lambert lighting with soft fill for sculpt readability
                val keyWrap = ((keyDot + profile.wrapDiffuse) / (1f + profile.wrapDiffuse)).coerceIn(0f, 1f)
                val fillWrap = ((fillDot + 0.5f) / 1.5f).coerceIn(0f, 1f)
                (keyWrap * 0.78f + fillWrap * 0.22f).coerceIn(0f, 1f)
            }
            MatcapCategory.RUBBER -> {
                // Deep core with subtle directional falloff; grazing rim does the heavy lifting
                val keyWrap = ((keyDot + profile.wrapDiffuse) / (1f + profile.wrapDiffuse)).coerceIn(0f, 1f)
                (keyWrap * 0.72f + cnz * 0.18f).coerceIn(0f, 1f)
            }
            MatcapCategory.CERAMIC -> {
                // Smooth glazed body illumination + subtle bottom bounce
                val keyWrap = ((keyDot + profile.wrapDiffuse) / (1f + profile.wrapDiffuse)).coerceIn(0f, 1f)
                val bounce = ((1f - abs(cny + 0.35f)) * 0.25f).coerceIn(0f, 0.25f)
                (keyWrap * 0.80f + bounce).coerceIn(0f, 1f)
            }
        }

        val bodyColor = if (diffuseFactor < 0.52f) {
            lerp(profile.shadowColor, tintedMid, diffuseFactor / 0.52f)
        } else {
            lerp(tintedMid, profile.highlightColor, (diffuseFactor - 0.52f) / 0.48f)
        }

        // Specular highlight (studio softbox + secondary fill catchlight)
        val primarySpec = max(0f, keyDot).pow(profile.specPower) * profile.specIntensity
        val secondaryCatch = if (preset.category == MatcapCategory.CERAMIC || preset.category == MatcapCategory.METALLIC) {
            max(0f, cnx * 0.52f + cny * -0.20f + cnz * 0.83f).pow(profile.specPower * 0.85f) * (profile.specIntensity * 0.32f)
        } else {
            0f
        }
        val specFactor = (primarySpec + secondaryCatch).coerceIn(0f, 0.95f)

        // Grazing Fresnel / velvety edge scatter
        val fresnel = (1f - cnz).pow(profile.rimPower) * profile.rimIntensity

        val withRim = lerp(bodyColor, profile.rimColor, fresnel.coerceIn(0f, 0.85f))
        return lerp(withRim, profile.specularColor, specFactor)
    }

    /**
     * Generates and caches an anti-aliased 3D sphere Matcap thumbnail for gallery and top-bar previews.
     */
    fun sphereBitmap(preset: MatcapPreset, sizePx: Int = 96): ImageBitmap {
        return sphereCache.getOrPut(preset) {
            val pixels = IntArray(sizePx * sizePx)
            val half = (sizePx - 1) * 0.5f
            val invR = 1f / (half - 1.5f).coerceAtLeast(1f)
            for (y in 0 until sizePx) {
                // Up is +ny in view space, while screen y increases downward
                val nyRaw = (half - y) * invR
                for (x in 0 until sizePx) {
                    val nxRaw = (x - half) * invR
                    val r2 = nxRaw * nxRaw + nyRaw * nyRaw
                    if (r2 >= 1f) {
                        pixels[y * sizePx + x] = 0x00000000
                    } else {
                        val r = sqrt(r2)
                        val nz = sqrt((1f - r2).coerceAtLeast(0f))
                        val alpha = ((1f - r) / 0.045f).coerceIn(0f, 1f)
                        val shaded = evaluate(
                            nx = nxRaw,
                            ny = nyRaw,
                            nz = nz,
                            baseColor = Color.White,
                            preset = preset,
                            blendBaseColor = false,
                        )
                        val finalColor = shaded.copy(alpha = alpha)
                        pixels[y * sizePx + x] = finalColor.toArgb()
                    }
                }
            }
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
}
