package com.example.cad

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.NurbsInspectorPanel
import com.example.ui.theme.FormiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.roundToLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NurbsEngineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun basisFunctions_satisfyPartitionOfUnity() {
        val knots = NurbsEngine.clampedUniformKnots(controlCount = 5, degree = 3)
        for (i in 0..20) {
            val u = i / 20f
            val span = NurbsEngine.findSpan(n = 4, degree = 3, uRaw = u, knots = knots)
            val basis = NurbsEngine.basisFunctions(span, u, degree = 3, knots = knots)
            val sum = basis.sum()
            assertTrue("Basis sum at u=$u was $sum", abs(sum - 1f) < 1e-4f)
            assertTrue("All basis values must be non-negative", basis.all { it >= -1e-6f })
        }
    }

    @Test
    fun exactQuarterCircleArc_preservesExactRadiusAcrossParameterRange() {
        val r = 2.5f
        val arc = NurbsEngine.exactQuarterCircleArc(r)
        val samples = NurbsEngine.tessellateCurve(arc, segments = 40)
        for (pt in samples) {
            val dist = pt.length()
            assertTrue("Exact rational NURBS arc radius expected $r but got $dist at $pt", abs(dist - r) < 1e-3f)
        }
        assertTrue(abs(samples.first().x - r) < 1e-3f && abs(samples.first().z) < 1e-3f)
        assertTrue(abs(samples.last().x) < 1e-3f && abs(samples.last().z - r) < 1e-3f)
    }

    @Test
    fun rationalCenterWeight_pullsDomeCrownHigherTowardControlPoints() {
        val lowWeight = NurbsEngine.buildSurfaceFromSpec(
            NurbsSurfaceSpec(preset = NurbsPreset.DOME, crownLiftMm = 15f, centerWeight = 0.5f),
        )
        val highWeight = NurbsEngine.buildSurfaceFromSpec(
            NurbsSurfaceSpec(preset = NurbsPreset.DOME, crownLiftMm = 15f, centerWeight = 5.0f),
        )
        val yLow = NurbsEngine.evalSurface(lowWeight, 0.5f, 0.5f).y
        val yHigh = NurbsEngine.evalSurface(highWeight, 0.5f, 0.5f).y
        assertTrue("Higher rational weight ($yHigh) must pull dome center above low weight ($yLow)", yHigh > yLow + 0.05f)
    }

    @Test
    fun solidifiedNurbsSurface_isWatertightClosedShellWithValidNormals() {
        val spec = NurbsSurfaceSpec(
            preset = NurbsPreset.WAVE,
            thicknessMm = 2.5f,
            resolution = 12,
            showControlNet = true,
        )
        val obj = CadObjectDescriptor(
            objId = "nurbs_test",
            name = "Wave Shell",
            kind = CadKind.NURBS_SURFACE,
            surfacingData = NurbsEngine.packSpec(spec),
        )
        val mesh = MeshBuilder.buildMesh(obj)
        assertTrue(mesh.triangles.size > 500)
        assertTrue("Control net loops should be generated", mesh.sketchLoops.size == spec.rows + spec.cols)
        assertTrue("All triangle normals must be unit-length", mesh.triangles.all { abs(it.normal.length() - 1f) < 1e-3f })

        // Verify zero unmatched directed edges (watertight 2-manifold orientation check)
        fun key(v: Vec3): Triple<Long, Long, Long> = Triple(
            (v.x * 1000f).roundToLong(),
            (v.y * 1000f).roundToLong(),
            (v.z * 1000f).roundToLong(),
        )
        val directedCounts = HashMap<Pair<Triple<Long, Long, Long>, Triple<Long, Long, Long>>, Int>()
        for (tri in mesh.triangles) {
            val a = key(tri.v0)
            val b = key(tri.v1)
            val c = key(tri.v2)
            for (edge in listOf(a to b, b to c, c to a)) {
                directedCounts[edge] = (directedCounts[edge] ?: 0) + 1
            }
        }
        val unmatched = directedCounts.entries.count { (edge, count) ->
            directedCounts[edge.second to edge.first] != count
        }
        assertEquals("Solidified NURBS shell should have zero open/flipped edges", 0, unmatched)

        val thinObj = obj.copy(surfacingData = NurbsEngine.packSpec(spec.copy(thicknessMm = 0f)))
        val thinMesh = MeshBuilder.buildMesh(thinObj)
        assertTrue(thinMesh.triangles.size < mesh.triangles.size / 2)
    }

    @Test
    fun nurbsSpecCodec_roundTripsPresetDegreeWeightAndCustomNet() {
        val customNet = NurbsEngine.generatePresetControlNet(NurbsPreset.SADDLE, rows = 4, cols = 4, centerWeight = 2.75f)
        val spec = NurbsSurfaceSpec(
            preset = NurbsPreset.SADDLE,
            degreeU = 2,
            degreeV = 3,
            rows = 4,
            cols = 4,
            thicknessMm = 3.5f,
            resolution = 24,
            showControlNet = false,
            crownLiftMm = 18f,
            centerWeight = 2.75f,
            widthUnits = 4.2f,
            controlNet = customNet,
        )
        val packed = NurbsEngine.packSpec(spec)
        val unpacked = NurbsEngine.unpackSpec(packed)
        assertNotNull(unpacked)
        val res = unpacked ?: error("Expected unpacked NURBS spec")
        assertEquals(NurbsPreset.SADDLE, res.preset)
        assertEquals(2, res.degreeU)
        assertEquals(3, res.degreeV)
        assertEquals(3.5f, res.thicknessMm, 1e-3f)
        assertEquals(24, res.resolution)
        assertEquals(false, res.showControlNet)
        assertEquals(18f, res.crownLiftMm, 1e-3f)
        assertEquals(2.75f, res.centerWeight, 1e-3f)
        assertEquals(16, res.controlNet.size)
        assertEquals(customNet[5].weight, res.controlNet[5].weight, 1e-3f)
    }

    @Test
    fun nurbsInspectorPanel_spawnsPresetAndUpdatesSelectedSurface() {
        var spawnedPreset: NurbsPreset? = null
        var selectedObj by mutableStateOf<CadObjectDescriptor?>(null)

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(180.dp)) {
                    NurbsInspectorPanel(
                        selected = selectedObj,
                        onSpawnPreset = { preset ->
                            spawnedPreset = preset
                            val spec = NurbsSurfaceSpec(preset = preset)
                            selectedObj = CadObjectDescriptor(
                                objId = "n1",
                                name = "NURBS ${preset.label}",
                                kind = CadKind.NURBS_SURFACE,
                                surfacingData = NurbsEngine.packSpec(spec),
                            )
                        },
                        onConvertSketchToNurbs = {},
                        onUpdateNurbs = { _, transform ->
                            val cur = selectedObj ?: return@NurbsInspectorPanel
                            val spec = NurbsEngine.unpackSpec(cur.surfacingData) ?: NurbsSurfaceSpec()
                            selectedObj = cur.copy(surfacingData = NurbsEngine.packSpec(transform(spec)))
                        },
                        onBeginSliderEdit = {},
                        onCommitSliderEdit = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("nurbs_spawn_dome").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(NurbsPreset.DOME, spawnedPreset)

        composeTestRule.onNodeWithTag("nurbs_preset_saddle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("nurbs_degree_cycle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("nurbs_cage_toggle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("nurbs_thick_4mm").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("nurbs_res_hi").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        val finalSpec = NurbsEngine.unpackSpec(selectedObj?.surfacingData.orEmpty())
        assertNotNull(finalSpec)
        assertEquals(NurbsPreset.SADDLE, finalSpec?.preset)
        assertEquals(1, finalSpec?.degreeU)
        assertEquals(false, finalSpec?.showControlNet)
        assertEquals(4f, finalSpec?.thicknessMm ?: 0f, 1e-3f)
        assertEquals(30, finalSpec?.resolution)
    }
}
