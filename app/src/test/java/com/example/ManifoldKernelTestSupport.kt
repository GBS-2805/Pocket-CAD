package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadMesh
import com.example.cad.GeometryKernel
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcTransport
import com.example.cad.Vec3
import com.example.data.CadObjectDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Node-backed JSON-lines transport for JVM tests. It honors the caller's timeout and
 * returns null on timeout, process exit, or stale/mismatched response IDs.
 */
class NodeManifoldTransport(
    scriptPath: String = System.getProperty("formia.kernelBridgeScript")
        ?: error("Missing formia.kernelBridgeScript system property"),
    workingDir: File? = null,
) : ManifoldRpcTransport {
    private val scriptFile = File(scriptPath)
    private val process: Process
    private val writer: BufferedWriter
    private val reader: java.io.BufferedReader
    private val responses = LinkedBlockingQueue<Any>()
    private val stderr = StringBuilder()
    private val readerThread: Thread
    private val stderrThread: Thread
    private val disposed = AtomicBoolean(false)
    private val lock = Any()

    private object EndOfStream

    init {
        require(scriptFile.isFile) { "Missing Manifold kernel bridge script: ${scriptFile.absolutePath}" }
        process = ProcessBuilder("node", scriptFile.absolutePath)
            .directory(workingDir ?: scriptFile.parentFile?.parentFile)
            .redirectErrorStream(false)
            .start()
        writer = process.outputStream.bufferedWriter()
        reader = process.inputStream.bufferedReader()
        stderrThread = Thread {
            runCatching {
                process.errorStream.bufferedReader().forEachLine { line ->
                    synchronized(stderr) { stderr.appendLine(line) }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        readerThread = Thread {
            try {
                reader.forEachLine { line -> responses.offer(line) }
            } catch (_: Exception) {
                // The process was disposed or exited; signal end-of-stream below.
            } finally {
                responses.offer(EndOfStream)
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    override val isAvailable: Boolean
        get() = !disposed.get() && process.isAlive

    fun stderrText(): String = synchronized(stderr) { stderr.toString() }

    override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? =
        withContext(Dispatchers.IO) {
            if (!isAvailable) return@withContext null
            synchronized(lock) {
                if (!isAvailable) return@synchronized null
                awaitResponseOnLock(requestId, requestJson, timeoutMs)
            }
        }

    private fun awaitResponseOnLock(requestId: String, requestJson: String, timeoutMs: Long): String? {
        try {
            writer.write(requestJson)
            writer.newLine()
            writer.flush()
        } catch (_: Exception) {
            return null
        }
        val deadlineNanos = System.nanoTime() + timeoutMs.coerceAtLeast(1L) * 1_000_000L
        while (true) {
            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0L) return null
            val next: Any? = try {
                responses.poll(minOf(remainingNanos, 100_000_000L), TimeUnit.NANOSECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
            if (next == null) {
                if (!process.isAlive) return null
                continue
            }
            if (next === EndOfStream) return null
            val line = next as String
            val responseId = ManifoldRpcCodec.extractResponseId(line)
                ?: ManifoldRpcCodec.parseResponse(line)?.id
            if (responseId == requestId) return line
            // Ignore stale responses left over from earlier timed-out requests.
        }
    }

    override fun dispose() {
        if (!disposed.compareAndSet(false, true)) return
        runCatching { writer.close() }
        if (process.isAlive) {
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                runCatching { process.waitFor(1, TimeUnit.SECONDS) }
            }
        }
        runCatching { readerThread.join(1_000) }
        if (!readerThread.isAlive) {
            runCatching { reader.close() }
        }
        runCatching { stderrThread.join(500) }
        responses.clear()
        responses.offer(EndOfStream)
    }
}

class FailOnFallbackKernel : GeometryKernel {
    override val engineName: String = "FailOnFallback"

    override suspend fun booleanOperation(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

    override suspend fun hollowShellOperation(
        mesh: CadMesh,
        wallThicknessUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

    override suspend fun planarSplitOperation(
        mesh: CadMesh,
        normal: Vec3,
        offsetUnits: Float,
        resultIdPos: String,
        resultIdNeg: String,
        baseName: String,
        colorHex: Long,
    ): Pair<CadObjectDescriptor, CadObjectDescriptor>? = error("Fallback must not be used when the real Manifold kernel is available")

    override suspend fun smoothRefineOperation(
        mesh: CadMesh,
        subdivisions: Int,
        creaseAngleDeg: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

    override suspend fun convexHullOperation(
        meshes: List<CadMesh>,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")
}

object KernelTestPaths {
    fun bridgeScript(): File = File(
        System.getProperty("formia.kernelBridgeScript")
            ?: error("Missing formia.kernelBridgeScript system property"),
    )

    fun fixturesFile(): File = File(
        System.getProperty("formia.kernelFixturesFile")
            ?: error("Missing formia.kernelFixturesFile system property"),
    )
}
