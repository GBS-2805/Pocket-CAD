# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# WebView calls these methods by name from JavaScript. R8 must keep both the
# class and the @JavascriptInterface method names in the release build.
-keepattributes RuntimeVisibleAnnotations
-keep class com.example.cad.WebViewManifoldTransport$KernelJsCallback { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Instrumentation tests run against the minified release build and reference
# these app entry points directly by JVM name. Keep the tested API stable.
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

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile
