package com.example.cad

import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec

/**
 * Evaluates and manages Formia's non-destructive parametric feature tree nodes stored in [ParametricFeatureSpec].
 * Allows inspecting feature history, editing parameters & recomputing from [ParametricFeatureSpec.sourceOperands],
 * toggling feature suppression, or unpacking source operands back into standalone editable objects.
 */
object ParametricFeatureEvaluator {

    suspend fun recompute(
        target: CadObjectDescriptor,
        updatedSpec: ParametricFeatureSpec,
        kernel: GeometryKernel,
    ): CadObjectDescriptor? {
        if (updatedSpec.suppressed || updatedSpec.sourceOperands.isEmpty()) {
            val rawBase = updatedSpec.sourceOperands.firstOrNull() ?: return target.copy(parametricSpec = updatedSpec)
            val baseMesh = MeshBuilder.buildMesh(rawBase)
            val packed = IndustrialModifiers.linearPattern(
                mesh = baseMesh,
                axis = "X",
                count = 1,
                spacingUnits = 0f,
                resultId = target.objId,
                resultName = target.name,
                colorHex = target.colorHex,
            ) ?: return null
            return packed.copy(
                parentId = target.parentId,
                visible = target.visible,
                locked = target.locked,
                parametricSpec = updatedSpec,
            )
        }

        val operands = updatedSpec.sourceOperands
        val rebuilt: CadObjectDescriptor? = when (updatedSpec.opKind) {
            FeatureOpKind.BOOLEAN -> {
                if (operands.size < 2) null
                else {
                    val op = BooleanOperation.entries.firstOrNull { it.name == updatedSpec.operationName }
                        ?: BooleanOperation.DIFFERENCE
                    val meshA = MeshBuilder.buildMesh(operands[0])
                    var accDesc: CadObjectDescriptor? = null
                    for (i in 1 until operands.size) {
                        val curMesh = accDesc?.let { MeshBuilder.buildMesh(it) } ?: meshA
                        val meshB = MeshBuilder.buildMesh(operands[i])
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
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val wallUnits = CadUnits.fromMm(updatedSpec.paramA.coerceIn(0.5f, 40f))
                kernel.hollowShellOperation(
                    mesh = baseMesh,
                    wallThicknessUnits = wallUnits,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.MIRROR -> {
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val offsetUnits = CadUnits.fromMm(updatedSpec.paramA)
                val keepOrig = updatedSpec.paramB >= 0.5f
                IndustrialModifiers.mirror(
                    mesh = baseMesh,
                    axis = updatedSpec.axis,
                    planeOffsetUnits = offsetUnits,
                    keepOriginal = keepOrig,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PATTERN_LINEAR -> {
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val spacingUnits = CadUnits.fromMm(updatedSpec.paramA.coerceIn(1f, 300f))
                IndustrialModifiers.linearPattern(
                    mesh = baseMesh,
                    axis = updatedSpec.axis,
                    count = updatedSpec.count.coerceIn(2, 16),
                    spacingUnits = spacingUnits,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PATTERN_CIRCULAR -> {
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val angleDeg = updatedSpec.paramA.coerceIn(15f, 360f)
                IndustrialModifiers.circularPattern(
                    mesh = baseMesh,
                    axis = updatedSpec.axis,
                    count = updatedSpec.count.coerceIn(2, 20),
                    totalAngleDeg = angleDeg,
                    resultId = target.objId,
                    resultName = target.name,
                    colorHex = target.colorHex,
                )
            }

            FeatureOpKind.PLANAR_SPLIT -> {
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val normal = when (updatedSpec.axis.uppercase()) {
                    "X" -> Vec3.UNIT_X
                    "Z" -> Vec3.UNIT_Z
                    else -> Vec3.UNIT_Y
                }
                val offsetUnits = CadUnits.fromMm(updatedSpec.paramA)
                val halves = kernel.planarSplitOperation(
                    mesh = baseMesh,
                    normal = normal,
                    offsetUnits = offsetUnits,
                    resultIdPos = target.objId,
                    resultIdNeg = "${target.objId}_neg",
                    baseName = target.name.removeSuffix(" (+)").removeSuffix(" (-)"),
                    colorHex = target.colorHex,
                )
                if (updatedSpec.operationName == "NEG") halves?.second else halves?.first
            }

            FeatureOpKind.SMOOTH_REFINE -> {
                val baseMesh = MeshBuilder.buildMesh(operands.first())
                val sub = updatedSpec.count.coerceIn(1, 3)
                val creaseDeg = updatedSpec.paramA.coerceIn(15f, 89f)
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
                val meshes = operands.map { MeshBuilder.buildMesh(it) }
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
            parametricSpec = updatedSpec,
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
