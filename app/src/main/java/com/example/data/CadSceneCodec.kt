package com.example.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.min

/**
 * Lossless, dependency-free binary + GZIP + Base64 codec for CAD scenes.
 * Avoids Firestore 1 MiB single-document limits and eliminates silent float/triangle
 * truncation by splitting compressed scene payloads into fixed-size chunk strings.
 */
object CadSceneCodec {
    private const val MAGIC = 0x464D4331 // "FMC1"
    private const val VERSION = 2
    private const val MAX_FEATURE_DEPTH = 8
    const val DEFAULT_CHUNK_CHAR_LIMIT = 450_000
    const val MAX_CHUNKS = 64
    const val MAX_DECOMPRESSED_BYTES = 32 * 1024 * 1024
    const val MAX_HOLE_LOOPS = 1_024
    const val MAX_BAKED_INDICES = 2_000_000

    fun encodeToChunks(
        objects: List<CadObjectDescriptor>,
        chunkCharLimit: Int = DEFAULT_CHUNK_CHAR_LIMIT,
    ): List<String> {
        if (objects.isEmpty()) return emptyList()
        val compressed = gzipCompress(serializeObjectsBinary(objects))
        val b64 = PureBase64.encode(compressed)
        if (b64.isEmpty()) return emptyList()
        val limit = chunkCharLimit.coerceAtLeast(1024)
        val chunks = ArrayList<String>((b64.length + limit - 1) / limit)
        var offset = 0
        while (offset < b64.length) {
            val end = min(offset + limit, b64.length)
            chunks.add(b64.substring(offset, end))
            offset = end
        }
        require(chunks.size <= MAX_CHUNKS) {
            "Scene exceeds maximum cloud storage quota (${chunks.size}/$MAX_CHUNKS chunks)."
        }
        return chunks
    }

    fun decodeFromChunks(chunks: List<String>): List<CadObjectDescriptor> {
        if (chunks.isEmpty()) return emptyList()
        require(chunks.size <= MAX_CHUNKS) {
            "Scene exceeds maximum chunk count (${chunks.size}/$MAX_CHUNKS chunks)."
        }
        val combined = buildString(chunks.sumOf { it.length }) {
            chunks.forEach { append(it) }
        }
        if (combined.isBlank()) return emptyList()
        val compressed = PureBase64.decode(combined)
        val raw = gzipDecompress(compressed)
        return deserializeObjectsBinary(raw)
    }

    fun serializeObjectsBinary(objects: List<CadObjectDescriptor>): ByteArray {
        val baos = ByteArrayOutputStream(objects.size * 128 + 16)
        DataOutputStream(baos).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeInt(objects.size)
            for (obj in objects) {
                writeObjectBinary(out, obj, depth = 0)
            }
        }
        return baos.toByteArray()
    }

    fun deserializeObjectsBinary(bytes: ByteArray): List<CadObjectDescriptor> {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val magic = input.readInt()
            require(magic == MAGIC) { "Invalid Formia scene codec header." }
            val version = input.readInt()
            require(version in 1..VERSION) { "Unsupported scene codec version: $version" }
            val count = input.readInt()
            require(count in 0..10_000) { "Invalid object count: $count" }
            val result = ArrayList<CadObjectDescriptor>(count)
            repeat(count) {
                result.add(readObjectBinary(input, version, depth = 0))
            }
            val trailingBytes = input.available()
            require(trailingBytes == 0) {
                "Unexpected trailing scene data ($trailingBytes bytes)."
            }
            return result
        }
    }

    private fun writeObjectBinary(out: DataOutputStream, obj: CadObjectDescriptor, depth: Int) {
        require(obj.holeLoops.size <= MAX_HOLE_LOOPS) {
            "Invalid hole loop count: ${obj.holeLoops.size}"
        }
        require(obj.bakedIndices.size <= MAX_BAKED_INDICES) {
            "Invalid baked index count: ${obj.bakedIndices.size}"
        }
        out.writeUTF(obj.objId)
        out.writeUTF(obj.name)
        out.writeUTF(obj.kind.id)
        out.writeBoolean(obj.parentId != null)
        if (obj.parentId != null) out.writeUTF(obj.parentId)
        out.writeBoolean(obj.collapsed)

        out.writeFloat(obj.posX)
        out.writeFloat(obj.posY)
        out.writeFloat(obj.posZ)
        out.writeFloat(obj.rotX)
        out.writeFloat(obj.rotY)
        out.writeFloat(obj.rotZ)
        out.writeFloat(obj.scaleX)
        out.writeFloat(obj.scaleY)
        out.writeFloat(obj.scaleZ)

        out.writeFloat(obj.width)
        out.writeFloat(obj.height)
        out.writeFloat(obj.depth)
        out.writeFloat(obj.radius)
        out.writeFloat(obj.extrudeHeight)
        out.writeFloat(obj.filletRadius)
        out.writeFloat(obj.chamferAmount)
        out.writeFloat(obj.revolveAngleDeg)
        out.writeUTF(obj.revolveAxis)
        out.writeUTF(obj.sketchText)
        out.writeFloat(obj.textSizeMm)
        out.writeFloat(obj.lightIntensity)
        out.writeBoolean(obj.visible)
        out.writeBoolean(obj.locked)
        out.writeLong(obj.colorHex)
        out.writeUTF(obj.sketchPlane.id)

        val frame = obj.customPlaneFrame
        out.writeBoolean(frame != null)
        if (frame != null) {
            out.writeFloat(frame.originX)
            out.writeFloat(frame.originY)
            out.writeFloat(frame.originZ)
            out.writeFloat(frame.normalX)
            out.writeFloat(frame.normalY)
            out.writeFloat(frame.normalZ)
            out.writeFloat(frame.uX)
            out.writeFloat(frame.uY)
            out.writeFloat(frame.uZ)
            out.writeFloat(frame.vX)
            out.writeFloat(frame.vY)
            out.writeFloat(frame.vZ)
            out.writeUTF(frame.label)
        }

        writeFloatList(out, obj.sketchPoints)
        writeFloatList(out, obj.surfacingData)

        out.writeInt(obj.holeLoops.size)
        for (loop in obj.holeLoops) {
            writeFloatList(out, loop)
        }

        writeFloatList(out, obj.bakedVertices)
        out.writeInt(obj.bakedIndices.size)
        for (idx in obj.bakedIndices) {
            out.writeInt(idx)
        }

        // Version 2 fields: 2D Sketch Constraints + Parametric Feature Tree Spec
        out.writeInt(obj.sketchConstraints.size)
        for (c in obj.sketchConstraints) {
            out.writeUTF(c.id)
            out.writeUTF(c.kind.id)
            out.writeInt(c.edgeA)
            out.writeInt(c.edgeB)
            out.writeFloat(c.targetMm)
            out.writeBoolean(c.partnerObjId != null)
            if (c.partnerObjId != null) out.writeUTF(c.partnerObjId)
        }

        val spec = if (depth < MAX_FEATURE_DEPTH) obj.parametricSpec else null
        out.writeBoolean(spec != null)
        if (spec != null) {
            out.writeUTF(spec.featureId)
            out.writeUTF(spec.opKind.id)
            out.writeUTF(spec.operationName)
            out.writeFloat(spec.paramA)
            out.writeFloat(spec.paramB)
            out.writeFloat(spec.paramC)
            out.writeInt(spec.count)
            out.writeUTF(spec.axis)
            out.writeBoolean(spec.suppressed)
            out.writeInt(spec.sourceOperands.size)
            for (operand in spec.sourceOperands) {
                writeObjectBinary(out, operand, depth + 1)
            }
        }
    }

    private fun readObjectBinary(input: DataInputStream, version: Int, depth: Int): CadObjectDescriptor {
        require(depth <= MAX_FEATURE_DEPTH + 1) { "Parametric feature depth limit exceeded" }
        val objId = input.readUTF()
        val name = input.readUTF()
        val kind = CadKind.fromId(input.readUTF())
        val hasParent = input.readBoolean()
        val parentId = if (hasParent) input.readUTF() else null
        val collapsed = input.readBoolean()

        val posX = input.readFloat()
        val posY = input.readFloat()
        val posZ = input.readFloat()
        val rotX = input.readFloat()
        val rotY = input.readFloat()
        val rotZ = input.readFloat()
        val scaleX = input.readFloat()
        val scaleY = input.readFloat()
        val scaleZ = input.readFloat()

        val width = input.readFloat()
        val height = input.readFloat()
        val depthDim = input.readFloat()
        val radius = input.readFloat()
        val extrudeHeight = input.readFloat()
        val filletRadius = input.readFloat()
        val chamferAmount = input.readFloat()
        val revolveAngleDeg = input.readFloat()
        val revolveAxis = input.readUTF()
        val sketchText = input.readUTF()
        val textSizeMm = input.readFloat()
        val lightIntensity = input.readFloat()
        val visible = input.readBoolean()
        val locked = input.readBoolean()
        val colorHex = input.readLong()
        val sketchPlane = SketchPlane.fromId(input.readUTF())

        val customPlaneFrame = if (input.readBoolean()) {
            SketchPlaneFrame(
                originX = input.readFloat(),
                originY = input.readFloat(),
                originZ = input.readFloat(),
                normalX = input.readFloat(),
                normalY = input.readFloat(),
                normalZ = input.readFloat(),
                uX = input.readFloat(),
                uY = input.readFloat(),
                uZ = input.readFloat(),
                vX = input.readFloat(),
                vY = input.readFloat(),
                vZ = input.readFloat(),
                label = input.readUTF(),
            )
        } else null

        val sketchPoints = readFloatList(input)
        val surfacingData = readFloatList(input)
        val holeCount = input.readInt()
        require(holeCount in 0..MAX_HOLE_LOOPS) { "Invalid hole loop count: $holeCount" }
        val holeLoops = List(holeCount) { readFloatList(input) }
        val bakedVertices = readFloatList(input)
        val idxCount = input.readInt()
        require(idxCount in 0..MAX_BAKED_INDICES) { "Invalid baked index count: $idxCount" }
        val bakedIndices = List(idxCount) { input.readInt() }

        val sketchConstraints = if (version >= 2) {
            val cCount = input.readInt()
            require(cCount in 0..512) { "Invalid sketch constraint count: $cCount" }
            buildList(cCount) {
                repeat(cCount) {
                    val cid = input.readUTF()
                    val cKind = SketchConstraintKind.fromId(input.readUTF())
                    val edgeA = input.readInt()
                    val edgeB = input.readInt()
                    val targetMm = input.readFloat()
                    val partner = if (input.readBoolean()) input.readUTF() else null
                    if (cKind != null) {
                        add(SketchConstraint(cid, cKind, edgeA, edgeB, targetMm, partner))
                    }
                }
            }
        } else {
            emptyList()
        }

        val parametricSpec = if (version >= 2 && input.readBoolean()) {
            val fid = input.readUTF()
            val opKind = FeatureOpKind.fromId(input.readUTF())
            val opName = input.readUTF()
            val paramA = input.readFloat()
            val paramB = input.readFloat()
            val paramC = input.readFloat()
            val cnt = input.readInt()
            val ax = input.readUTF()
            val suppressed = input.readBoolean()
            val opCount = input.readInt()
            require(opCount in 0..128) { "Invalid parametric operand count: $opCount" }
            val operands = List(opCount) { readObjectBinary(input, version, depth + 1) }
            opKind?.let {
                ParametricFeatureSpec(
                    featureId = fid,
                    opKind = it,
                    operationName = opName,
                    paramA = paramA,
                    paramB = paramB,
                    paramC = paramC,
                    count = cnt,
                    axis = ax,
                    suppressed = suppressed,
                    sourceOperands = operands,
                )
            }
        } else {
            null
        }

        return CadObjectDescriptor(
            objId = objId,
            name = name,
            kind = kind,
            parentId = parentId,
            collapsed = collapsed,
            posX = posX,
            posY = posY,
            posZ = posZ,
            rotX = rotX,
            rotY = rotY,
            rotZ = rotZ,
            scaleX = scaleX,
            scaleY = scaleY,
            scaleZ = scaleZ,
            width = width,
            height = height,
            depth = depthDim,
            radius = radius,
            extrudeHeight = extrudeHeight,
            filletRadius = filletRadius,
            chamferAmount = chamferAmount,
            revolveAngleDeg = revolveAngleDeg,
            revolveAxis = revolveAxis,
            sketchText = sketchText,
            textSizeMm = textSizeMm,
            lightIntensity = lightIntensity,
            visible = visible,
            locked = locked,
            colorHex = colorHex,
            sketchPlane = sketchPlane,
            customPlaneFrame = customPlaneFrame,
            sketchPoints = sketchPoints,
            surfacingData = surfacingData,
            holeLoops = holeLoops,
            bakedVertices = bakedVertices,
            bakedIndices = bakedIndices,
            sketchConstraints = sketchConstraints,
            parametricSpec = parametricSpec,
        )
    }

    private fun writeFloatList(out: DataOutputStream, values: List<Float>) {
        out.writeInt(values.size)
        for (v in values) {
            out.writeFloat(v)
        }
    }

    private fun readFloatList(input: DataInputStream): List<Float> {
        val count = input.readInt()
        require(count in 0..2_000_000) { "Invalid float array count: $count" }
        return List(count) { input.readFloat() }
    }

    private fun gzipCompress(raw: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream(raw.size / 2 + 32)
        GZIPOutputStream(baos).use { gz -> gz.write(raw) }
        return baos.toByteArray()
    }

    private fun gzipDecompress(compressed: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
            val out = ByteArrayOutputStream(min(compressed.size, 64 * 1024))
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = gz.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_DECOMPRESSED_BYTES) {
                    "Decompressed scene exceeds $MAX_DECOMPRESSED_BYTES bytes."
                }
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}

/**
 * Portable RFC-4648 Base64 codec that works on Android API 24+ and plain JVM tests alike.
 */
internal object PureBase64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(256) { -1 }.apply {
        ALPHABET.forEachIndexed { idx, ch -> this[ch.code] = idx }
        this['='.code] = 0
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val hasB2 = i + 2 < data.size
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(ALPHABET[(triple shr 18) and 0x3F])
            out.append(ALPHABET[(triple shr 12) and 0x3F])
            out.append(if (hasB1) ALPHABET[(triple shr 6) and 0x3F] else '=')
            out.append(if (hasB2) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    fun decode(input: String): ByteArray {
        val clean = input.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        var padding = 0
        if (clean.endsWith("==")) padding = 2 else if (clean.endsWith("=")) padding = 1
        val out = ByteArray((clean.length / 4) * 3 - padding)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = DECODE_TABLE[clean[i].code and 0xFF]
            val c1 = DECODE_TABLE[clean[i + 1].code and 0xFF]
            val c2 = DECODE_TABLE[clean[i + 2].code and 0xFF]
            val c3 = DECODE_TABLE[clean[i + 3].code and 0xFF]
            require(c0 >= 0 && c1 >= 0 && c2 >= 0 && c3 >= 0) { "Invalid Base64 character" }
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < out.size) out[outIdx++] = ((triple shr 16) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = ((triple shr 8) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }
}
