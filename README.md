# Formia Mobile CAD

Formia is a Kotlin + Jetpack Compose + OpenGL ES 3.0 parametric & direct-modeling 3D CAD studio for Android phones and tablets.

## Key Capabilities

- **3D Primitives & Curves**: Box, Cylinder (chordal sagitta tessellation), Sphere, Cone, Torus, Rect, Circle, Polyline, 3-point Arc, Catmull-Rom Spline, Vector Text, Extrude, Revolve, Loft, and Bishop-frame Sweep.
- **CSG & Edge Beveling**: Offline bundled **Manifold 3.5.5 WASM** boolean kernel (`assets/kernel/`) via WebView JSON-RPC with deterministic Kotlin BSP/CSG fallback (`Union`, `Subtract`, `Intersect`), 2D `PolyBool` sketch booleans, and parametric Fillet/Chamfer bevels.
- **OpenGL ES 3.0 Viewport**: 13 procedural Matcap shaders, Shaded/X-Ray/Wireframe modes, crease edges, point lights, 45° hatched planar Section Cuts, and vertex/face/angle measurements.
- **Cloud Sync & Offline Drafts**: Firebase Auth (Google Sign-In via Credential Manager), Cloud Firestore compressed chunk subcollections (no 1 MiB ceiling or geometry truncation), live snapshot sync, and atomic local draft recovery.

## Clean Checkout Setup

Debug builds (`./gradlew :app:assembleDebug`) compile and package out of the box without `app/google-services.json` or a pre-existing `debug.keystore`:

- **Automatic debug keystore**: Gradle's `ensureDebugKeystore` task automatically creates `debug.keystore` in the repository root before `:app:validateSigningDebug` using the current JDK's `keytool` (works on Linux, macOS, and Windows). If you want to create it manually without Gradle, run:
  ```bash
  keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
  ```
- **Optional Firebase & Google Sign-In**: Formia does **not** require `app/google-services.json` or Google Sign-In to launch or model 3D scenes. Without Firebase (or when signed out), Formia opens directly into an on-device **Local Workspace** backed by `LocalCadProjectStore` / `LocalDraftStore` with full scene creation, curated samples, editing, and OBJ/STL export. To enable optional Google Sign-In (`default_web_client_id`) and Cloud Firestore sync from the Studio Hub **Cloud** button:
  1. Create a Firebase project with **Authentication (Google Sign-In)** and **Cloud Firestore** enabled.
  2. Download `google-services.json` for application ID `com.aistudio.formiacad.kqxrmv` and place it at `app/google-services.json` (which generates `default_web_client_id`).
  3. Ensure `app/src/main/res/values/firebase_applet_config.xml` or `firebase-blueprint.json` matches your Firestore database ID (`firestore_database_id`).
  4. Deploy security rules before publishing:
     ```bash
     firebase deploy --only firestore:rules
     ```

## Running Tests & Verification

### JVM Unit Tests (Kernel, Codec, Draft Store, Section Math & Robolectric)

Requires **JDK 21** because `ExampleRobolectricTest` targets Android SDK 36 (`@Config(sdk = [36])`), which requires Java 21 in Robolectric. The real-kernel JVM tests also require **Node.js 22+** because they start the Node bridge:

```bash
./gradlew :app:testDebugUnitTest
```

### Manifold JS/WASM Kernel Tests (Node)

JVM unit tests run the real bundled JS/WASM kernel through Node.js. You can also test the kernel assets directly with Node 22 or Node 24:

```bash
node --expose-gc --test --test-timeout=60000 kernel.test.mjs
```

The Node and JVM suites read shared test meshes and expected values from `test-fixtures/manifold_kernel_fixtures.json`. Tests also verify the pinned Manifold 3.5.5 version and SHA-256 file hashes in `app/src/main/assets/kernel/kernel-manifest.json`. CI runs this suite on Node 22 and Node 24.

The Node suite also runs seeded randomized mesh invariant tests (boolean inclusion-exclusion, closed hulls/shells/splits, finite positive volume, no degenerate triangles) and a large 16k-triangle UV-sphere union test with time and memory limits, both directly and through the Node bridge.

### Kernel APK and Android WebView Tests

Check that the debug APK contains every bundled kernel file:

```bash
./gradlew :app:assembleDebug :app:verifyKernelAssetsInDebugApk
```

Run the instrumented Android tests on an emulator or device. They load the real kernel in WebView with fallback disabled, check Node/JVM/WebView result parity against the shared fixtures, exercise missing/corrupt/silent-bridge and renderer-crash recovery, drive the full editor boolean/save/export flow, and run a large-mesh timing/memory test:

```bash
./gradlew :app:connectedDebugAndroidTest
```

The instrumented suite also covers Manifold differential fixtures (Node-bridge results and a Kotlin fallback check), WebView lifecycle/concurrency/memory behavior, and an offline-isolation contract that blocks external URLs, file/content URLs, and navigation while exposing only the three kernel bridge callbacks. Manifold WebView tests emit kernel timing and PSS metrics for trend reporting.

CI runs these tests on API 24 (32-bit x86 image), 28, 34, 35, and 36 x86_64 Linux emulators, all pinned to `ubuntu-22.04`, and also on the minified release variant (API 34 x86_64). Every emulator job runs through `tools/run_emulator_tests.sh` (or `tools/run_old_android_modern_webview.sh`), which writes a heartbeat and on-exit diagnostics (`emulator-diagnostics/<name>/summary.txt` with device state, WebView version, meminfo, crash buffer, and logcat) that CI uploads on failure. Strict WebAssembly parity tests skip when the installed WebView lacks WebAssembly or the modern JavaScript syntax used by the kernel, such as on stock API 24/28 WebViews; the app-flow, fallback, and recovery tests still run there.

A nightly/manual `android-olddevice-modern-webview` job boots the 32-bit x86 API 28 Play Store image and runs `tools/run_old_android_modern_webview.sh`. Play Store auto-update is not used because a fresh emulator has no Google account and does not finish updating its stock Chromium 69 WebView in a bounded time. The script downloads a pinned, SHA-256-verified, Google-signed legacy WebView APK (122.0.6261.64, x86, Android 8.0-9.0), disables Play Store and Chrome, installs and selects `com.google.android.webview`, verifies Chromium 80+, and then runs the full strict debug suite against that modern WebView. The legacy Android 9 WebView APK has only 32-bit x86 native code and a 64-bit app process cannot load it, so this job uses the x86 API 28 image. It does not run on pull requests.

GitHub-hosted arm64 runners cannot boot arm64 Android emulators, so ARM64 CPU coverage runs the real JS/WASM kernel and Node bridge natively on `ubuntu-24.04-arm`. A separate manual workflow, `.github/workflows/android-real-device.yml`, runs the full debug instrumentation suite on a real ARM64 Android phone through `tools/run_arm64_device_smoke.sh`. It requires a self-hosted Linux ARM64 runner with labels `self-hosted`, `linux`, `arm64`, `android-device` and an unlocked phone visible to `adb`.

### Android Release Build, Bundle, and Release Device Tests

Release builds enable R8 minification (`isMinifyEnabled`) and resource shrinking (`isShrinkResources`). They require a release keystore supplied only through environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`; alias `upload`):

```bash
export KEYSTORE_PATH=/absolute/path/to/upload.keystore
export STORE_PASSWORD=...
export KEY_PASSWORD=...
./gradlew :app:assembleRelease :app:bundleRelease :app:verifyKernelAssetsInReleaseApk :app:verifyKernelAssetsInReleaseAab :app:verifyProductionReleaseApk
./gradlew :app:testReleaseUnitTest -Pformia.testBuildType=release --tests 'com.example.ManifoldSharedFixturesTest' --tests 'com.example.ManifoldTransportRecoveryTest' --tests 'com.example.ManifoldRealShapesTest' --tests 'com.example.ManifoldDifferentialTest' --tests 'com.example.ManifoldBridgeAndOnboardingTest.hybridKernel_*'
./gradlew :app:assembleRelease :app:assembleReleaseAndroidTest -Pformia.testBuildType=release
python3 tools/verify_release_test_refs.py --app app/build/outputs/apk/release/app-release.apk --test app/build/outputs/apk/androidTest/release/app-release-androidTest.apk --mapping app/build/outputs/mapping/release/mapping.txt
./gradlew :app:connectedReleaseAndroidTest -Pformia.testBuildType=release
```

CI generates a temporary keystore on the runner for these release checks, including the release variant kernel tests and a release WebView device test. Debug-variant unit tests cover the full Robolectric Compose UI suite; the release job runs the kernel bridge tests on the R8-minified variant. `proguard-rules.pro` keeps only the WebView/JavaScript bridge entry points in production release builds. Test-only app entry points and shared runtime keeps live in `proguard-rules-instrumentation.pro`, which is applied only when `-Pformia.testBuildType=release` is set. The test host activity lives in `src/debug/java`, is excluded from production release, and is removed from the production manifest by `src/release/AndroidManifest.xml`. `verifyProductionReleaseApk` checks that the production APK's DEX and manifest do not contain the test host. `verify_release_test_refs.py` parses both APKs' DEX files and fails if the release test APK references an in-scope class, method, or field missing from the minified app. Never commit a keystore or password.

### Android Debug Build

```bash
./gradlew :app:assembleDebug
```

### CI Workflow, Nightly Runs, Drift Checks, and Metrics

`.github/workflows/android-ci.yml` pins every GitHub Action to a full commit SHA and runs debug build/lint/unit tests (plus CI tooling tests), release build/bundle/signing checks with production APK hygiene and R8 keep-rule validation, Node kernel tests on Node 22/24, an ARM64 kernel test, the Android WebView device matrix (API 24/28/34/35/36), the release WebView device test, and Firestore rules tests. A nightly schedule (`23 3 * * *` UTC) and manual dispatch run the same checks, the old-Android modern WebView job, and the toolchain drift and CI health metrics jobs.

Device jobs append kernel timing and memory metrics to the job summary, save a per-device history file in the GitHub Actions cache (on non-PR runs), and upload the current `kernel-perf-<name>.json` artifact. Parse or inspect locally with:

```bash
node tools/kernel_perf.mjs collect --logcat-dir app/build/outputs/androidTest-results/connected --out kernel-perf.json
node tools/kernel_perf.mjs append --history history.json --current kernel-perf.json --out history.json --summary summary.md
```

The drift job checks Manifold, active Node LTS lines, AGP, Kotlin, Gradle, Android SDK platforms, and action pinning. It also appends CI health/trend reports (`ci-metrics-matrix.md`, `ci-metrics-release.md`) to the job summary, including pass rate, per-job duration and rerun counts, and flake groups across recent runs. It reports drift in the job summary and opens (or reuses) a `[deps] Toolchain drift report` issue. Run the local checks and metrics tools with:

```bash
node --test tools/ci_metrics.test.mjs tools/kernel_perf.test.mjs
node tools/check_toolchain_updates.mjs --report drift-report.md --json drift-report.json
node tools/ci_metrics.mjs --repo GBS-2805/Pocket-CAD --workflow android-ci.yml --job android-webview-matrix --limit 15 --markdown > ci-metrics.md
```

Run the real-device smoke test locally on a USB-connected, unlocked ARM64 phone:

```bash
ANDROID_SERIAL=<serial> bash tools/run_arm64_device_smoke.sh
```

### Firestore Security Rules Tests (Node + Firebase Emulator)

```bash
npm install
npm test
```

If using the Firebase CLI wrapper directly:

```bash
firebase emulators:exec --only firestore "node --test firestore.test.js"
```

## Storage & Architecture

- `/users/{userId}/projects/{projectId}` — Lightweight project metadata (`name`, `objectCount`, `chunkCount`, `sceneRevision`, `shadingMode`, `matcapPreset`, `updatedAt`).
- `/users/{userId}/projects/{projectId}/chunks/{chunkId}` — Lossless GZIP-compressed Base64 binary scene geometry (`FMC1` codec in `CadSceneCodec.kt`) split into bounded chunks, avoiding Firestore's 1 MiB per-document limit.
- `filesDir/cad_drafts/*.draft` — Atomic local draft persistence (`LocalDraftStore.kt`) preventing edit loss on process kill or offline editing.
