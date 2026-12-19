package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.BrepCurve
import com.example.cad.BrepKernel
import com.example.cad.ExportFormat
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.NurbsEngine
import com.example.cad.NurbsPreset
import com.example.cad.NurbsSurfaceSpec
import com.example.cad.StepExporter
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.ExportDeckSection
import com.example.ui.theme.FormiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrepKernelAndStepTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun box_cylinder_sphere_cone_torus_have_valid_manifold_topology_and_exact_volumes() {
        val pi = PI.toFloat()

        val box = BrepKernel.buildBox("TestBox", w = 2f, h = 3f, d = 4f)
        assertEquals(8, box.vertexCount)
        assertEquals(12, box.edgeCount)
        assertEquals(6, box.faceCount)
        assertEquals(2, box.eulerCharacteristic)
        assertEquals(box.expectedEuler, box.eulerCharacteristic)
        assertTrue("Box must be closed 2-manifold", box.isValidClosedManifold())
        assertEquals(24f, box.analyticVolumeUnits3, 1e-4f)

        val cyl = BrepKernel.buildCylinder("TestCyl", radius = 1.5f, height = 4f)
        assertEquals(4, cyl.vertexCount)
        assertEquals(6, cyl.edgeCount)
        assertEquals(4, cyl.faceCount)
        assertEquals(2, cyl.eulerCharacteristic)
        assertTrue("Cylinder must be closed 2-manifold", cyl.isValidClosedManifold())
        assertEquals(pi * 1.5f * 1.5f * 4f, cyl.analyticVolumeUnits3, 1e-3f)

        val sphere = BrepKernel.buildSphere("TestSphere", radius = 2f)
        assertEquals(2, sphere.vertexCount)
        assertEquals(2, sphere.edgeCount)
        assertEquals(2, sphere.faceCount)
        assertEquals(2, sphere.eulerCharacteristic)
        assertTrue("Sphere must be closed 2-manifold", sphere.isValidClosedManifold())
        assertEquals((4f / 3f) * pi * 8f, sphere.analyticVolumeUnits3, 1e-3f)

        val cone = BrepKernel.buildCone("TestCone", radius = 1.2f, height = 3f)
        assertEquals(3, cone.vertexCount)
        assertEquals(4, cone.edgeCount)
        assertEquals(3, cone.faceCount)
        assertEquals(2, cone.eulerCharacteristic)
        assertTrue("Cone must be closed 2-manifold", cone.isValidClosedManifold())
        assertEquals((1f / 3f) * pi * 1.44f * 3f, cone.analyticVolumeUnits3, 1e-3f)

        val torus = BrepKernel.buildTorus("TestTorus", majorRadius = 2.5f, minorRadius = 0.6f)
        assertEquals(1, torus.genus)
        assertEquals(0, torus.expectedEuler)
        assertEquals(4, torus.vertexCount)
        assertEquals(8, torus.edgeCount)
        assertEquals(4, torus.faceCount)
        assertEquals(0, torus.eulerCharacteristic)
        assertTrue("Genus-1 Torus must be closed 2-manifold", torus.isValidClosedManifold())
        assertEquals(2f * pi * pi * 2.5f * 0.36f, torus.analyticVolumeUnits3, 1e-2f)
    }

    @Test
    fun nurbs_shell_is_valid_manifold_and_edge_curves_match_endpoint_vertices() {
        val spec = NurbsSurfaceSpec(preset = NurbsPreset.DOME, widthUnits = 3f, depthUnits = 3f, thicknessMm = 4f)
        val solid = BrepKernel.buildNurbsShell("DomeShell", spec)
        assertEquals(8, solid.vertexCount)
        assertEquals(12, solid.edgeCount)
        assertEquals(6, solid.faceCount)
        assertEquals(2, solid.eulerCharacteristic)
        assertTrue("NURBS shell must be closed 2-manifold", solid.isValidClosedManifold())

        val vertMap = solid.vertices.associateBy { it.id }
        for (edge in solid.edges) {
            val vStart = vertMap.getValue(edge.startVertexId).point
            val vEnd = vertMap.getValue(edge.endVertexId).point
            when (val curve = edge.curve) {
                is BrepCurve.NurbsCurveGeom -> {
                    val p0 = NurbsEngine.evalCurve(curve.curve, 0f)
                    val p1 = NurbsEngine.evalCurve(curve.curve, 1f)
                    assertTrue(
                        "Edge ${edge.id} NURBS start mismatch: $p0 vs $vStart",
                        (p0 - vStart).length() < 1e-2f,
                    )
                    assertTrue(
                        "Edge ${edge.id} NURBS end mismatch: $p1 vs $vEnd",
                        (p1 - vEnd).length() < 1e-2f,
                    )
                }
                is BrepCurve.LineCurve -> {
                    assertTrue((curve.start - vStart).length() < 1e-3f)
                    assertTrue((curve.end - vEnd).length() < 1e-3f)
                }
                else -> Unit
            }
        }
    }

    @Test
    fun inspect_honestly_reports_csg_mesh_fallback() {
        val csgObj = CadObjectDescriptor(
            objId = "csg-1",
            name = "BooleanBody",
            kind = CadKind.CSG_RESULT,
        )
        val report = BrepKernel.inspect(csgObj)
        assertFalse("Baked CSG mesh must NOT claim exact B-Rep", report.isExactBrep)
        assertTrue(report.summary.contains("Mesh fallback"))

        val boxObj = CadObjectDescriptor(
            objId = "box-1",
            name = "Block",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
        )
        val boxReport = BrepKernel.inspect(boxObj)
        assertTrue(boxReport.isExactBrep)
        assertNotNull(boxReport.solid)
        assertTrue(boxReport.summary.contains("V8 E12 F6"))
        assertTrue(boxReport.summary.contains("χ=2"))
    }

    @Test
    fun step_compress_knots_produces_strictly_increasing_knots_and_multiplicities() {
        val (mults, unique) = StepExporter.compressKnots(listOf(0f, 0f, 0f, 0f, 0.5f, 1f, 1f, 1f, 1f))
        assertEquals(listOf(4, 1, 4), mults)
        assertEquals(3, unique.size)
        assertEquals(0f, unique[0], 1e-5f)
        assertEquals(0.5f, unique[1], 1e-5f)
        assertEquals(1f, unique[2], 1e-5f)
        for (i in 1 until unique.size) {
            assertTrue("Knots must be strictly increasing", unique[i] > unique[i - 1])
        }
    }

    @Test
    fun step_exporter_emits_iso_10303_21_ap214_entities_for_all_analytic_and_nurbs_solids() {
        val nurbsSpec = NurbsSurfaceSpec(preset = NurbsPreset.WAVE, widthUnits = 3f, depthUnits = 2f, thicknessMm = 3f)
        val objects = listOf(
            CadObjectDescriptor(objId = "b1", name = "Plate", kind = CadKind.BOX, width = 2f, height = 1f, depth = 3f),
            CadObjectDescriptor(objId = "c1", name = "Pin", kind = CadKind.CYLINDER, radius = 0.5f, height = 2f),
            CadObjectDescriptor(objId = "s1", name = "Ball", kind = CadKind.SPHERE, radius = 0.8f),
            CadObjectDescriptor(objId = "k1", name = "Tip", kind = CadKind.CONE, radius = 0.6f, height = 1.5f),
            CadObjectDescriptor(objId = "t1", name = "Ring", kind = CadKind.TORUS, radius = 1.5f, height = 0.35f),
            CadObjectDescriptor(
                objId = "n1",
                name = "Canopy",
                kind = CadKind.NURBS_SURFACE,
                surfacingData = NurbsEngine.packSpec(nurbsSpec),
            ),
        )

        val step = StepExporter.generateStep("FormiaAssembly", objects)
        assertTrue(step.startsWith("ISO-10303-21;"))
        assertTrue(step.trimEnd().endsWith("END-ISO-10303-21;"))
        assertTrue(step.contains("FILE_SCHEMA(('AUTOMOTIVE_DESIGN'));"))
        assertTrue(step.contains("MANIFOLD_SOLID_BREP"))
        assertTrue(step.contains("CLOSED_SHELL"))
        assertTrue(step.contains("ADVANCED_FACE"))
        assertTrue(step.contains("PLANE"))
        assertTrue(step.contains("CYLINDRICAL_SURFACE"))
        assertTrue(step.contains("SPHERICAL_SURFACE"))
        assertTrue(step.contains("CONICAL_SURFACE"))
        assertTrue(step.contains("TOROIDAL_SURFACE"))
        assertTrue(step.contains("B_SPLINE_SURFACE_WITH_KNOTS"))
        assertTrue(step.contains("B_SPLINE_CURVE_WITH_KNOTS"))

        // Verify clamped multiplicities are compressed instead of emitting flat (1,1,1,1,...)
        val splineLine = step.lineSequence().first { it.contains("B_SPLINE_SURFACE_WITH_KNOTS") }
        assertTrue("Expected compressed knot multiplicities (4,4) in: $splineLine", splineLine.contains("(4,4)"))
        assertTrue("Expected unique clamped knot values (0.00000,1.00000)", splineLine.contains("(0.00000,1.00000)"))
        assertTrue("ExportFormat.STEP extension must be stp", abs(ExportFormat.STEP.extension.length - 3) == 0 && ExportFormat.STEP.extension == "stp")
    }

    @Test
    fun export_deck_section_shows_step_chip_and_brep_status() {
        var savedFormat: ExportFormat? = null
        val diag = KernelMeshDiagnostics(
            triangleCount = 12,
            volumeMm3 = 8000f,
            surfaceAreaMm2 = 2400f,
            isWatertight = true,
            boundsMinMm = Vec3(-10f, 0f, -10f),
            boundsMaxMm = Vec3(10f, 20f, 10f),
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(230.dp)) {
                    ExportDeckSection(
                        projectName = "Bracket",
                        triangleCount = 12,
                        diagnostics = diag,
                        brepStatus = "B-Rep V8 E12 F6 · χ=2 · 6 Plane",
                        onSaveToDevice = { savedFormat = it },
                        onShareFile = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("export_brep_status").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_format_step")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("export_save_step")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(ExportFormat.STEP, savedFormat)
    }
}
