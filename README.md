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

### Kernel APK and Android WebView Tests

Check that the debug APK contains every bundled kernel file:

```bash
./gradlew :app:assembleDebug :app:verifyKernelAssetsInDebugApk
```

Run the instrumented WebView test on an emulator or device. It loads the real kernel in WebView and runs a boolean operation with fallback disabled:

```bash
./gradlew :app:connectedDebugAndroidTest
```

### Android Debug Build

```bash
./gradlew :app:assembleDebug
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
