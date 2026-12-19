package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.CadMesh
import com.example.cad.CadTriangle
import com.example.cad.CadUnits
import com.example.cad.ManufacturabilityEngine
import com.example.cad.ManufacturabilitySeverity
import com.example.cad.MeshBuilder
import com.example.cad.ParametricSketchLinkEngine
import com.example.cad.SurfacingBuilders
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import com.example.ui.FrostContextStrip
import com.example.ui.ManufacturabilitySheetDialog
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParametricLinkAndMfgTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun revolve_link_auto_rebuilds_when_source_sketch_dimension_changes() {
        val sk = CadObjectDescriptor(
            objId = "sk_rev",
            name = "Profile",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(20f),
            depth = CadUnits.fromMm(10f),
        )
        val linkedRev = CadObjectDescriptor(
            objId = "rev_1",
            name = "Profile Revolve",
            kind = CadKind.REVOLVE,
            sketchPoints = ParametricSketchLinkEngine.extractRevolveProfile2D(sk),
            revolveAngleDeg = 270f,
            revolveAxis = "Y",
            parametricSpec = ParametricSketchLinkEngine.createRevolveLinkSpec(sk, 270f, "Y"),
        )
        assertTrue(ParametricSketchLinkEngine.isLinkedSolid(linkedRev))
        assertEquals(1, ParametricSketchLinkEngine.linkedSolidCountForSketch("sk_rev", listOf(sk, linkedRev)))

        val editedSk = sk.copy(width = CadUnits.fromMm(50f), depth = CadUnits.fromMm(30f))
        val res = ParametricSketchLinkEngine.propagateSketchLinks(
            prevObjects = listOf(sk, linkedRev),
            nextObjects = listOf(editedSk, linkedRev),
        )
        assertEquals(listOf("rev_1"), res.rebuiltSolidIds)
        val rebuilt = res.updatedObjects.first { it.objId == "rev_1" }
        assertNotEquals(linkedRev.sketchPoints, rebuilt.sketchPoints)
        assertEquals(270f, rebuilt.revolveAngleDeg, 0.01f)
        assertEquals("Y", rebuilt.revolveAxis)
    }

    @Test
    fun loft_link_auto_rebuilds_when_either_driving_sketch_updates() {
        val skBot = CadObjectDescriptor(
            objId = "sk_bot",
            name = "Base",
            kind = CadKind.SKETCH_CIRCLE,
            posY = 0f,
            radius = CadUnits.fromMm(10f),
        )
        val skTop = CadObjectDescriptor(
            objId = "sk_top",
            name = "Top",
            kind = CadKind.SKETCH_CIRCLE,
            posY = 2f,
            radius = CadUnits.fromMm(6f),
        )
        val loft = CadObjectDescriptor(
            objId = "loft_1",
            name = "Nozzle",
            kind = CadKind.LOFT,
            surfacingData = SurfacingBuilders.packLoftSections(
                listOf(
                    ParametricSketchLinkEngine.extractWorldLoop3D(skBot),
                    ParametricSketchLinkEngine.extractWorldLoop3D(skTop),
                ),
            ),
            parametricSpec = ParametricSketchLinkEngine.createLoftLinkSpec(listOf(skBot, skTop)),
        )

        val editedTop = skTop.copy(radius = CadUnits.fromMm(14f), posY = 3.5f)
        val res = ParametricSketchLinkEngine.propagateSketchLinks(
            prevObjects = listOf(skBot, skTop, loft),
            nextObjects = listOf(skBot, editedTop, loft),
        )
        assertEquals(listOf("loft_1"), res.rebuiltSolidIds)
        val rebuilt = res.updatedObjects.first { it.objId == "loft_1" }
        assertNotEquals(loft.surfacingData, rebuilt.surfacingData)

        // Unlinking detaches the solid cleanly
        val unlinked = ParametricSketchLinkEngine.unlinkSolid(rebuilt)
        assertFalse(ParametricSketchLinkEngine.isLinkedSolid(unlinked))
        assertEquals(0, ParametricSketchLinkEngine.linkedSolidCountForSketch("sk_top", listOf(skBot, editedTop, unlinked)))
    }

    @Test
    fun sweep_link_auto_rebuilds_when_cross_section_changes() {
        val sec = CadObjectDescriptor(
            objId = "sk_sec",
            name = "Tube Section",
            kind = CadKind.SKETCH_CIRCLE,
            radius = CadUnits.fromMm(3f),
        )
        val sweep = CadObjectDescriptor(
            objId = "sw_1",
            name = "Handle",
            kind = CadKind.SWEEP,
            sketchPoints = ParametricSketchLinkEngine.extractSweepSection2D(sec),
            surfacingData = listOf(-1f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f),
            parametricSpec = ParametricSketchLinkEngine.createSweepLinkSpec(sec),
        )

        val biggerSec = sec.copy(radius = CadUnits.fromMm(6f))
        val res = ParametricSketchLinkEngine.propagateSketchLinks(
            prevObjects = listOf(sec, sweep),
            nextObjects = listOf(biggerSec, sweep),
        )
        assertEquals(listOf("sw_1"), res.rebuiltSolidIds)
        val rebuilt = res.updatedObjects.first { it.objId == "sw_1" }
        assertNotEquals(sweep.sketchPoints, rebuilt.sketchPoints)
    }

    @Test
    fun manufacturability_engine_detects_ok_solid_thin_wall_open_mesh_and_overhang() {
        // 1. Standard 20mm cube -> Watertight, safe wall, no steep overhang
        val goodBox = CadObjectDescriptor(
            objId = "b_ok",
            name = "Test Cube",
            kind = CadKind.BOX,
            width = CadUnits.fromMm(20f),
            height = CadUnits.fromMm(20f),
            depth = CadUnits.fromMm(20f),
        )
        val goodReport = ManufacturabilityEngine.analyzeMesh(MeshBuilder.buildMesh(goodBox), label = goodBox.name)
        assertTrue(goodReport.isWatertight)
        assertEquals(0, goodReport.openEdgeCount)
        assertFalse(goodReport.hasThinWallWarning)
        assertEquals(ManufacturabilitySeverity.OK, goodReport.severity)
        assertEquals("FDM OK", goodReport.shortBadge)

        // 2. Razor-thin plate (0.8mm) -> Thin-wall warning
        val thinPlate = CadObjectDescriptor(
            objId = "b_thin",
            name = "Thin Fin",
            kind = CadKind.BOX,
            width = CadUnits.fromMm(20f),
            height = CadUnits.fromMm(20f),
            depth = CadUnits.fromMm(0.8f),
        )
        val thinReport = ManufacturabilityEngine.analyzeMesh(MeshBuilder.buildMesh(thinPlate), label = thinPlate.name)
        assertTrue(thinReport.isWatertight)
        assertTrue(thinReport.hasThinWallWarning)
        assertEquals(ManufacturabilitySeverity.WARN, thinReport.severity)
        assertTrue(thinReport.shortBadge.startsWith("THIN"))

        // 3. Single floating triangle facing straight down above build plate -> Open + Overhang critical
        val openTris = listOf(
            CadTriangle(
                v0 = Vec3(0f, 2f, 0f),
                v1 = Vec3(1f, 2f, 0f),
                v2 = Vec3(0f, 2f, 1f),
                normal = Vec3(0f, -1f, 0f),
            ),
        )
        val openMesh = CadMesh(
            triangles = openTris,
            edges = emptyList(),
            boundsMin = Vec3(0f, 0f, 0f),
            boundsMax = Vec3(1f, 2f, 1f),
        )
        val openReport = ManufacturabilityEngine.analyzeMesh(openMesh, label = "Floating Face")
        assertFalse(openReport.isWatertight)
        assertEquals(3, openReport.openEdgeCount)
        assertEquals(ManufacturabilitySeverity.CRITICAL, openReport.severity)
        assertTrue(openReport.shortBadge.startsWith("OPEN"))
    }

    @Test
    fun context_strip_shows_linked_sketch_and_manufacturability_chips() {
        val sk = CadObjectDescriptor(
            objId = "sk1",
            name = "Base Profile",
            kind = CadKind.SKETCH_RECT,
        )
        val rev = CadObjectDescriptor(
            objId = "rev1",
            name = "Base Revolve",
            kind = CadKind.REVOLVE,
            parametricSpec = ParametricSketchLinkEngine.createRevolveLinkSpec(sk, 360f, "Y"),
        )
        val goodBoxMesh = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "tmp",
                kind = CadKind.BOX,
                width = CadUnits.fromMm(20f),
                height = CadUnits.fromMm(20f),
                depth = CadUnits.fromMm(20f),
            ),
        )
        val report = ManufacturabilityEngine.analyzeMesh(goodBoxMesh, label = rev.name)
        var jumpedToSketch = false
        var openedMfg = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(380.dp)) {
                    FrostContextStrip(
                        uiState = CadEditorUiState(
                            objects = listOf(sk, rev),
                            meshes = mapOf("rev1" to goodBoxMesh),
                            selectedIds = listOf("rev1"),
                            manufacturabilityReport = report,
                        ),
                        isParamsOpen = false,
                        onSelectTool = {},
                        onToggleToolParams = {},
                        onTriggerBoolean = {},
                        onOpenMods = {},
                        onToggleIsolate = {},
                        onDropToFloor = {},
                        onLoft = {},
                        onJumpToSourceSketch = { jumpedToSketch = true },
                        onOpenManufacturability = { openedMfg = true },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("ctx_source_sketch_chip").assertIsDisplayed().performClick()
        assertTrue(jumpedToSketch)
        composeTestRule.onNodeWithTag("ctx_mfg_status_chip").assertIsDisplayed().performClick()
        assertTrue(openedMfg)
    }

    @Test
    fun manufacturability_dialog_displays_metrics_and_linked_sketch_actions() {
        val goodBoxMesh = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "m1",
                kind = CadKind.BOX,
                width = CadUnits.fromMm(20f),
                height = CadUnits.fromMm(20f),
                depth = CadUnits.fromMm(0.7f),
            ),
        )
        val report = ManufacturabilityEngine.analyzeMesh(goodBoxMesh, label = "Thin Bracket")
        var editedSketch = false
        var unlinked = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                ManufacturabilitySheetDialog(
                    report = report,
                    sourceSketchNames = listOf("Bracket Profile"),
                    onDismiss = {},
                    onJumpToSourceSketch = { editedSketch = true },
                    onUnlinkSolid = { unlinked = true },
                )
            }
        }

        composeTestRule.onNodeWithTag("manufacturability_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mfg_metric_watertight").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mfg_metric_wall").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mfg_metric_overhang").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mfg_edit_linked_sketch_button").assertIsDisplayed().performClick()
        assertTrue(editedSketch)
        composeTestRule.onNodeWithTag("mfg_unlink_solid_button").assertIsDisplayed().performClick()
        assertTrue(unlinked)
    }
}
