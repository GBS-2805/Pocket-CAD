package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.cad.CadMesh
import com.example.cad.CadTriangle
import com.example.cad.LiveDimensionKind
import com.example.cad.ManufacturabilityEngine
import com.example.cad.ManufacturabilityReport
import com.example.cad.ManufacturabilitySeverity
import com.example.cad.MfgProcessMode
import com.example.cad.NurbsEngine
import com.example.cad.NurbsSurfaceSpec
import com.example.cad.ParametricSketchLinkEngine
import com.example.cad.ParametricTimeline
import com.example.cad.ParametricTimelineEntry
import com.example.cad.TimelineRegenStatus
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.ParametricConstraintInspectorSheet
import com.example.ui.ParametricTimelinePanel
import com.example.ui.ViewportManufacturabilityHud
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class ConstraintSheetHeatmapTimelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makeBoxMesh(sx: Float, sy: Float, sz: Float): CadMesh {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val p000 = Vec3(-hx, 0f, -hz)
        val p100 = Vec3(hx, 0f, -hz)
        val p110 = Vec3(hx, sy, -hz)
        val p010 = Vec3(-hx, sy, -hz)
        val p001 = Vec3(-hx, 0f, hz)
        val p101 = Vec3(hx, 0f, hz)
        val p111 = Vec3(hx, sy, hz)
        val p011 = Vec3(-hx, sy, hz)
        val tris = listOf(
            // front (+Z)
            CadTriangle(p001, p101, p111, Vec3(0f, 0f, 1f)),
            CadTriangle(p001, p111, p011, Vec3(0f, 0f, 1f)),
            // back (-Z)
            CadTriangle(p100, p000, p010, Vec3(0f, 0f, -1f)),
            CadTriangle(p100, p010, p110, Vec3(0f, 0f, -1f)),
            // right (+X)
            CadTriangle(p101, p100, p110, Vec3(1f, 0f, 0f)),
            CadTriangle(p101, p110, p111, Vec3(1f, 0f, 0f)),
            // left (-X)
            CadTriangle(p000, p001, p011, Vec3(-1f, 0f, 0f)),
            CadTriangle(p000, p011, p010, Vec3(-1f, 0f, 0f)),
            // top (+Y)
            CadTriangle(p011, p111, p110, Vec3(0f, 1f, 0f)),
            CadTriangle(p011, p110, p010, Vec3(0f, 1f, 0f)),
            // bottom (-Y)
            CadTriangle(p000, p100, p101, Vec3(0f, -1f, 0f)),
            CadTriangle(p000, p101, p001, Vec3(0f, -1f, 0f)),
        )
        return CadMesh(
            triangles = tris,
            edges = emptyList(),
            boundsMin = Vec3(-hx, 0f, -hz),
            boundsMax = Vec3(hx, sy, hz),
        )
    }

    @Test
    fun sketchNurbsLink_rebuildsAndPreservesNurbsParameters() {
        val spline = CadObjectDescriptor(
            objId = "spl_1",
            name = "Wing Profile",
            kind = CadKind.SKETCH_SPLINE,
            sketchPoints = listOf(-1f, -0.5f, 1f, -0.5f, 1f, 0.5f, -1f, 0.5f),
        )
        val initialSpec = NurbsEngine.buildSurfaceSpecFromSpline(spline.sketchPoints).copy(
            crownLiftMm = 14f,
            centerWeight = 2.1f,
            thicknessMm = 3.5f,
            degreeU = 3,
            degreeV = 3,
        )
        val nurbs = CadObjectDescriptor(
            objId = "nurbs_1",
            name = "NURBS Ribbon 1",
            kind = CadKind.NURBS_SURFACE,
            surfacingData = NurbsEngine.packSpec(initialSpec),
            parametricSpec = ParametricSketchLinkEngine.createNurbsLinkSpec(spline),
        )

        val stretchedSpline = spline.copy(
            sketchPoints = listOf(-2.5f, -0.8f, 2.5f, -0.8f, 2.5f, 0.8f, -2.5f, 0.8f),
        )

        val result = ParametricSketchLinkEngine.propagateSketchLinks(
            prevObjects = listOf(spline, nurbs),
            nextObjects = listOf(stretchedSpline, nurbs),
        )

        assertEquals(listOf("nurbs_1"), result.rebuiltSolidIds)
        val rebuiltNurbs = result.updatedObjects.first { it.objId == "nurbs_1" }
        val rebuiltSpec = NurbsEngine.unpackSpec(rebuiltNurbs.surfacingData)
        assertNotNull(rebuiltSpec)
        assertEquals(14f, rebuiltSpec!!.crownLiftMm, 0.01f)
        assertEquals(2.1f, rebuiltSpec.centerWeight, 0.01f)
        assertEquals(3.5f, rebuiltSpec.thicknessMm, 0.01f)
        assertEquals(3, rebuiltSpec.degreeU)
        assertEquals(3, rebuiltSpec.degreeV)
        assertTrue(rebuiltSpec.widthUnits > initialSpec.widthUnits)
    }

    @Test
    fun manufacturabilityEngine_fdmVsCncThresholdsDiffer() {
        // 1.3 mm wall (0.13 scene units where 1 unit = 10 mm) passes FDM (>=1.2mm) but warns CNC (>=1.5mm)
        val thinWallMesh = makeBoxMesh(sx = 0.13f, sy = 2f, sz = 2f)
        val fdmWall = ManufacturabilityEngine.analyzeMesh(thinWallMesh, "Bracket", MfgProcessMode.FDM)
        val cncWall = ManufacturabilityEngine.analyzeMesh(thinWallMesh, "Bracket", MfgProcessMode.CNC)

        assertFalse("FDM should pass 1.3mm wall", fdmWall.hasThinWallWarning)
        assertEquals("FDM OK", fdmWall.shortBadge)
        assertTrue("CNC should warn on 1.3mm wall", cncWall.hasThinWallWarning)
        assertTrue("CNC badge should indicate thin wall", cncWall.shortBadge.startsWith("THIN"))

        // Elevated 30° downward sloped face: geometric normal = (0, -0.5, +0.866)
        // passes FDM (45° threshold) and warns CNC undercut (15° threshold)
        val sloped = CadTriangle(
            v0 = Vec3(-1.5f, 1.0f, 0f),
            v1 = Vec3(1.5f, 1.0f, 0f),
            v2 = Vec3(0f, 1.0f + 1.7320508f, 1.0f),
            normal = Vec3(0f, -0.5f, 0.8660254f),
        )
        val meshWithSlope = CadMesh(
            triangles = makeBoxMesh(2f, 2f, 2f).triangles + sloped,
            edges = emptyList(),
            boundsMin = Vec3(-1.5f, 0f, -1f),
            boundsMax = Vec3(1.5f, 2.74f, 1f),
        )
        val fdmSlope = ManufacturabilityEngine.analyzeMesh(meshWithSlope, "Part", MfgProcessMode.FDM)
        val cncSlope = ManufacturabilityEngine.analyzeMesh(meshWithSlope, "Part", MfgProcessMode.CNC)
        assertFalse("FDM should not warn on 30° overhang", fdmSlope.hasOverhangWarning)
        assertTrue("CNC should warn on 30° undercut", cncSlope.hasOverhangWarning)
    }

    @Test
    fun parametricTimeline_truncatesRedoBranchAndCapsSize() {
        var entries = emptyList<ParametricTimelineEntry>()
        var cursor = -1

        val r1 = ParametricTimeline.append(entries, cursor, "Step 1", "OK", TimelineRegenStatus.CLEAN, 0, emptyList(), emptyList(), timestampMs = 1L)
        entries = r1.first; cursor = r1.second
        val r2 = ParametricTimeline.append(entries, cursor, "Step 2", "REGEN", TimelineRegenStatus.REGENERATED, 1, emptyList(), emptyList(), timestampMs = 2L)
        entries = r2.first; cursor = r2.second
        val r3 = ParametricTimeline.append(entries, cursor, "Step 3", "WARN", TimelineRegenStatus.WARNING, 0, emptyList(), emptyList(), timestampMs = 3L)
        entries = r3.first; cursor = r3.second

        assertEquals(3, entries.size)
        assertEquals(2, cursor)

        // Append after jumping back to index 0 -> truncates Steps 2 & 3
        val branched = ParametricTimeline.append(entries, cursor = 0, "Branch A", "OK", TimelineRegenStatus.CLEAN, 0, emptyList(), emptyList(), timestampMs = 4L)
        assertEquals(2, branched.first.size)
        assertEquals("Branch A", branched.first.last().label)
        assertEquals(1, branched.second)

        // Overflow cap
        var capped = branched
        for (i in 0 until 55) {
            capped = ParametricTimeline.append(capped.first, capped.second, "Edit $i", "", TimelineRegenStatus.CLEAN, 0, emptyList(), emptyList(), timestampMs = 10L + i)
        }
        assertEquals(ParametricTimeline.MAX_ENTRIES, capped.first.size)
        assertEquals(ParametricTimeline.MAX_ENTRIES - 1, capped.second)
    }

    @Test
    fun viewportMfgHud_displaysStatusAndFiresToggles() {
        var reportClicked = false
        var heatmapClicked = false
        var modeClicked = false
        val sampleReport = ManufacturabilityReport(
            subjectLabel = "Housing",
            isWatertight = true,
            openEdgeCount = 0,
            minWallThicknessMm = 2.4f,
            hasThinWallWarning = false,
            overhangPercent = 0f,
            maxOverhangDeg = 0f,
            hasOverhangWarning = false,
            triangleCount = 12,
            severity = ManufacturabilitySeverity.OK,
            shortBadge = "FDM OK",
            issues = emptyList(),
            processMode = MfgProcessMode.FDM,
        )

        composeRule.setContent {
            FormiaTheme {
                ViewportManufacturabilityHud(
                    report = sampleReport,
                    processMode = MfgProcessMode.FDM,
                    heatmapEnabled = false,
                    onOpenReport = { reportClicked = true },
                    onToggleHeatmap = { heatmapClicked = true },
                    onToggleProcessMode = { modeClicked = true },
                    engineName = "Formia Deterministic Kernel (Fallback)",
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hud_watertight_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("hud_overhang_heatmap_toggle").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("hud_process_mode_toggle").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("hud_active_engine").assertIsDisplayed().assertTextEquals("FALLBACK")

        assertTrue(reportClicked)
        assertTrue(heatmapClicked)
        assertTrue(modeClicked)
    }

    @Test
    fun constraintInspectorSheet_displaysDimensionsAndNurbsHooks() {
        val spline = CadObjectDescriptor(
            objId = "spl_1",
            name = "Base Profile",
            kind = CadKind.SKETCH_RECT,
            width = 4f,
            depth = 2f,
        )
        val nurbsSpec = NurbsSurfaceSpec(crownLiftMm = 8f, centerWeight = 1.5f, thicknessMm = 2f)
        val nurbs = CadObjectDescriptor(
            objId = "nurbs_1",
            name = "Top Canopy",
            kind = CadKind.NURBS_SURFACE,
            surfacingData = NurbsEngine.packSpec(nurbsSpec),
            parametricSpec = ParametricSketchLinkEngine.createNurbsLinkSpec(spline),
        )
        var dimApplied: Pair<String, LiveDimensionKind>? = null
        var nurbsUpdated = false

        composeRule.setContent {
            FormiaTheme {
                ParametricConstraintInspectorSheet(
                    primaryObject = spline,
                    allObjects = listOf(spline, nurbs),
                    meshes = emptyMap(),
                    onDismiss = {},
                    onApplyDimension = { id, _, _, kind, _ -> dimApplied = id to kind },
                    onTapEditDimension = {},
                    onApplyConstraintKind = {},
                    onAutoConstrainHV = {},
                    onUpdateNurbs = { _, _, _ -> nurbsUpdated = true },
                    onConvertToNurbs = {},
                    onRebuildAllLinks = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("constraint_inspector_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("constraint_nurbs_hooks").assertIsDisplayed()
        composeRule.onNodeWithTag("constraint_dim_inc_0").performClick()
        composeRule.onNodeWithTag("nurbs_thick_inc").performClick()

        assertEquals("spl_1", dimApplied?.first)
        assertEquals(LiveDimensionKind.LENGTH_MM, dimApplied?.second)
        assertTrue(nurbsUpdated)
    }

    @Test
    fun timelinePanel_expandsAndJumpsToEntry() {
        val entry1 = ParametricTimelineEntry(
            id = "e1",
            stepNumber = 1,
            label = "Base Rect: 40 mm",
            detail = "Rebuilt 1 solid · FDM OK",
            timestampMs = 1L,
            regenStatus = TimelineRegenStatus.REGENERATED,
            rebuiltSolidCount = 1,
            snapshotObjects = emptyList(),
            snapshotSelectedIds = emptyList(),
        )
        var jumpedTo = -1
        var undoClicked = false

        composeRule.setContent {
            FormiaTheme {
                ParametricTimelinePanel(
                    entries = listOf(entry1),
                    cursor = 0,
                    expanded = true,
                    canUndo = true,
                    canRedo = false,
                    onToggleExpanded = {},
                    onUndo = { undoClicked = true },
                    onRedo = {},
                    onJumpToIndex = { jumpedTo = it },
                    onRebuildAllLinks = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("timeline_expanded_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("timeline_entry_1").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("timeline_undo_button").performClick()

        assertEquals(0, jumpedTo)
        assertTrue(undoClicked)
    }
}
