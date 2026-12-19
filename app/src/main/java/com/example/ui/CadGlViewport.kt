package com.example.ui

import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.cad.CadCamera
import com.example.cad.CadGlRenderer
import com.example.cad.CadMesh
import com.example.cad.SectionAxis
import com.example.data.CadObjectDescriptor
import com.example.data.MatcapPreset
import com.example.data.ShadingMode

@Composable
fun CadGlViewport(
    camera: CadCamera,
    objects: List<CadObjectDescriptor>,
    meshes: Map<String, CadMesh>,
    selectedIds: List<String>,
    shadingMode: ShadingMode,
    matcapPreset: MatcapPreset,
    sectionEnabled: Boolean,
    sectionAxis: SectionAxis,
    sectionOffsetUnits: Float,
    isDarkStudio: Boolean = false,
    isWideStudio: Boolean = false,
    onShaderError: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentOnShaderError by rememberUpdatedState(onShaderError)
    val renderer = remember {
        CadGlRenderer(onShaderError = { msg -> currentOnShaderError(msg) })
    }
    val snapshot = CadGlRenderer.SceneSnapshot(
        camera = camera,
        objects = objects,
        meshes = meshes,
        selectedIds = selectedIds,
        shadingMode = shadingMode,
        matcapPreset = matcapPreset,
        sectionEnabled = sectionEnabled,
        sectionAxis = sectionAxis,
        sectionOffsetUnits = sectionOffsetUnits,
        isDarkStudio = isDarkStudio,
        isWideStudio = isWideStudio,
    )
    renderer.updateScene(snapshot)

    var glViewRef: GLSurfaceView? = remember { null }

    DisposableEffect(Unit) {
        onDispose {
            glViewRef?.onPause()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                glViewRef = this
            }
        },
        update = { glView ->
            glViewRef = glView
            renderer.updateScene(snapshot)
            glView.requestRender()
        },
    )
}
