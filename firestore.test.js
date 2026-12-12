const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_cad_123";
const BOB_UID = "bob_cad_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "Chamfered Bracket",
    shadingMode: "matcap",
    matcapPreset: "titanium",
    gridSnap: true,
    orthographic: false,
    objectCount: 1,
    chunkCount: 1,
    sceneRevision: "rev_0001",
    objects: [],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validChunkPayload(uid, projectId, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    projectId,
    chunkIndex: 0,
    payload: "H4sIAAAAAAAAA+3BMQEAAADCoPVPbQsvoAAAAAAAAAC4G4sAAAE=",
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot list, read, or write CAD projects or chunks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set(validProjectPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .collection("chunks")
      .doc("chunk_0")
      .set(validChunkPayload(ALICE_UID, "proj_1"))
  );
});

test("Owner can create chunked project, write/list chunks, update scene revision, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");
  const projRef = projectsRef.doc("proj_1");
  const chunksRef = projRef.collection("chunks");

  await assertSucceeds(projectsRef.get());
  await assertSucceeds(projRef.set(validProjectPayload(ALICE_UID)));
  await assertSucceeds(
    chunksRef.doc("chunk_0").set(validChunkPayload(ALICE_UID, "proj_1"))
  );
  await assertSucceeds(chunksRef.orderBy("chunkIndex").get());

  // Rename action
  await assertSucceeds(
    projRef.update({
      name: "Bracket v2",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Viewport settings action
  await assertSucceeds(
    projRef.update({
      shadingMode: "shaded",
      matcapPreset: "clay",
      gridSnap: false,
      orthographic: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Chunked scene sync (up to 500 objects, empty objects array)
  await assertSucceeds(
    projRef.update({
      name: "Bracket v3",
      shadingMode: "matcap",
      matcapPreset: "emerald",
      gridSnap: true,
      orthographic: false,
      objectCount: 180,
      chunkCount: 2,
      sceneRevision: "rev_0002",
      objects: [],
      updatedAt: new Date(Date.now() - 200),
    })
  );

  await assertSucceeds(chunksRef.doc("chunk_0").delete());
  await assertSucceeds(projRef.delete());
});

test("Cross-user reads, writes, chunk access, and deletes are rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const bobProj = ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("projects")
      .doc("bob_proj");
    await bobProj.set(validProjectPayload(BOB_UID));
    await bobProj
      .collection("chunks")
      .doc("chunk_0")
      .set(validChunkPayload(BOB_UID, "bob_proj"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobProjRef = aliceDb
    .collection("users")
    .doc(BOB_UID)
    .collection("projects")
    .doc("bob_proj");

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").get());
  await assertFails(bobProjRef.get());
  await assertFails(bobProjRef.collection("chunks").get());
  await assertFails(
    bobProjRef.collection("chunks").doc("chunk_0").set(validChunkPayload(ALICE_UID, "bob_proj"))
  );
  await assertFails(
    bobProjRef.update({ name: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(bobProjRef.delete());
});

test("Invalid project payloads, ghost fields, chunk mismatches, and limits are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  await assertSucceeds(projectsRef.doc("proj_valid").set(validProjectPayload(ALICE_UID)));

  // Reject ghost field
  await assertFails(
    projectsRef.doc("proj_ghost").set(validProjectPayload(ALICE_UID, { id: "proj_ghost" }))
  );

  // Reject invalid shading mode
  await assertFails(
    projectsRef.doc("proj_bad_mode").set(validProjectPayload(ALICE_UID, { shadingMode: "neon" }))
  );

  // Reject inline objectCount mismatch when chunkCount == 0
  await assertFails(
    projectsRef
      .doc("proj_mismatch")
      .set(validProjectPayload(ALICE_UID, { chunkCount: 0, objectCount: 5, objects: [] }))
  );

  // Reject chunkCount > 0 with inline objects non-empty
  await assertFails(
    projectsRef.doc("proj_both").set(
      validProjectPayload(ALICE_UID, {
        chunkCount: 1,
        objectCount: 1,
        objects: [{ objId: "o1", kind: "BOX" }],
      })
    )
  );

  // Reject future timestamp
  await assertFails(
    projectsRef
      .doc("proj_future")
      .set(validProjectPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject immutable createdAt modification
  await assertFails(
    projectsRef.doc("proj_valid").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject userId spoofing
  await assertFails(
    projectsRef.doc("proj_spoof").set(validProjectPayload(BOB_UID))
  );

  // Reject > 500 objects
  await assertFails(
    projectsRef.doc("proj_501").set(
      validProjectPayload(ALICE_UID, { objectCount: 501, chunkCount: 1, objects: [] })
    )
  );

  // Reject chunk with spoofed projectId or invalid chunkIndex
  await assertFails(
    projectsRef
      .doc("proj_valid")
      .collection("chunks")
      .doc("chunk_bad_pid")
      .set(validChunkPayload(ALICE_UID, "other_proj"))
  );
  await assertFails(
    projectsRef
      .doc("proj_valid")
      .collection("chunks")
      .doc("chunk_bad_idx")
      .set(validChunkPayload(ALICE_UID, "proj_valid", { chunkIndex: -1 }))
  );
});
