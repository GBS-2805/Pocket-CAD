package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadCamera
import com.example.cad.CsgSolver
import com.example.cad.MeshBuilder
import com.example.cad.SectionAxis
import com.example.cad.SectionCutter
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.CadSceneCodec
import com.example.data.CloudSceneChunk
import com.example.data.LocalCadDraft
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.data.SketchPlane
import com.example.data.selectDeclaredSceneChunkPayloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlin.math.PI

class CadHardeningAndSectionTest {

    @Test
    fun sceneCodec_preservesLargeBakedMeshesAndSurfacingWithoutTruncation() {
        val bakedVertexCount = 26_000
        val bakedVertices = List(bakedVertexCount * 3) { idx -> (idx % 97) * 0.125f }
        val bakedIndices = List(78_000) { idx -> idx % bakedVertexCount } // > 72k indices
        val longSurfacing = List(2_400) { idx -> idx * 0.05f } // > 1600 previously truncated
        val longSketch = List(1_200) { idx -> idx * 0.1f } // > 800 previously truncated
        val manyHoles = List(30) { h -> listOf(h * 0.1f, 0f, h * 0.1f + 0.05f, 0f, h * 0.1f, 0.05f) } // > 24 previously truncated

        val bakedObj = CadObjectDescriptor(
            objId = "large_csg",
            name = "Large Baked Cut",
            kind = CadKind.CSG_RESULT,
            bakedVertices = bakedVertices,
            bakedIndices = bakedIndices,
        )
        val loftObj = CadObjectDescriptor(
            objId = "dense_loft",
            name = "Dense Loft",
            kind = CadKind.LOFT,
            sketchPoints = longSketch,
            surfacingData = longSurfacing,
            holeLoops = manyHoles,
            sketchPlane = SketchPlane.XY,
        )

        // Force multi-chunk splitting with a tight chunk size and verify exact lossless restore
        val chunks = CadSceneCodec.encodeToChunks(listOf(bakedObj, loftObj), chunkCharLimit = 20_000)
        assertTrue("Expected multi-chunk encoding, got ${chunks.size}", chunks.size >= 2)

        val decoded = CadSceneCodec.decodeFromChunks(chunks)
        assertEquals(2, decoded.size)
        assertEquals(78_000, decoded[0].bakedIndices.size)
        assertEquals(bakedVertexCount * 3, decoded[0].bakedVertices.size)
        assertEquals(1_200, decoded[1].sketchPoints.size)
        assertEquals(2_400, decoded[1].surfacingData.size)
        assertEquals(30, decoded[1].holeLoops.size)
        assertEquals(bakedIndices.last(), decoded[0].bakedIndices.last())
        assertEquals(longSurfacing.last(), decoded[1].surfacingData.last(), 1e-6f)
    }

    @Test
    fun localDraftStore_persistsMarksSyncedAndSurvivesCorruptPayload() {
        val tempDir = Files.createTempDirectory("formia_draft_test").toFile()
        try {
            val store = LocalDraftStore(tempDir)
            val sampleObj = CadObjectDescriptor(
                objId = "box_1",
                name = "Housing Block",
                kind = CadKind.BOX,
                width = 3.6f,
                height = 1.8f,
                depth = 2.4f,
            )
            val draft = LocalCadDraft(
                userId = "designer_1",
                projectId = "proj_abc",
                name = "Bracket v2",
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = MatcapPreset.TITANIUM,
                gridSnap = true,
                orthographic = false,
                baseCloudRevision = "rev_1",
                hasUnsyncedChanges = true,
                savedAtMs = 1_700_000_000_000L,
                objects = listOf(sampleObj),
            )
            store.saveDraft(draft)

            val loaded = store.loadDraft("designer_1", "proj_abc")
            assertNotNull(loaded)
            assertEquals("Bracket v2", loaded!!.name)
            assertTrue(loaded.hasUnsyncedChanges)
            assertEquals("rev_1", loaded.baseCloudRevision)
            assertEquals(1, loaded.objects.size)
            assertEquals(3.6f, loaded.objects.first().width, 1e-5f)

            store.markSynced("designer_1", "proj_abc", "rev_2")
            val synced = store.loadDraft("designer_1", "proj_abc")
            assertNotNull(synced)
            assertFalse(synced!!.hasUnsyncedChanges)
            assertEquals("rev_2", synced.baseCloudRevision)

            // Corrupt file should return null safely without throwing
            val corruptFile = File(tempDir, "designer_1__corrupt_proj.draft")
            corruptFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            assertNull(store.loadDraft("designer_1", "corrupt_proj"))

            store.deleteDraft("designer_1", "proj_abc")
            assertNull(store.loadDraft("designer_1", "proj_abc"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun sectionCutter_subtractsInteriorHoleLoopArea() {
        val boxObj = CadObjectDescriptor(
            objId = "plate",
            name = "Drilled Plate",
            kind = CadKind.BOX,
            posY = 1.0f,
            width = 4.0f, // 40 mm
            height = 2.0f, // 20 mm
            depth = 4.0f, // 40 mm -> 1600 mm² horizontal section
        )
        val cylObj = CadObjectDescriptor(
            objId = "bore",
            name = "Center Bore",
            kind = CadKind.CYLINDER,
            posY = 1.0f,
            radius = 1.0f, // 10 mm -> pi * 10^2 ≈ 314.16 mm² hole
            height = 2.6f,
        )
        val cutDesc = CsgSolver.execute(
            meshA = MeshBuilder.buildMesh(boxObj),
            meshB = MeshBuilder.buildMesh(cylObj),
            operation = BooleanOperation.DIFFERENCE,
            resultId = "plate_cut",
            resultName = "Drilled Plate Cut",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(cutDesc)
        val cutMesh = MeshBuilder.buildMesh(cutDesc!!)

        val sec = SectionCutter.slice(
            objects = listOf(cutDesc),
            meshes = mapOf(cutDesc.objId to cutMesh),
            axis = SectionAxis.Y,
            offsetUnits = 1.0f,
        )

        val expectedMm2 = (1600.0 - PI * 100.0).toFloat() // ~1285.8 mm²
        assertEquals(2, sec.contours.size)
        assertEquals(expectedMm2, sec.areaMm2, 35f)
    }

    @Test
    fun cameraIntersectPlane_supportsDistantFramedLargeScenes() {
        val cam = CadCamera(
            yawDeg = 35f,
            pitchDeg = 45f,
            distance = 120f, // large assembly framed far out
            orthographic = false,
        )
        val hit = cam.intersectPlane(
            screenX = 500f,
            screenY = 500f,
            width = 1000f,
            height = 1000f,
            plane = SketchPlane.XZ,
        )
        assertNotNull("Large-distance camera should still intersect XZ workplane", hit)
    }

    @Test
    fun sceneCodec_rejectsOutOfBoundsHoleAndBakedIndexCounts() {
        for (badHoleCount in listOf(-1, CadSceneCodec.MAX_HOLE_LOOPS + 1)) {
            val bytes = buildMinimalV1ObjectBinary(holeCount = badHoleCount)
            val error = assertThrows(IllegalArgumentException::class.java) {
                CadSceneCodec.deserializeObjectsBinary(bytes)
            }
            assertTrue(
                "Expected hole loop count error, got: ${error.message}",
                error.message.orEmpty().contains("hole loop count")
            )
        }
        for (badIdxCount in listOf(-1, CadSceneCodec.MAX_BAKED_INDICES + 1)) {
            val bytes = buildMinimalV1ObjectBinary(idxCount = badIdxCount)
            val error = assertThrows(IllegalArgumentException::class.java) {
                CadSceneCodec.deserializeObjectsBinary(bytes)
            }
            assertTrue(
                "Expected baked index count error, got: ${error.message}",
                error.message.orEmpty().contains("baked index count")
            )
        }
    }

    @Test
    fun sceneCodec_rejectsCorruptExtraPayloadsAndTooManyChunks() {
        val box = CadObjectDescriptor(
            objId = "box_1",
            name = "Box",
            kind = CadKind.BOX,
            width = 3.6f,
            height = 1.8f,
            depth = 2.4f,
        )
        val tooManyChunks = assertThrows(IllegalArgumentException::class.java) {
            CadSceneCodec.decodeFromChunks(List(CadSceneCodec.MAX_CHUNKS + 1) { "AAAA" })
        }
        assertTrue(tooManyChunks.message.orEmpty().contains("chunk count"))

        assertThrows(IllegalArgumentException::class.java) {
            CadSceneCodec.decodeFromChunks(listOf("not-base64"))
        }

        val validBytes = CadSceneCodec.serializeObjectsBinary(listOf(box))
        val trailingPayload = Base64.getEncoder().encodeToString(
            gzipBytes(validBytes + byteArrayOf(0x7F, 0x7F, 0x7F, 0x7F))
        )
        val trailingError = assertThrows(IllegalArgumentException::class.java) {
            CadSceneCodec.decodeFromChunks(listOf(trailingPayload))
        }
        assertTrue(trailingError.message.orEmpty().contains("trailing scene data"))

        val corruptPayload = Base64.getEncoder().encodeToString(gzipBytes(byteArrayOf(1, 2, 3)))
        assertThrows(Exception::class.java) {
            CadSceneCodec.decodeFromChunks(listOf(corruptPayload))
        }
    }

    @Test
    fun sceneCodec_rejectsOversizedDecompressedPayload() {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            val block = ByteArray(64 * 1024)
            var remaining = CadSceneCodec.MAX_DECOMPRESSED_BYTES + 1
            while (remaining > 0) {
                val size = minOf(block.size, remaining)
                gz.write(block, 0, size)
                remaining -= size
            }
        }
        val payload = Base64.getEncoder().encodeToString(baos.toByteArray())
        val error = assertThrows(IllegalArgumentException::class.java) {
            CadSceneCodec.decodeFromChunks(listOf(payload))
        }
        assertTrue(error.message.orEmpty().contains("Decompressed scene exceeds"))
    }

    @Test
    fun cloudChunkSelection_decodesOnlyDeclaredChunksAndIgnoresExtraPayloads() {
        val box = CadObjectDescriptor(
            objId = "box_1",
            name = "Box",
            kind = CadKind.BOX,
            width = 3f,
            height = 2f,
            depth = 1f,
            bakedVertices = List(3_000) { idx -> (idx % 113) * 0.125f },
            bakedIndices = List(1_500) { idx -> idx % 500 },
        )
        val chunks = CadSceneCodec.encodeToChunks(listOf(box), chunkCharLimit = 1024)
        assertTrue(chunks.isNotEmpty())
        val documents = buildList {
            chunks.forEachIndexed { index, payload ->
                add(CloudSceneChunk(chunkIndex = index.toLong(), payload = payload))
            }
            add(CloudSceneChunk(chunkIndex = chunks.size.toLong(), payload = "EXTRA_PAYLOAD"))
            add(CloudSceneChunk(chunkIndex = chunks.size.toLong() + 3, payload = null))
        }.shuffled()

        val selected = selectDeclaredSceneChunkPayloads(chunks.size, documents)
        assertEquals(chunks, selected)
        val decoded = CadSceneCodec.decodeFromChunks(selected)
        assertEquals(1, decoded.size)
        assertEquals("box_1", decoded.single().objId)
        assertEquals(3_000, decoded.single().bakedVertices.size)
    }

    @Test
    fun cloudChunkSelection_rejectsMissingDuplicateAndCorruptChunks() {
        val valid = listOf(
            CloudSceneChunk(chunkIndex = 0L, payload = "AAAA"),
            CloudSceneChunk(chunkIndex = 1L, payload = "BBBB"),
        )
        assertEquals(listOf("AAAA", "BBBB"), selectDeclaredSceneChunkPayloads(2, valid.reversed()))
        assertEquals(
            listOf("AAAA"),
            selectDeclaredSceneChunkPayloads(
                1,
                listOf(
                    CloudSceneChunk(chunkIndex = 0L, payload = "AAAA"),
                    CloudSceneChunk(chunkIndex = 1L, payload = null),
                ),
            ),
        )
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(2, listOf(CloudSceneChunk(0L, "AAAA")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(
                1,
                listOf(CloudSceneChunk(0L, "AAAA"), CloudSceneChunk(0L, "BBBB")),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(1, listOf(CloudSceneChunk(0L, null)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(1, listOf(CloudSceneChunk(0L, "")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(1, listOf(CloudSceneChunk(null, "AAAA")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(1, listOf(CloudSceneChunk(-1L, "AAAA")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(
                1,
                listOf(CloudSceneChunk(CadSceneCodec.MAX_CHUNKS.toLong(), "AAAA")),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(0, emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            selectDeclaredSceneChunkPayloads(CadSceneCodec.MAX_CHUNKS + 1, emptyList())
        }
    }

    private fun gzipBytes(raw: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz -> gz.write(raw) }
        return baos.toByteArray()
    }

    private fun buildMinimalV1ObjectBinary(holeCount: Int = 0, idxCount: Int = 0): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(0x464D4331)
            out.writeInt(1) // version 1
            out.writeInt(1) // one object
            out.writeUTF("box_1")
            out.writeUTF("Box")
            out.writeUTF(CadKind.BOX.id)
            out.writeBoolean(false) // parentId
            out.writeBoolean(false) // collapsed
            repeat(9) { out.writeFloat(0f) } // position, rotation, scale
            repeat(8) { out.writeFloat(1f) } // dimensions and parameters
            out.writeUTF("Z") // revolveAxis
            out.writeUTF("") // sketchText
            out.writeFloat(4f) // textSizeMm
            out.writeFloat(1f) // lightIntensity
            out.writeBoolean(true) // visible
            out.writeBoolean(false) // locked
            out.writeLong(0xFF22D3EEL) // colorHex
            out.writeUTF(SketchPlane.XY.id)
            out.writeBoolean(false) // customPlaneFrame
            out.writeInt(0) // sketchPoints
            out.writeInt(0) // surfacingData
            out.writeInt(holeCount)
            if (holeCount == 0) {
                out.writeInt(0) // bakedVertices
                out.writeInt(idxCount)
                repeat(idxCount.coerceIn(0, 16)) { out.writeInt(it) }
            }
        }
        return baos.toByteArray()
    }
}
