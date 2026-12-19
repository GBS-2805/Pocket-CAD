package com.example.cad

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.Color
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.MatcapCategory
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.tan

/**
 * Hardware-accelerated OpenGL ES 3.0 CAD viewport renderer.
 *
 * Uses exact view & projection matrices synchronized 1:1 with [CadCamera.project],
 * evaluates Formia's 13 procedural Matcap shaders in GLSL ES 3.00, supports hardware depth buffering,
 * analytical Section Cut plane discarding, X-Ray Fresnel blending, scene lights,
 * and crisp dihedral (> 30 deg) crease edges rendered with polygon offset.
 */
class CadGlRenderer(
    private val onShaderError: (String) -> Unit = {},
) : GLSurfaceView.Renderer {

    data class SceneSnapshot(
        val camera: CadCamera = CadCamera(),
        val objects: List<CadObjectDescriptor> = emptyList(),
        val meshes: Map<String, CadMesh> = emptyMap(),
        val selectedIds: List<String> = emptyList(),
        val shadingMode: ShadingMode = ShadingMode.MATCAP,
        val matcapPreset: MatcapPreset = MatcapPreset.TITANIUM,
        val sectionEnabled: Boolean = false,
        val sectionAxis: SectionAxis = SectionAxis.Y,
        val sectionOffsetUnits: Float = 0.8f,
        val isDarkStudio: Boolean = false,
        val isWideStudio: Boolean = false,
    )

    private data class CachedObjectBuffers(
        val meshRef: CadMesh,
        val triVertexCount: Int,
        val triVboId: Int,
        val edgeVertexCount: Int,
        val edgeVboId: Int,
    )

    @Volatile
    private var latestSnapshot: SceneSnapshot = SceneSnapshot()

    private val meshBufferCache = HashMap<String, CachedObjectBuffers>()

    private var solidProgram = 0
    private var lineProgram = 0

    // Solid uniform locations
    private var sMvpLoc = -1
    private var sModelViewLoc = -1
    private var sBaseColorLoc = -1
    private var sSelectColorLoc = -1
    private var sSelectWeightLoc = -1
    private var sShadingModeLoc = -1
    private var sMatcapCatLoc = -1
    private var sShadowColLoc = -1
    private var sMidColLoc = -1
    private var sHighlightColLoc = -1
    private var sRimColLoc = -1
    private var sSpecColLoc = -1
    private var sMatcapParamsLoc = -1
    private var sMatcapExtraLoc = -1
    private var sSectionEnabledLoc = -1
    private var sSectionPlaneLoc = -1
    private var sLightCountLoc = -1
    private var sLightPosLoc = -1
    private var sLightColLoc = -1

    // Line uniform locations
    private var lMvpLoc = -1
    private var lColorLoc = -1
    private var lSectionEnabledLoc = -1
    private var lSectionPlaneLoc = -1

    private var viewportWidth = 1
    private var viewportHeight = 1

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var reportedShaderError: String? = null

    fun updateScene(snapshot: SceneSnapshot) {
        latestSnapshot = snapshot
    }

    private fun reportGlError(message: String) {
        if (reportedShaderError != null) return
        reportedShaderError = message
        mainHandler.post { onShaderError(message) }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        reportedShaderError = null
        // Old VBO handles belong to the destroyed EGL context; reset cleanly before allocating new ones.
        meshBufferCache.clear()
        GLES30.glClearColor(0.847f, 0.859f, 0.851f, 1.0f) // #D8DBD9 Light Frost canvas
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        solidProgram = linkProgram("Solid", SOLID_VERTEX_SHADER, SOLID_FRAGMENT_SHADER)
        lineProgram = linkProgram("Line", LINE_VERTEX_SHADER, LINE_FRAGMENT_SHADER)
        if (solidProgram == 0 || lineProgram == 0) return

        sMvpLoc = GLES30.glGetUniformLocation(solidProgram, "uMVP")
        sModelViewLoc = GLES30.glGetUniformLocation(solidProgram, "uView")
        sBaseColorLoc = GLES30.glGetUniformLocation(solidProgram, "uBaseColor")
        sSelectColorLoc = GLES30.glGetUniformLocation(solidProgram, "uSelectColor")
        sSelectWeightLoc = GLES30.glGetUniformLocation(solidProgram, "uSelectWeight")
        sShadingModeLoc = GLES30.glGetUniformLocation(solidProgram, "uShadingMode")
        sMatcapCatLoc = GLES30.glGetUniformLocation(solidProgram, "uMatcapCategory")
        sShadowColLoc = GLES30.glGetUniformLocation(solidProgram, "uShadowColor")
        sMidColLoc = GLES30.glGetUniformLocation(solidProgram, "uMidColor")
        sHighlightColLoc = GLES30.glGetUniformLocation(solidProgram, "uHighlightColor")
        sRimColLoc = GLES30.glGetUniformLocation(solidProgram, "uRimColor")
        sSpecColLoc = GLES30.glGetUniformLocation(solidProgram, "uSpecularColor")
        sMatcapParamsLoc = GLES30.glGetUniformLocation(solidProgram, "uMatcapParams")
        sMatcapExtraLoc = GLES30.glGetUniformLocation(solidProgram, "uMatcapExtra")
        sSectionEnabledLoc = GLES30.glGetUniformLocation(solidProgram, "uSectionEnabled")
        sSectionPlaneLoc = GLES30.glGetUniformLocation(solidProgram, "uSectionPlane")
        sLightCountLoc = GLES30.glGetUniformLocation(solidProgram, "uLightCount")
        sLightPosLoc = GLES30.glGetUniformLocation(solidProgram, "uLightPos")
        sLightColLoc = GLES30.glGetUniformLocation(solidProgram, "uLightColor")

        lMvpLoc = GLES30.glGetUniformLocation(lineProgram, "uMVP")
        lColorLoc = GLES30.glGetUniformLocation(lineProgram, "uLineColor")
        lSectionEnabledLoc = GLES30.glGetUniformLocation(lineProgram, "uSectionEnabled")
        lSectionPlaneLoc = GLES30.glGetUniformLocation(lineProgram, "uSectionPlane")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = max(1, width)
        viewportHeight = max(1, height)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val snap = latestSnapshot
        if (snap.isDarkStudio) {
            if (snap.isWideStudio) {
                GLES30.glClearColor(0.106f, 0.133f, 0.161f, 1.0f) // #1B2229 Slate wide studio
            } else {
                GLES30.glClearColor(0.055f, 0.067f, 0.082f, 1.0f) // #0E1115 Dark Obsidian studio
            }
        } else {
            GLES30.glClearColor(0.847f, 0.859f, 0.851f, 1.0f) // #D8DBD9 Light Frost studio
        }
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        if (solidProgram == 0 || lineProgram == 0) return

        buildViewAndProjectionMatrices(snap.camera, viewportWidth.toFloat(), viewportHeight.toFloat())
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val byId = snap.objects.associateBy { it.objId }
        val selectedSet = snap.selectedIds.toSet()
        val cutterSet = if (snap.selectedIds.size >= 2) snap.selectedIds.drop(1).toSet() else emptySet()
        val activeLights = snap.objects.filter {
            it.kind == CadKind.LIGHT && SceneHierarchy.isEffectivelyVisible(it, byId)
        }
        val hasAnyLightInScene = snap.objects.any { it.kind == CadKind.LIGHT }

        // Prune removed objects from GPU VBO cache and release their buffers
        val activeIds = snap.objects.mapTo(HashSet(snap.objects.size)) { it.objId }
        val cacheIter = meshBufferCache.entries.iterator()
        while (cacheIter.hasNext()) {
            val entry = cacheIter.next()
            if (entry.key !in activeIds) {
                releaseBuffers(entry.value)
                cacheIter.remove()
            }
        }

        val sectionN = snap.sectionAxis.normal
        val secEnabledInt = if (snap.sectionEnabled) 1 else 0

        // 1. Solid pass (unless WIREFRAME)
        if (snap.shadingMode != ShadingMode.WIREFRAME) {
            GLES30.glUseProgram(solidProgram)
            GLES30.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(sModelViewLoc, 1, false, viewMatrix, 0)
            GLES30.glUniform1i(sSectionEnabledLoc, secEnabledInt)
            GLES30.glUniform4f(sSectionPlaneLoc, sectionN.x, sectionN.y, sectionN.z, -snap.sectionOffsetUnits)

            val modeInt = when (snap.shadingMode) {
                ShadingMode.MATCAP -> 0
                ShadingMode.SHADED -> 1
                ShadingMode.XRAY -> 2
                ShadingMode.WIREFRAME -> 3
            }
            GLES30.glUniform1i(sShadingModeLoc, modeInt)

            val profile = CadMatcapShader.profileFor(snap.matcapPreset)
            val catInt = when (snap.matcapPreset.category) {
                MatcapCategory.METALLIC -> 0
                MatcapCategory.CLAY -> 1
                MatcapCategory.RUBBER -> 2
                MatcapCategory.CERAMIC -> 3
            }
            GLES30.glUniform1i(sMatcapCatLoc, catInt)
            GLES30.glUniform3f(sShadowColLoc, profile.shadowColor.red, profile.shadowColor.green, profile.shadowColor.blue)
            GLES30.glUniform3f(sMidColLoc, profile.midColor.red, profile.midColor.green, profile.midColor.blue)
            GLES30.glUniform3f(sHighlightColLoc, profile.highlightColor.red, profile.highlightColor.green, profile.highlightColor.blue)
            GLES30.glUniform3f(sRimColLoc, profile.rimColor.red, profile.rimColor.green, profile.rimColor.blue)
            GLES30.glUniform3f(sSpecColLoc, profile.specularColor.red, profile.specularColor.green, profile.specularColor.blue)
            GLES30.glUniform4f(
                sMatcapParamsLoc,
                profile.specPower,
                profile.specIntensity,
                profile.rimPower,
                profile.rimIntensity,
            )
            GLES30.glUniform4f(
                sMatcapExtraLoc,
                profile.horizonBandStrength,
                profile.baseColorTintWeight,
                profile.wrapDiffuse,
                if (hasAnyLightInScene) 1f else 0f,
            )

            // Upload up to 4 scene lights
            val lightPosArr = FloatArray(16)
            val lightColArr = FloatArray(16)
            val lightCount = minOf(4, activeLights.size)
            for (i in 0 until lightCount) {
                val l = activeLights[i]
                val lc = Color(l.colorHex)
                lightPosArr[i * 4] = l.posX
                lightPosArr[i * 4 + 1] = l.posY
                lightPosArr[i * 4 + 2] = l.posZ
                lightPosArr[i * 4 + 3] = l.lightIntensity.coerceIn(0.1f, 3f)
                lightColArr[i * 4] = lc.red
                lightColArr[i * 4 + 1] = lc.green
                lightColArr[i * 4 + 2] = lc.blue
                lightColArr[i * 4 + 3] = 1f
            }
            GLES30.glUniform1i(sLightCountLoc, lightCount)
            GLES30.glUniform4fv(sLightPosLoc, 4, lightPosArr, 0)
            GLES30.glUniform4fv(sLightColLoc, 4, lightColArr, 0)

            if (snap.shadingMode == ShadingMode.XRAY) {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glDepthMask(false)
            } else {
                GLES30.glDisable(GLES30.GL_BLEND)
                GLES30.glDepthMask(true)
                GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
                GLES30.glPolygonOffset(1.0f, 1.5f)
            }

            for (obj in snap.objects) {
                if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
                val mesh = snap.meshes[obj.objId] ?: continue
                if (mesh.triangles.isEmpty()) continue
                val cached = getOrBuildBuffers(obj.objId, mesh)
                if (cached.triVboId == 0 || cached.triVertexCount <= 0) continue

                val baseCol = Color(obj.colorHex)
                val isSelected = obj.objId in selectedSet
                val isCutter = obj.objId in cutterSet
                GLES30.glUniform3f(sBaseColorLoc, baseCol.red, baseCol.green, baseCol.blue)
                if (isCutter) {
                    GLES30.glUniform3f(sSelectColorLoc, 1.0f, 0.541f, 0.439f) // Soft Coral #FF8A70
                    GLES30.glUniform1f(sSelectWeightLoc, 0.24f)
                } else if (isSelected) {
                    GLES30.glUniform3f(sSelectColorLoc, 0.961f, 0.914f, 0.376f) // Selection Yellow #F5E960
                    GLES30.glUniform1f(sSelectWeightLoc, if (snap.isDarkStudio) 0.14f else 0.12f)
                } else {
                    GLES30.glUniform3f(sSelectColorLoc, 0f, 0f, 0f)
                    GLES30.glUniform1f(sSelectWeightLoc, 0f)
                }

                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cached.triVboId)
                GLES30.glEnableVertexAttribArray(0)
                GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
                GLES30.glEnableVertexAttribArray(1)
                GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)

                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cached.triVertexCount)

                GLES30.glDisableVertexAttribArray(0)
                GLES30.glDisableVertexAttribArray(1)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            }

            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 2. Crisp Crease Edges / Wireframe pass
        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(lMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(lSectionEnabledLoc, secEnabledInt)
        GLES30.glUniform4f(lSectionPlaneLoc, sectionN.x, sectionN.y, sectionN.z, -snap.sectionOffsetUnits)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        for (obj in snap.objects) {
            if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = snap.meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue // 2D sketches drawn in crisp vector HUD overlay
            val cached = getOrBuildBuffers(obj.objId, mesh)
            if (cached.edgeVboId == 0 || cached.edgeVertexCount <= 0) continue

            val isSelected = obj.objId in selectedSet
            val isCutter = obj.objId in cutterSet
            val baseCol = Color(obj.colorHex)

            val dark = snap.isDarkStudio
            when {
                isCutter -> {
                    GLES30.glLineWidth(3.4f)
                    GLES30.glUniform4f(lColorLoc, 1.0f, 0.541f, 0.439f, 0.98f)
                }
                isSelected -> {
                    GLES30.glLineWidth(3.4f)
                    GLES30.glUniform4f(lColorLoc, 0.961f, 0.914f, 0.376f, 0.98f) // Luminous Rhino yellow
                }
                snap.shadingMode == ShadingMode.WIREFRAME -> {
                    GLES30.glLineWidth(2.2f)
                    if (dark) {
                        GLES30.glUniform4f(lColorLoc, 0.88f, 0.93f, 0.98f, 0.88f)
                    } else {
                        GLES30.glUniform4f(lColorLoc, 0.09f, 0.11f, 0.13f, 0.88f)
                    }
                }
                snap.shadingMode == ShadingMode.XRAY -> {
                    GLES30.glLineWidth(1.8f)
                    if (dark) {
                        GLES30.glUniform4f(lColorLoc, 0.35f, 0.78f, 0.96f, 0.68f)
                    } else {
                        GLES30.glUniform4f(lColorLoc, 0.07f, 0.51f, 0.64f, 0.62f)
                    }
                }
                snap.shadingMode == ShadingMode.SHADED -> {
                    GLES30.glLineWidth(2.3f)
                    if (dark) {
                        GLES30.glUniform4f(lColorLoc, 0.84f, 0.90f, 0.96f, 0.72f)
                    } else {
                        GLES30.glUniform4f(lColorLoc, 0.09f, 0.11f, 0.13f, 0.82f)
                    }
                }
                else -> {
                    GLES30.glLineWidth(1.9f)
                    if (dark) {
                        GLES30.glUniform4f(lColorLoc, 0.84f, 0.90f, 0.96f, 0.42f)
                    } else {
                        GLES30.glUniform4f(lColorLoc, 0.09f, 0.11f, 0.13f, 0.48f)
                    }
                }
            }

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cached.edgeVboId)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
            GLES30.glDrawArrays(GLES30.GL_LINES, 0, cached.edgeVertexCount)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * Exact match with [CadCamera.project]:
     * View matrix converts world coordinates directly into CadCamera's (right, up, -forward) basis.
     */
    private fun buildViewAndProjectionMatrices(camera: CadCamera, w: Float, h: Float) {
        val (right, up, forward) = camera.basis()
        val eye = camera.eyePosition()

        // Column-major view matrix M where M * p = [dot(right, p-eye), dot(up, p-eye), -dot(forward, p-eye), 1]
        viewMatrix[0] = right.x; viewMatrix[4] = right.y; viewMatrix[8] = right.z; viewMatrix[12] = -right.dot(eye)
        viewMatrix[1] = up.x; viewMatrix[5] = up.y; viewMatrix[9] = up.z; viewMatrix[13] = -up.dot(eye)
        viewMatrix[2] = -forward.x; viewMatrix[6] = -forward.y; viewMatrix[10] = -forward.z; viewMatrix[14] = forward.dot(eye)
        viewMatrix[3] = 0f; viewMatrix[7] = 0f; viewMatrix[11] = 0f; viewMatrix[15] = 1f

        val aspect = (w / h).coerceAtLeast(0.05f)
        val farClip = max(250f, camera.distance * 8f)
        if (camera.orthographic) {
            val orthoHalfH = max(0.8f, camera.distance * 0.42f)
            val orthoHalfW = orthoHalfH * aspect
            Matrix.orthoM(projMatrix, 0, -orthoHalfW, orthoHalfW, -orthoHalfH, orthoHalfH, -farClip, farClip)
        } else {
            val near = max(0.08f, camera.distance * 0.004f).coerceAtMost(0.5f)
            val halfTan = tan((camera.fovDeg * 0.5f) * (PI.toFloat() / 180f))
            val top = near * halfTan
            val rightFrustum = top * aspect
            Matrix.frustumM(projMatrix, 0, -rightFrustum, rightFrustum, -top, top, near, farClip)
        }
    }

    private fun getOrBuildBuffers(objId: String, mesh: CadMesh): CachedObjectBuffers {
        val existing = meshBufferCache[objId]
        if (existing != null && existing.meshRef === mesh) {
            return existing
        }
        if (existing != null) {
            releaseBuffers(existing)
        }

        val triCount = mesh.triangles.size
        val triVertCount = triCount * 3
        val triVboId = if (triCount > 0) {
            val buf = ByteBuffer.allocateDirect(triVertCount * 6 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (tri in mesh.triangles) {
                val n = tri.normal
                buf.put(tri.v0.x); buf.put(tri.v0.y); buf.put(tri.v0.z)
                buf.put(n.x); buf.put(n.y); buf.put(n.z)
                buf.put(tri.v1.x); buf.put(tri.v1.y); buf.put(tri.v1.z)
                buf.put(n.x); buf.put(n.y); buf.put(n.z)
                buf.put(tri.v2.x); buf.put(tri.v2.y); buf.put(tri.v2.z)
                buf.put(n.x); buf.put(n.y); buf.put(n.z)
            }
            buf.position(0)
            uploadStaticFloatVbo(buf)
        } else {
            0
        }

        val edgeVertCount = mesh.edges.size * 2
        val edgeVboId = if (mesh.edges.isNotEmpty()) {
            val buf = ByteBuffer.allocateDirect(edgeVertCount * 3 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (e in mesh.edges) {
                buf.put(e.a.x); buf.put(e.a.y); buf.put(e.a.z)
                buf.put(e.b.x); buf.put(e.b.y); buf.put(e.b.z)
            }
            buf.position(0)
            uploadStaticFloatVbo(buf)
        } else {
            0
        }

        return CachedObjectBuffers(
            meshRef = mesh,
            triVertexCount = triVertCount,
            triVboId = triVboId,
            edgeVertexCount = edgeVertCount,
            edgeVboId = edgeVboId,
        ).also { meshBufferCache[objId] = it }
    }

    private fun uploadStaticFloatVbo(buf: FloatBuffer): Int {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        val id = ids[0]
        if (id == 0) return 0
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            buf.capacity() * 4,
            buf,
            GLES30.GL_STATIC_DRAW,
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return id
    }

    private fun releaseBuffers(cached: CachedObjectBuffers) {
        val ids = IntArray(2)
        var count = 0
        if (cached.triVboId != 0) ids[count++] = cached.triVboId
        if (cached.edgeVboId != 0) ids[count++] = cached.edgeVboId
        if (count > 0) {
            GLES30.glDeleteBuffers(count, ids, 0)
        }
    }

    private fun linkProgram(label: String, vertSrc: String, fragSrc: String): Int {
        val vShader = compileShader("$label vertex", GLES30.GL_VERTEX_SHADER, vertSrc)
        val fShader = compileShader("$label fragment", GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vShader == 0 || fShader == 0) {
            if (vShader != 0) GLES30.glDeleteShader(vShader)
            if (fShader != 0) GLES30.glDeleteShader(fShader)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        if (prog == 0) {
            GLES30.glDeleteShader(vShader)
            GLES30.glDeleteShader(fShader)
            reportGlError("$label GL program creation failed (OpenGL ES 3.0 required)")
            return 0
        }
        GLES30.glAttachShader(prog, vShader)
        GLES30.glAttachShader(prog, fShader)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetProgramInfoLog(prog).orEmpty().trim()
            GLES30.glDeleteProgram(prog)
            reportGlError("$label GL program link failed${if (log.isNotEmpty()) ": $log" else ""}")
            return 0
        }
        return prog
    }

    private fun compileShader(label: String, type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            reportGlError("$label shader creation failed (OpenGL ES 3.0 unavailable)")
            return 0
        }
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetShaderInfoLog(shader).orEmpty().trim()
            GLES30.glDeleteShader(shader)
            reportGlError("$label shader compile failed${if (log.isNotEmpty()) ": $log" else ""}")
            return 0
        }
        return shader
    }

    private companion object {
        const val SOLID_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;

uniform mat4 uMVP;
uniform mat4 uView;

out vec3 vWorldPos;
out vec3 vWorldNormal;
out vec3 vViewNormal;

void main() {
    vWorldPos = aPosition;
    vWorldNormal = normalize(aNormal);
    vViewNormal = normalize((uView * vec4(aNormal, 0.0)).xyz);
    gl_Position = uMVP * vec4(aPosition, 1.0);
}
"""

        const val SOLID_FRAGMENT_SHADER = """#version 300 es
precision mediump float;

in vec3 vWorldPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;

uniform vec3 uBaseColor;
uniform vec3 uSelectColor;
uniform float uSelectWeight;
uniform int uShadingMode;
uniform int uMatcapCategory;
uniform vec3 uShadowColor;
uniform vec3 uMidColor;
uniform vec3 uHighlightColor;
uniform vec3 uRimColor;
uniform vec3 uSpecularColor;
uniform vec4 uMatcapParams; // x=specPower, y=specIntensity, z=rimPower, w=rimIntensity
uniform vec4 uMatcapExtra;  // x=horizonBand, y=baseTintWeight, z=wrapDiffuse, w=hasAnyLight
uniform int uSectionEnabled;
uniform vec4 uSectionPlane; // xyz=normal, w=-offset
uniform int uLightCount;
uniform vec4 uLightPos[4];  // xyz=pos, w=intensity
uniform vec4 uLightColor[4];

out vec4 fragColor;

void main() {
    if (uSectionEnabled == 1) {
        if (dot(vWorldPos, uSectionPlane.xyz) + uSectionPlane.w > 0.002) {
            discard;
        }
    }

    vec3 N = normalize(vWorldNormal);
    if (!gl_FrontFacing) N = -N;
    vec3 Vn = normalize(vViewNormal);
    if (!gl_FrontFacing) Vn = -Vn;

    float cnx = clamp(Vn.x, -1.0, 1.0);
    float cny = clamp(Vn.y, -1.0, 1.0);
    float cnz = clamp(abs(Vn.z), 0.0, 1.0);

    // X-Ray mode
    if (uShadingMode == 2) {
        float rim = clamp(1.0 - cnz, 0.0, 1.0);
        vec3 tint = (uSelectWeight > 0.01) ? uSelectColor : uBaseColor;
        fragColor = vec4(tint, 0.16 + rim * 0.24);
        return;
    }

    // Shaded physical CAD lighting mode
    if (uShadingMode == 1) {
        vec3 accum = 0.22 * uBaseColor;
        vec3 viewForward = vec3(0.0, 0.0, -1.0);
        if (uLightCount > 0) {
            for (int i = 0; i < 4; i++) {
                if (i >= uLightCount) break;
                vec3 toL = uLightPos[i].xyz - vWorldPos;
                float dist = max(0.4, length(toL));
                vec3 lDir = toL / dist;
                float atten = (1.0 / (1.0 + 0.018 * dist * dist)) * uLightPos[i].w;
                float diff = max(0.0, dot(N, lDir)) * 0.72 * atten;
                vec3 hVec = normalize(lDir - viewForward);
                float spec = pow(max(0.0, dot(N, hVec)), 24.0) * 0.38 * atten;
                accum += uBaseColor * diff * uLightColor[i].rgb + spec * uLightColor[i].rgb;
            }
        } else if (uMatcapExtra.w < 0.5) {
            vec3 keyLight = normalize(vec3(0.45, 0.78, 0.43));
            vec3 fillLight = normalize(vec3(-0.6, 0.25, -0.5));
            float key = max(0.0, dot(N, keyLight));
            float fill = max(0.0, dot(N, fillLight)) * 0.32;
            vec3 hVec = normalize(keyLight - viewForward);
            float spec = pow(max(0.0, dot(N, hVec)), 22.0) * 0.35;
            float brightness = clamp(0.24 + key * 0.62 + fill, 0.16, 1.05);
            accum = uBaseColor * brightness + vec3(spec);
        }
        vec3 lit = clamp(accum, 0.0, 1.0);
        if (uSelectWeight > 0.01) {
            lit = mix(lit, uSelectColor, uSelectWeight);
        }
        fragColor = vec4(lit, 1.0);
        return;
    }

    // Matcap shader parity with CadMatcapShader.evaluate(...)
    vec3 tintedMid = mix(uMidColor, uBaseColor, uMatcapExtra.y);
    float keyDot = clamp(cnx * -0.44 + cny * 0.66 + cnz * 0.61, -1.0, 1.0);
    float fillDot = clamp(cnx * 0.62 + cny * 0.24 + cnz * 0.45, -1.0, 1.0);
    float wrapD = uMatcapExtra.z;

    float diffuseFactor = 0.5;
    if (uMatcapCategory == 0) {
        float verticalBand = clamp((cny + 1.0) * 0.5, 0.0, 1.0);
        float glintBase = clamp(1.0 - abs(cny - 0.14) * 3.8, 0.0, 1.0);
        float horizonGlint = pow(glintBase, 2.1) * uMatcapExtra.x;
        float studioKey = clamp((keyDot + wrapD) / (1.0 + wrapD), 0.0, 1.0);
        diffuseFactor = clamp(verticalBand * 0.42 + studioKey * 0.44 + horizonGlint * 0.55, 0.0, 1.0);
    } else if (uMatcapCategory == 1) {
        float keyWrap = clamp((keyDot + wrapD) / (1.0 + wrapD), 0.0, 1.0);
        float fillWrap = clamp((fillDot + 0.5) / 1.5, 0.0, 1.0);
        diffuseFactor = clamp(keyWrap * 0.78 + fillWrap * 0.22, 0.0, 1.0);
    } else if (uMatcapCategory == 2) {
        float keyWrap = clamp((keyDot + wrapD) / (1.0 + wrapD), 0.0, 1.0);
        diffuseFactor = clamp(keyWrap * 0.72 + cnz * 0.18, 0.0, 1.0);
    } else {
        float keyWrap = clamp((keyDot + wrapD) / (1.0 + wrapD), 0.0, 1.0);
        float bounce = clamp((1.0 - abs(cny + 0.35)) * 0.25, 0.0, 0.25);
        diffuseFactor = clamp(keyWrap * 0.80 + bounce, 0.0, 1.0);
    }

    vec3 bodyColor = (diffuseFactor < 0.52)
        ? mix(uShadowColor, tintedMid, diffuseFactor / 0.52)
        : mix(tintedMid, uHighlightColor, (diffuseFactor - 0.52) / 0.48);

    float primarySpec = pow(max(0.0, keyDot), uMatcapParams.x) * uMatcapParams.y;
    float secondaryCatch = 0.0;
    if (uMatcapCategory == 0 || uMatcapCategory == 3) {
        float secDot = max(0.0, cnx * 0.52 + cny * -0.20 + cnz * 0.83);
        secondaryCatch = pow(secDot, uMatcapParams.x * 0.85) * (uMatcapParams.y * 0.32);
    }
    float specFactor = clamp(primarySpec + secondaryCatch, 0.0, 0.95);
    float fresnel = clamp(pow(1.0 - cnz, uMatcapParams.z) * uMatcapParams.w, 0.0, 0.85);

    vec3 col = mix(bodyColor, uRimColor, fresnel);
    col = mix(col, uSpecularColor, specFactor);

    if (uLightCount > 0) {
        vec3 bounce = vec3(0.0);
        for (int i = 0; i < 4; i++) {
            if (i >= uLightCount) break;
            vec3 lDir = normalize(uLightPos[i].xyz - vWorldPos);
            float diff = max(0.0, dot(N, lDir)) * 0.14 * uLightPos[i].w;
            bounce += diff * uLightColor[i].rgb;
        }
        col = clamp(col + bounce, 0.0, 1.0);
    }

    if (uSelectWeight > 0.01) {
        col = mix(col, uSelectColor, uSelectWeight);
    }
    fragColor = vec4(col, 1.0);
}
"""

        const val LINE_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPosition;
uniform mat4 uMVP;
out vec3 vWorldPos;
void main() {
    vWorldPos = aPosition;
    gl_Position = uMVP * vec4(aPosition, 1.0);
}
"""

        const val LINE_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
in vec3 vWorldPos;
uniform vec4 uLineColor;
uniform int uSectionEnabled;
uniform vec4 uSectionPlane;
out vec4 fragColor;
void main() {
    if (uSectionEnabled == 1) {
        if (dot(vWorldPos, uSectionPlane.xyz) + uSectionPlane.w > 0.002) {
            discard;
        }
    }
    fragColor = uLineColor;
}
"""
    }
}
