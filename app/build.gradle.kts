import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.time.Duration
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val formiaTestBuildType = (project.findProperty("formia.testBuildType") as String?) ?: "debug"

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.formiacad.kqxrmv"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // CI can run the instrumented suite against the minified release build with
  // -Pformia.testBuildType=release. The default stays debug for local runs.
  testBuildType = formiaTestBuildType

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      val releaseProguardFiles = mutableListOf<Any>(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
      if (formiaTestBuildType == "release") {
        releaseProguardFiles += "proguard-rules-instrumentation.pro"
      }
      proguardFiles(*releaseProguardFiles.toTypedArray())
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  sourceSets {
    if (formiaTestBuildType == "release") {
      // Release instrumentation needs the debug-only test host activity and its
      // manifest entry. Production release builds remove the activity through
      // src/release/AndroidManifest.xml and do not compile src/debug/java.
      getByName("release") {
        java.srcDir("src/debug/java")
        kotlin.srcDir("src/debug/java")
        manifest.srcFile("src/testHost/AndroidManifest.xml")
      }
    }
    getByName("androidTest") {
      // Package the shared kernel fixtures into the instrumentation APK so device
      // tests compare WebView output against the same Node/JVM expectations.
      assets.srcDir(rootProject.file("test-fixtures"))
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Robolectric normally downloads its Android SDK jar from Maven Central at test runtime,
// which makes CI depend on a live network fetch during the test task. Resolve the jar as a
// normal Gradle dependency instead and point Robolectric at the staged local copy.
val robolectricSdkDir = layout.buildDirectory.dir("robolectric-sdk")
val robolectricSdk = configurations.create("robolectricSdk")
val syncRobolectricSdk = tasks.register<Sync>("syncRobolectricSdk") {
  description = "Stages the Robolectric Android SDK jar for offline unit test runs."
  from(robolectricSdk)
  into(robolectricSdkDir)
}
tasks.withType<Test>().configureEach {
  dependsOn(syncRobolectricSdk)
  timeout.set(Duration.ofMinutes(15))
  systemProperty("robolectric.offline", "true")
  systemProperty("robolectric.dependency.dir", robolectricSdkDir.get().asFile.absolutePath)
  systemProperty("formia.kernelBridgeScript", rootProject.file("tools/manifold_kernel_bridge.mjs").absolutePath)
  systemProperty("formia.kernelFixturesFile", rootProject.file("test-fixtures/manifold_kernel_fixtures.json").absolutePath)
}

abstract class EnsureDebugKeystoreTask : org.gradle.api.DefaultTask() {
  @get:org.gradle.api.tasks.OutputFile
  abstract val keystoreFile: org.gradle.api.file.RegularFileProperty

  @org.gradle.api.tasks.TaskAction
  fun generate() {
    val target = keystoreFile.get().asFile
    if (target.exists()) return
    target.parentFile?.mkdirs()

    val javaHome = File(System.getProperty("java.home"))
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    val exeName = if (isWindows) "keytool.exe" else "keytool"
    val keytoolBin = File(javaHome, "bin/$exeName")
      .takeIf { it.isFile }
      ?.absolutePath
      ?: exeName

    val process = ProcessBuilder(
      keytoolBin,
      "-genkeypair",
      "-v",
      "-keystore", target.absolutePath,
      "-storepass", "android",
      "-alias", "androiddebugkey",
      "-keypass", "android",
      "-keyalg", "RSA",
      "-keysize", "2048",
      "-validity", "10000",
      "-dname", "CN=Android Debug,O=Android,C=US",
    ).redirectErrorStream(true).start()

    val output = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    if (exitCode != 0 || !target.exists()) {
      throw GradleException("Failed to generate debug.keystore using $keytoolBin (exit=$exitCode):\n$output")
    }
  }
}

val ensureDebugKeystore = tasks.register<EnsureDebugKeystoreTask>("ensureDebugKeystore") {
  description = "Generates debug.keystore in the root project directory if missing."
  group = "build setup"
  keystoreFile.set(rootProject.layout.projectDirectory.file("debug.keystore"))
  onlyIf { task -> !(task as EnsureDebugKeystoreTask).keystoreFile.get().asFile.exists() }
}

tasks.configureEach {
  if (name == "validateSigningDebug" || name == "packageDebug" || name == "packageDebugAndroidTest") {
    dependsOn(ensureDebugKeystore)
  }
}

abstract class VerifyKernelAssetsInApkTask : org.gradle.api.DefaultTask() {
  @get:org.gradle.api.tasks.InputFile
  abstract val apkFile: org.gradle.api.file.RegularFileProperty

  @get:org.gradle.api.tasks.InputDirectory
  abstract val assetsDir: org.gradle.api.file.DirectoryProperty

  @get:org.gradle.api.tasks.Input
  abstract val requiredAssets: org.gradle.api.provider.ListProperty<String>

  @get:org.gradle.api.tasks.Input
  abstract val assetPathPrefix: org.gradle.api.provider.Property<String>

  @org.gradle.api.tasks.TaskAction
  fun verify() {
    val apk = apkFile.get().asFile
    check(apk.isFile) { "Missing archive at ${apk.absolutePath}" }
    val assetsRoot = assetsDir.get().asFile
    val prefix = assetPathPrefix.get()
    ZipFile(apk).use { zip ->
      for (name in requiredAssets.get()) {
        val entryPath = "$prefix$name"
        val entry = zip.getEntry(entryPath)
          ?: error("${apk.name} is missing $entryPath")
        val packaged = zip.getInputStream(entry).use { it.readBytes() }
        val source = File(assetsRoot, name).readBytes()
        check(packaged.contentEquals(source)) {
          "Packaged $entryPath does not match the source file"
        }
      }
    }
  }
}

val kernelAssetNames = listOf(
  "bridge.html",
  "kernel_rpc.js",
  "manifold.js",
  "manifold.wasm",
  "LICENSE",
  "kernel-manifest.json",
)

val verifyKernelAssetsInDebugApk = tasks.register<VerifyKernelAssetsInApkTask>("verifyKernelAssetsInDebugApk") {
  group = "verification"
  description = "Verifies that the debug APK contains the bundled Manifold kernel assets and manifest."
  dependsOn("assembleDebug")
  apkFile.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
  assetsDir.set(layout.projectDirectory.dir("src/main/assets/kernel"))
  requiredAssets.set(kernelAssetNames)
  assetPathPrefix.set("assets/kernel/")
}

val verifyKernelAssetsInReleaseApk = tasks.register<VerifyKernelAssetsInApkTask>("verifyKernelAssetsInReleaseApk") {
  group = "verification"
  description = "Verifies that the minified release APK contains the bundled Manifold kernel assets and manifest."
  dependsOn("assembleRelease")
  apkFile.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
  assetsDir.set(layout.projectDirectory.dir("src/main/assets/kernel"))
  requiredAssets.set(kernelAssetNames)
  assetPathPrefix.set("assets/kernel/")
}

val verifyKernelAssetsInReleaseAab = tasks.register<VerifyKernelAssetsInApkTask>("verifyKernelAssetsInReleaseAab") {
  group = "verification"
  description = "Verifies that the release Android App Bundle contains the bundled Manifold kernel assets and manifest."
  dependsOn("bundleRelease")
  apkFile.set(layout.buildDirectory.file("outputs/bundle/release/app-release.aab"))
  assetsDir.set(layout.projectDirectory.dir("src/main/assets/kernel"))
  requiredAssets.set(kernelAssetNames)
  assetPathPrefix.set("base/assets/kernel/")
}

abstract class VerifyProductionReleaseApkTask : org.gradle.api.DefaultTask() {
  @get:org.gradle.api.tasks.InputFile
  abstract val apkFile: org.gradle.api.file.RegularFileProperty

  @get:org.gradle.api.tasks.Input
  abstract val forbiddenClassDescriptors: org.gradle.api.provider.ListProperty<String>

  @org.gradle.api.tasks.TaskAction
  fun verify() {
    val apk = apkFile.get().asFile
    check(apk.isFile) { "Missing archive at ${apk.absolutePath}" }
    val forbidden = forbiddenClassDescriptors.get()
    ZipFile(apk).use { zip ->
      val dexEntries = zip.entries().asSequence().filter { it.name.matches(Regex("classes\\d*\\.dex")) }.toList()
      check(dexEntries.isNotEmpty()) { "${apk.name} has no dex files" }
      for (entry in dexEntries) {
        val text = zip.getInputStream(entry).use { bytes -> String(bytes.readBytes(), Charsets.ISO_8859_1) }
        for (descriptor in forbidden) {
          check(!text.contains(descriptor)) {
            "${apk.name} ${entry.name} must not contain test-only class $descriptor"
          }
        }
      }
      val manifestEntry = zip.getEntry("AndroidManifest.xml")
      check(manifestEntry != null) { "${apk.name} has no AndroidManifest.xml" }
      val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
      val manifestUtf16 = String(manifestBytes, Charsets.UTF_16LE)
      val manifestUtf8 = String(manifestBytes, Charsets.ISO_8859_1)
      for (descriptor in forbidden) {
        val className = descriptor.removePrefix("L").removeSuffix(";").replace('/', '.')
        check(!manifestUtf16.contains(className) && !manifestUtf8.contains(className)) {
          "${apk.name} AndroidManifest.xml must not reference test-only class $className"
        }
      }
    }
  }
}

val verifyProductionReleaseApk = tasks.register<VerifyProductionReleaseApkTask>("verifyProductionReleaseApk") {
  group = "verification"
  description = "Verifies that the production release APK excludes the instrumentation test host activity."
  dependsOn("assembleRelease")
  apkFile.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
  forbiddenClassDescriptors.set(listOf("Lcom/example/AppFlowTestHostActivity;"))
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)

  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  add("robolectricSdk", libs.robolectric.android.all)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
