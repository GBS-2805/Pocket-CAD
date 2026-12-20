package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.GeometryKernel
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcTransport
import com.example.cad.MeshBuilder
import com.example.cad.WebViewKernelCapability
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.nio.file.Files
import kotlin.math.abs

class ManifoldTransportRecoveryTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(90)

    private val boxA = MeshBuilder.buildMesh(
        CadObjectDescriptor(objId = "a", name = "A", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f),
    )
    private val boxB = MeshBuilder.buildMesh(
        CadObjectDescriptor(
            objId = "b",
            name = "B",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            posX = 1f,
            posY = 1f,
            posZ = 1f,
        ),
    )

    private class CountingFallbackKernel : GeometryKernel {
        override val engineName: String = "CountingFallback"
        var booleanCalls: Int = 0

        override suspend fun booleanOperation(
            meshA: com.example.cad.CadMesh,
            meshB: com.example.cad.CadMesh,
            operation: BooleanOperation,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor {
            booleanCalls++
            return CadObjectDescriptor(objId = resultId, name = resultName, kind = CadKind.CSG_RESULT)
        }
    }

    @Test
    fun webViewCapabilityProbe_requiresTrueResultAndChecksModernSyntax() {
        assertTrue(WebViewKernelCapability.supports("\"true\""))
        assertFalse(WebViewKernelCapability.supports("\"false\""))
        assertFalse(WebViewKernelCapability.supports(null))
        assertFalse(WebViewKernelCapability.supports("null"))
        val probe = WebViewKernelCapability.PROBE_JS
        assertTrue("Probe must validate WebAssembly bytes", probe.contains("WebAssembly.validate"))
        assertTrue("Probe must require BigInt", probe.contains("BigInt"))
        assertTrue("Probe must parse optional chaining and nullish syntax", probe.contains("?.") && probe.contains("??"))
    }

    @Test
    fun nodeTransport_honorsTimeoutForStalledBridge() = runBlocking {
        val dir = Files.createTempDirectory("formia_stall_bridge").toFile()
        val script = java.io.File(dir, "stall_bridge.mjs")
        script.writeText(
            """
            import readline from 'node:readline';
            const lines = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
            let count = 0;
            for await (const line of lines) {
              if (line.trim()) count++;
            }
            setInterval(() => {}, 1000);
            """.trimIndent(),
        )
        val transport = NodeManifoldTransport(script.absolutePath, workingDir = dir)
        try {
            val started = System.nanoTime()
            val response = transport.call("stall_req", "{\"id\":\"stall_req\"}", 150L)
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertNull("Stalled bridge must time out and return null", response)
            assertTrue("Timeout took too long: ${elapsedMs}ms", elapsedMs in 100L..2_000L)
        } finally {
            transport.dispose()
            dir.deleteRecursively()
        }
    }

    @Test
    fun hybridKernel_fallsBackOnTransportCrashTimeoutMismatchedIdAndExceptions() = runBlocking {
        val tempDir = Files.createTempDirectory("formia_crash_bridge").toFile()
        val crashScript = java.io.File(tempDir, "crash_bridge.mjs")
        crashScript.writeText("process.exit(1);\n")
        val crashingTransport = NodeManifoldTransport(crashScript.absolutePath, workingDir = tempDir)
        try {
            val fallback = CountingFallbackKernel()
            val kernel = HybridManifoldGeometryKernel(crashingTransport, fallback = fallback)
            val viaCrash = kernel.booleanOperation(
                boxA, boxB, BooleanOperation.UNION, "crash_result", "Crash Result", 0xFF22D3EEL,
            )
            assertNotNull(viaCrash)
            assertEquals("crash_result", viaCrash!!.objId)
            assertTrue("Crashing bridge must fall back", fallback.booleanCalls == 1)
        } finally {
            crashingTransport.dispose()
            tempDir.deleteRecursively()
        }

        val mismatchFallback = CountingFallbackKernel()
        val mismatchTransport = object : ManifoldRpcTransport {
            override val isAvailable: Boolean = true
            override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String =
                """{"id":"wrong_id","ok":true,"vertices":[],"indices":[]}"""
        }
        val mismatchKernel = HybridManifoldGeometryKernel(mismatchTransport, fallback = mismatchFallback)
        val viaMismatch = mismatchKernel.booleanOperation(
            boxA, boxB, BooleanOperation.UNION, "mismatch_result", "Mismatch Result", 0xFF22D3EEL,
        )
        assertNotNull(viaMismatch)
        assertEquals("mismatch_result", viaMismatch!!.objId)
        assertEquals("Mismatched response id must trigger fallback", 1, mismatchFallback.booleanCalls)

        val throwingFallback = CountingFallbackKernel()
        val throwingTransport = object : ManifoldRpcTransport {
            override val isAvailable: Boolean = true
            override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? =
                error("transport crashed")
        }
        val throwingKernel = HybridManifoldGeometryKernel(throwingTransport, fallback = throwingFallback)
        val viaThrow = throwingKernel.booleanOperation(
            boxA, boxB, BooleanOperation.UNION, "throw_result", "Throw Result", 0xFF22D3EEL,
        )
        assertNotNull(viaThrow)
        assertEquals("throw_result", viaThrow!!.objId)
        assertEquals("Throwing transport must trigger fallback", 1, throwingFallback.booleanCalls)

        val stallFallback = CountingFallbackKernel()
        val stallDir = Files.createTempDirectory("formia_hybrid_stall").toFile()
        val stallScript = java.io.File(stallDir, "stall_bridge.mjs")
        stallScript.writeText(
            """
            import readline from 'node:readline';
            const lines = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
            for await (const line of lines) {
              if (line.trim()) {
                // Never reply; keep the event loop alive.
              }
            }
            setInterval(() => {}, 1000);
            """.trimIndent(),
        )
        val stallTransport = NodeManifoldTransport(stallScript.absolutePath, workingDir = stallDir)
        try {
            val stallKernel = HybridManifoldGeometryKernel(
                stallTransport,
                fallback = stallFallback,
                rpcTimeoutMs = 150L,
            )
            val started = System.nanoTime()
            val viaStall = stallKernel.booleanOperation(
                boxA, boxB, BooleanOperation.UNION, "stall_result", "Stall Result", 0xFF22D3EEL,
            )
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertNotNull(viaStall)
            assertEquals("stall_result", viaStall!!.objId)
            assertEquals("Timed-out transport must trigger fallback", 1, stallFallback.booleanCalls)
            assertTrue("Hybrid fallback after timeout took too long: ${elapsedMs}ms", elapsedMs < 2_000L)
        } finally {
            stallTransport.dispose()
            stallDir.deleteRecursively()
        }
    }

    @Test
    fun realBridge_recoversAfterBadRequestsAndRoutesConcurrentCalls() = runBlocking {
        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            val badRequests = listOf(
                Triple("jvm_bad_op", "jvm_bad_op", """{"id":"jvm_bad_op","op":"filletEverything","args":{}}"""),
                Triple(
                    "jvm_bad_idx",
                    "jvm_bad_idx",
                    """{"id":"jvm_bad_idx","op":"boolean","args":{"operation":"UNION","vertA":[0,0,0,1,0,0,1,1,0],"idxA":[0,1,99],"vertB":[0,0,0,1,0,0,1,1,0],"idxB":[0,1,2]}}""",
                ),
                Triple("jvm_bad_json", "", "{not valid json"),
            )
            for ((label, transportRequestId, rawRequest) in badRequests) {
                val rawResponse = transport.call(transportRequestId, rawRequest, 2_000L)
                assertNotNull("Expected structured error response for $label", rawResponse)
                if (transportRequestId.isNotEmpty()) {
                    val parsed = ManifoldRpcCodec.parseResponse(rawResponse!!)
                    assertNotNull("Expected parseable error response for $label: $rawResponse", parsed)
                    assertEquals(transportRequestId, parsed!!.id)
                    assertFalse("Expected ok=false for $label", parsed.ok)
                    assertNotNull("Expected error text for $label", parsed.error)
                } else {
                    assertTrue("Malformed JSON must report an error", rawResponse!!.contains("Invalid JSON request"))
                }

                val recovery = kernel.booleanOperation(
                    meshA = boxA,
                    meshB = boxB,
                    operation = BooleanOperation.UNION,
                    resultId = "recover_$label",
                    resultName = "Recovered",
                    colorHex = 0xFF22D3EEL,
                )
                assertNotNull("Real kernel must recover after $label", recovery)
                val rebuilt = MeshBuilder.buildMesh(recovery!!)
                assertTrue("Recovered mesh must be watertight after $label", CadKernelMath.isWatertight(rebuilt))
                assertEquals(15_000f, CadKernelMath.signedVolumeMm3(rebuilt), 5f)
            }

            // Concurrent calls through one bridge must return each caller's own result.
            val concurrentResults = (0 until 12).map { index ->
                async(Dispatchers.IO) {
                    val operation = when (index % 3) {
                        0 -> BooleanOperation.UNION
                        1 -> BooleanOperation.INTERSECT
                        else -> BooleanOperation.DIFFERENCE
                    }
                    val expected = when (operation) {
                        BooleanOperation.UNION -> 15_000f
                        BooleanOperation.INTERSECT -> 1_000f
                        BooleanOperation.DIFFERENCE -> 7_000f
                    }
                    val resultId = "concurrent_$index"
                    val descriptor = kernel.booleanOperation(
                        meshA = boxA,
                        meshB = boxB,
                        operation = operation,
                        resultId = resultId,
                        resultName = resultId,
                        colorHex = 0xFF22D3EEL,
                    )
                    assertNotNull("Missing result for $resultId", descriptor)
                    assertEquals(resultId, descriptor!!.objId)
                    val rebuilt = MeshBuilder.buildMesh(descriptor)
                    assertTrue("$resultId must be watertight", CadKernelMath.isWatertight(rebuilt))
                    abs(CadKernelMath.signedVolumeMm3(rebuilt) - expected) < 5f
                }
            }.awaitAll()
            assertTrue("Expected 12 concurrent results to match", concurrentResults.all { it })
        } finally {
            kernel.dispose()
        }
    }
}
