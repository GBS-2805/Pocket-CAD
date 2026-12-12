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
    objects: [
      {
        objId: "obj_1",
        name: "Base Block",
        kind: "BOX",
        posX: 0.0,
        posY: 0.5,
        posZ: 0.0,
        width: 2.0,
        height: 1.0,
        depth: 2.0,
        chamferAmount: 0.12,
        visible: true,
        locked: false,
      },
    ],
    createdAt: now,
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

test("Unauthenticated user cannot list, read, or write CAD projects", async () => {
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
});

test("Owner can list empty collection, create project, partially update scene, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  // Listing empty subcollection succeeds
  await assertSucceeds(projectsRef.get());

  // Create valid project (no 'id' key)
  await assertSucceeds(projectsRef.doc("proj_1").set(validProjectPayload(ALICE_UID)));

  // Rename action
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      name: "Bracket v2",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Viewport settings action
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      shadingMode: "shaded",
      matcapPreset: "clay",
      gridSnap: false,
      orthographic: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Full scene sync action
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      name: "Bracket v3",
      shadingMode: "matcap",
      matcapPreset: "emerald",
      gridSnap: true,
      orthographic: false,
      objectCount: 0,
      objects: [],
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Delete succeeds
  await assertSucceeds(projectsRef.doc("proj_1").delete());
});

test("Cross-user reads, writes, and deletes are rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("projects")
      .doc("bob_proj")
      .set(validProjectPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobProjRef = aliceDb
    .collection("users")
    .doc(BOB_UID)
    .collection("projects")
    .doc("bob_proj");

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").get());
  await assertFails(bobProjRef.get());
  await assertFails(
    bobProjRef.update({ name: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(bobProjRef.delete());
});

test("Invalid payloads, ghost fields, @DocumentId 'id', future timestamps, and immutable mutations are rejected", async () => {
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

  // Reject objectCount mismatch
  await assertFails(
    projectsRef.doc("proj_mismatch").set(validProjectPayload(ALICE_UID, { objectCount: 5 }))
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

  // Allow extended Matcap presets (chrome, porcelain)
  await assertSucceeds(
    projectsRef.doc("proj_chrome").set(validProjectPayload(ALICE_UID, { matcapPreset: "chrome" }))
  );
  await assertSucceeds(
    projectsRef.doc("proj_porcelain").set(validProjectPayload(ALICE_UID, { matcapPreset: "porcelain" }))
  );

  // Allow 100 objects and reject 101 objects
  const makeObjects = (count) =>
    Array.from({ length: count }, (_, idx) => ({
      objId: `obj_${idx}`,
      name: `Part ${idx}`,
      kind: "BOX",
      posX: 0.0,
      posY: 0.5,
      posZ: 0.0,
      width: 1.0,
      height: 1.0,
      depth: 1.0,
      visible: true,
      locked: false,
    }));

  await assertSucceeds(
    projectsRef.doc("proj_100").set(
      validProjectPayload(ALICE_UID, { objectCount: 100, objects: makeObjects(100) })
    )
  );
  await assertFails(
    projectsRef.doc("proj_101").set(
      validProjectPayload(ALICE_UID, { objectCount: 101, objects: makeObjects(101) })
    )
  );
});
