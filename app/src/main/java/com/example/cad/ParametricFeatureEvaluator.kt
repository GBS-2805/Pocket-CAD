package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec

/**
 * Evaluates and manages Formia's parametric feature tree nodes stored in [ParametricFeatureSpec].
 * Recursively evaluates nested [ParametricFeatureSpec.sourceOperands] bottom-up from root
 * parametric primitives/sketches before executing parent Booleans or modifiers, rather than
 * trusting stale pre-baked child meshes.
 */
object ParametricFeatureEvaluator {
    private const val MAX_FEATURE_DEPTH = 8

    suspend fun recomputeWithOutcome(
        target: CadObjectDescriptor,
        updatedSpec: ParametricFeatureSpec,
        kernel: GeometryKernel,
    ): KernelOpOutcome<CadObjectDescriptor> {
        return try {
            val rebuilt = recomputeInternal(target, updatedSpec, kernel, depth = 0)
            if (rebuilt != null) {
                KernelOpOutcome.Success(rebuilt)
            } else {
                KernelOpOutcome.Failure("Failed to recompute ${updatedSpec.opKind.label}: operation produced empty geometry")
            }
        } catch (limit: KernelLimitException) {
            KernelOpOutcome.Failure(limit.message ?: "${updatedSpec.opKind.label} exceeded geometry limit")
        }
    }

    suspend fun recompute(
        target: CadObjectDescriptor,
        updatedSpec: ParametricFeatureSpec,
        kernel: GeometryKernel,
    ): CadObjectDescriptor? = recomputeInternal(target, updatedSpec, kernel, depth = 0)

    private suspend fun resolveOperand(
        operand: CadObjectDescriptor,
        kernel: GeometryKernel,
        depth: Int,
    ): CadObjectDescriptor? {
        val childSpec = operand.parametricSpec
        if (childSpec == null || depth >= MAX_FEATURE_DEPTH) {
            return operand
        }
        return recomputeInternal(operand, childSpec, kernel, depth + 1)
    }

    private suspend fun recomputeInternal(
        target: CadObjectDescriptor,
        updatedSpec: ParametricFeatureSpec,
        kernel: GeometryKernel,
        depth: Int,
    ): CadObjectDescriptor? {
        if (updatedSpec.sourceOperands.isEmpty()) {
            return target.copy(parametricSpec = updatedSpec)
        }

        if (updatedSpec.suppressed) {
            val resolvedFirst = resolveOperand(updatedSpec.sourceOperands.first(), kernel, depth)
                ?: return null
            val finalOperands = listOf(resolvedFirst) + updatedSpec.sourceOperands.drop(1)
            val finalSpec = updatedSpec.copy(sourceOperands = finalOperands)
            // Keep parametric primitive/sketch kind unbaked when suppressed instead of baking a dummy mesh.
            return resolvedFirst.copy(
                objId = target.objId,
                name = target.name,
                parentId = target.parentId,
                visible = target.visible,
                locked = target.locked,
                colorHex = target.colorHex,
                parametricSpec = finalSpec,
            )
        }

        val resolvedOperands = ArrayList<CadObjectDescriptor>(updatedSpec.sourceOperands.size)
        for (op in updatedSpec.sourceOperands) {
            val evaluated = resolveOperand(op, kernel, depth) ?: return null
            resolvedOperands.add(evaluated)
        }
        val finalSpec = updatedSpec.copy(sourceOperands = resolvedOperands)

        val rebuilt: CadObjectDescriptor? = when (finalSpec.opKind) {
            FeatureOpKind.BOOLEAN -> {
                if (resolvedOperands.size < 2) null
                else {
                    val op = BooleanOperation.entries.firstOrNull { it.name == finalSpec.operationName }
                        ?: BooleanOperation.DIFFERENCE
                    val meshA = MeshBuilder.buildMesh(resolvedOperands[0])
                    var accDesc: CadObjectDescriptor? = null
                    for (i in 1 until resolvedOperands.size) {
                        val curMesh = accDesc?.let { MeshBuilder.buildMesh(it) } ?: meshA
                        val meshB = MeshBuilder.buildMesh(resolvedOperands[i])
                        accDesc = kernel.booleanOperation(
                            meshA = curMesh,
                            meshB = meshB,
                            operation = op,
                            resultId = target.objId,
                            resultName = target.name,
                            colorHex = target.colorHex,
                        )
                        if (accDesc == null) break
                    }
                    accDesc
                }
            }

            FeatureOpKind.SHELL -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val wallUnits = CadUnits.fromMm(finalSpec.paramA.coerceIn(0.5f, 40f))
                kernel.hollowShellOperation(
                    mesh = baseMesh,
                    wallThicknessUnits = wallUnits,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.MIRROR -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val offsetUnits = CadUnits.fromMm(finalSpec.paramA)
                val keepOrig = finalSpec.paramB >= 0.5f
                IndustrialModifiers.mirror(
                    mesh = baseMesh,
                    axis = finalSpec.axis,
                    planeOffsetUnits = offsetUnits,
                    keepOriginal = keepOrig,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PATTERN_LINEAR -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val spacingUnits = CadUnits.fromMm(finalSpec.paramA.coerceIn(1f, 300f))
                IndustrialModifiers.linearPattern(
                    mesh = baseMesh,
                    axis = finalSpec.axis,
                    count = finalSpec.count.coerceIn(2, 16),
                    spacingUnits = spacingUnits,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PATTERN_CIRCULAR -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val angleDeg = finalSpec.paramA.coerceIn(15f, 360f)
                IndustrialModifiers.circularPattern(
                    mesh = baseMesh,
                    axis = finalSpec.axis,
                    count = finalSpec.count.coerceIn(2, 20),
                    totalAngleDeg = angleDeg,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PLANAR_SPLIT -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val normal = when (finalSpec.axis.uppercase()) {
                    "X" -> Vec3.UNIT_X
                    "Z" -> Vec3.UNIT_Z
                    else -> Vec3.UNIT_Y
                }
                val offsetUnits = CadUnits.fromMm(finalSpec.paramA)
                val halves = kernel.planarSplitOperation(
                    mesh = baseMesh,
                    normal = normal,
                    offsetUnits = offsetUnits,
                    resultIdPos = target.objId,
                    resultIdNeg = "${target.objId}_neg",
                    baseName = target.name.removeSuffix(" (+)").removeSuffix(" (-)"),
                    colorHex = target.colorHex,
                )
                if (finalSpec.operationName == "NEG") halves?.second else halves?.first
            }

            FeatureOpKind.SMOOTH_REFINE -> {
                val baseMesh = MeshBuilder.buildMesh(resolvedOperands.first())
                val sub = finalSpec.count.coerceIn(1, 2)
                val creaseDeg = finalSpec.paramA.coerceIn(15f, 89f)
                kernel.smoothRefineOperation(
                    mesh = baseMesh,
                    subdivisions = sub,
                    creaseAngleDeg = creaseDeg,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.CONVEX_HULL -> {
                val meshes = resolvedOperands.map { MeshBuilder.buildMesh(it) }
                kernel.convexHullOperation(
                    meshes = meshes,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }
        }

        return rebuilt?.copy(
            parentId = target.parentId,
            visible = target.visible,
            locked = target.locked,
            parametricSpec = finalSpec,
        )
    }

    fun unpackSourceOperands(target: CadObjectDescriptor): List<CadObjectDescriptor> {
        val spec = target.parametricSpec ?: return emptyList()
        return spec.sourceOperands.map { op ->
            op.copy(
                visible = true,
                parentId = target.parentId ?: op.parentId,
            )
        }
    }
}

