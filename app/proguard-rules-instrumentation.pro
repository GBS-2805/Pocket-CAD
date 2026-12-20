# Applied only when -Pformia.testBuildType=release runs instrumentation tests
# against the minified release app. The test APK shares the app's runtime class
# loader for libraries both APKs depend on, and AGP does not remap test APK
# references to app-renamed library classes. Keep those shared runtime APIs
# stable for AndroidJUnitRunner, Compose UI test, and the test code itself.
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
