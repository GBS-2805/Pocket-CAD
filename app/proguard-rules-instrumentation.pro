# Applied only when -Pformia.testBuildType=release runs instrumentation tests
# against the minified release app. Production release builds never apply these
# rules, and they exclude the test host activity.

# Instrumentation tests reference these app entry points directly by JVM name.
# Keep the tested API stable without shipping it in production.
-keep class com.example.AppFlowTestHostActivity { *; }
-keep class com.example.AppFlowTestHostActivity$* { *; }
-keep class com.example.cad.BooleanOperation { *; }
-keep class com.example.cad.CadKernelMath { *; }
-keep class com.example.cad.CadMesh { *; }
-keep class com.example.cad.CadTriangle { *; }
-keep class com.example.cad.CadWeldedMesh { *; }
-keep class com.example.cad.ExportFormat { *; }
-keep class com.example.cad.GeometryKernel { *; }
-keep class com.example.cad.HybridManifoldGeometryKernel { *; }
-keep class com.example.cad.KotlinDeterministicKernel { *; }
-keep class com.example.cad.ManifoldRpcCodec { *; }
-keep class com.example.cad.ManifoldRpcResponse { *; }
-keep class com.example.cad.MeshBuilder { *; }
-keep class com.example.cad.Vec3 { *; }
-keep class com.example.cad.WebViewKernelCapability { *; }
-keep class com.example.cad.WebViewManifoldTransport { *; }
-keep class com.example.data.CadKind { *; }
-keep class com.example.data.LocalCadDraft { *; }
-keep class com.example.data.LocalCadDraft$* { *; }
-keep class com.example.data.CadProjectStore { *; }
-keep class com.example.data.CadProjectStore$* { *; }
-keep class com.example.data.CadObjectDescriptor { *; }
-keep class com.example.data.LocalCadProjectStore { *; }
-keep class com.example.data.LocalDraftStore { *; }
-keep class com.example.ui.CadViewportScreenKt { *; }
-keep class com.example.ui.theme.ThemeKt { *; }
-keep class com.example.viewmodel.CadEditorUiState { *; }
-keep class com.example.viewmodel.CadEditorViewModel { *; }
-keep class com.example.viewmodel.CadEditorViewModel$* { *; }
-keep class com.example.viewmodel.CloudSyncStatus { *; }
-keep class com.example.viewmodel.ProjectsViewModel { *; }

# The test APK shares the app's runtime class loader for libraries both APKs
# depend on, and AGP does not remap test APK references to app-renamed library
# classes. Keep those shared runtime APIs stable for AndroidJUnitRunner, Compose
# UI test, and the test code itself.
-keep class androidx.tracing.Trace { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.compose.ui.** { *; }
-keep class androidx.activity.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.core.** { *; }
-keep class androidx.collection.** { *; }
-keep class androidx.concurrent.futures.** { *; }
-keep class androidx.arch.core.** { *; }
-keep class androidx.savedstate.** { *; }
-keep class javax.inject.** { *; }
-keep class com.google.common.util.concurrent.** { *; }
