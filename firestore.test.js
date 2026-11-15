const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_farmer_123";
const BOB_UID = "bob_farmer_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowTimestamp() {
  return new Date(Date.now() - 1000);
}

function validRoutePayload(uid) {
  const ts = nowTimestamp();
  return {
    userId: uid,
    name: "North Field Sweep",
    fieldLabel: "4.5 ac Corn",
    centerLat: 37.422,
    centerLng: -122.084,
    totalDistanceMeters: 120.5,
    waypoints: [
      { lat: 37.4219, lng: -122.0841 },
      { lat: 37.4221, lng: -122.0839 },
    ],
    createdAt: ts,
    updatedAt: ts,
  };
}

function validDetectionPayload(uid) {
  const ts = nowTimestamp();
  return {
    userId: uid,
    routeId: "route_1",
    routeName: "North Field Sweep",
    scanSessionId: "scan_001",
    frameIndex: 0,
    frameTimestampMs: 2000,
    speciesName: "Canada Thistle",
    confidencePercent: 92,
    severity: "High",
    latitude: 37.42205,
    longitude: -122.08402,
    coordSource: "corner_ocr",
    rawCornerCoordsText: "37.42205, -122.08402",
    visualNotes: "Spiny leaves along fence line.",
    eradicationAdvice: "Dig taproot before seeding.",
    localThumbnailPath: "",
    status: "pending_review",
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user cannot list or write routes or detections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/routes`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/detections`).get());
  await assertFails(unauthDb.doc(`users/${ALICE_UID}/routes/r1`).set(validRoutePayload(ALICE_UID)));
});

test("Owner can create, list, update, and delete FieldRoute", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const routeRef = aliceDb.doc(`users/${ALICE_UID}/routes/route_1`);
  await assertSucceeds(routeRef.set(validRoutePayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/routes`).get());
  await assertSucceeds(routeRef.update({ name: "Updated Sweep", updatedAt: nowTimestamp() }));
  await assertSucceeds(routeRef.delete());
});

test("Cross-user access to routes and detections is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/routes/route_1`).set(validRoutePayload(ALICE_UID)));
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/detections/det_1`).set(validDetectionPayload(ALICE_UID)));

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/routes/route_1`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/detections`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/detections/det_1`).update({ status: "eradicated" }));
});

test("Shadow fields and invalid status on creation are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/detections/det_ghost`).set({
      ...validDetectionPayload(ALICE_UID),
      isAdmin: true,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/detections/det_skip`).set({
      ...validDetectionPayload(ALICE_UID),
      status: "eradicated",
    })
  );
});

test("Detection transitions pending_review -> confirmed_invasive -> eradicated and then locks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const detRef = aliceDb.doc(`users/${ALICE_UID}/detections/det_1`);
  await assertSucceeds(detRef.set(validDetectionPayload(ALICE_UID)));
  await assertSucceeds(detRef.update({ status: "confirmed_invasive", updatedAt: nowTimestamp() }));
  await assertSucceeds(detRef.update({ status: "eradicated", updatedAt: nowTimestamp() }));
  // Terminal state locking: cannot update once eradicated
  await assertFails(detRef.update({ status: "pending_review", updatedAt: nowTimestamp() }));
  // Owner can still delete
  await assertSucceeds(detRef.delete());
});
