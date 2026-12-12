# Formia Mobile CAD

Formia is a Kotlin + Jetpack Compose + OpenGL ES 3.0 parametric & direct-modeling 3D CAD studio for Android phones and tablets.

## Key Capabilities

- **3D Primitives & Curves**: Box, Cylinder (chordal sagitta tessellation), Sphere, Cone, Torus, Rect, Circle, Polyline, 3-point Arc, Catmull-Rom Spline, Vector Text, Extrude, Revolve, Loft, and Bishop-frame Sweep.
- **CSG & Edge Beveling**: Deterministic BSP/CSG booleans (`Union`, `Subtract`, `Intersect`), 2D `PolyBool` sketch booleans, and parametric Fillet/Chamfer bevels.
- **OpenGL ES 3.0 Viewport**: 13 procedural Matcap shaders, Shaded/X-Ray/Wireframe modes, crease edges, point lights, 45° hatched planar Section Cuts, and vertex/face/angle measurements.
- **Cloud Sync & Offline Drafts**: Firebase Auth (Google Sign-In via Credential Manager), Cloud Firestore compressed chunk subcollections (no 1 MiB ceiling or geometry truncation), live snapshot sync, and atomic local draft recovery.

## Clean Checkout Setup

The project compiles with the Google Services plugin configured (`MissingGoogleServicesStrategy.WARN`), and Google Sign-In requires your own Firebase configuration:

1. Create a Firebase project with **Authentication (Google Sign-In)** and **Cloud Firestore** enabled.
2. Download `google-services.json` for application ID `com.aistudio.formiacad.kqxrmv` and place it at `app/google-services.json` (which generates `default_web_client_id`).
3. Ensure `app/src/main/res/values/firestore_config.xml` or `firebase-blueprint.json` matches your Firestore database ID (`firestore_database_id`).
4. Deploy security rules before publishing:
   ```bash
   firebase deploy --only firestore:rules
   ```

## Running Tests & Verification

### JVM Unit Tests (Kernel, Codec, Draft Store & Section Math)

Requires JDK 17–21 (CI uses JDK 21 for Robolectric Android SDK 36):

```bash
./gradlew :app:testDebugUnitTest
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
