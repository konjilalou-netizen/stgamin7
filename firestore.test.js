const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_manager_123";
const BOB_UID = "bob_manager_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    venueName: "Crown Gaming Lounge",
    language: "ar",
    ps5HourlyRateDa: 300,
    ps4HourlyRateDa: 200,
    xboxHourlyRateDa: 250,
    roundingStepDa: 5,
    autoPowerPlug: true,
    desktopBridgeUrl: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validStationPayload(uid, ts) {
  return {
    userId: uid,
    name: "POST 1",
    label: "Poste 1",
    platform: "PS5",
    hourlyRateDa: 300,
    status: "AVAILABLE",
    currentGame: "",
    customerName: "",
    sessionStartEpochMs: 0,
    pauseStartEpochMs: 0,
    accumulatedPausedMs: 0,
    barTotalDa: 0,
    barOrders: [],
    ipAddress: "192.168.1.50",
    macAddress: "AA:BB:CC:DD:EE:FF",
    xboxLiveId: "",
    powerOnUrl: "http://192.168.1.100/relay/0?turn=on",
    powerOffUrl: "http://192.168.1.100/relay/0?turn=off",
    streamUrl: "rtsp://192.168.1.60:554/stream1",
    sortOrder: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validBarItemPayload(uid, ts) {
  return {
    userId: uid,
    nameAr: "كوكاكولا",
    nameFr: "Coca-Cola",
    category: "DRINK",
    priceDa: 100,
    stockQuantity: 24,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSessionRecordPayload(uid, ts) {
  return {
    userId: uid,
    stationId: "station_1",
    stationName: "POST 1",
    platform: "PS5",
    gameName: "FC 25",
    customerName: "Client de passage",
    durationMinutes: 45,
    playCostDa: 225,
    barCostDa: 100,
    totalCostDa: 325,
    completedAt: ts,
    createdAt: ts,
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

test("Unauthenticated user: denied all reads and writes across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("stations").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("stations").doc("st_1").set(validStationPayload(ALICE_UID, now))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("barItems").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get());
});

test("VenueProfile: owner create/update succeeds; ghost fields, future timestamps & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      venueName: "Crown VIP",
      language: "fr",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read & write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ venueName: "Hacked", updatedAt: new Date(Date.now() - 1000) }));

  // Shadow/ghost field blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampered future timestamp blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      venueName: "Future",
      updatedAt: new Date(Date.now() + 120000),
    })
  );

  // Immutable createdAt change blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("GamingStations: Kotlin create, orderBy list, config update, session lifecycle & bar order succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Empty subcollection list query (exact Kotlin repository query) must succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").orderBy("sortOrder", "asc").get()
  );

  // Create station (no 'id' key)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").set(
      validStationPayload(ALICE_UID, created)
    )
  );

  // Reject payload containing forbidden @DocumentId 'id' key
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_bad").set({
      id: "station_bad",
      ...validStationPayload(ALICE_UID, created),
    })
  );

  // Action: Start session (partial update)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      status: "ACTIVE",
      currentGame: "FC 25",
      customerName: "Client de passage",
      sessionStartEpochMs: Date.now() - 5000,
      pauseStartEpochMs: 0,
      accumulatedPausedMs: 0,
      barTotalDa: 0,
      barOrders: [],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: Add bar order
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      barTotalDa: 100,
      barOrders: [{ itemId: "item_1", nameAr: "كوكاكولا", nameFr: "Coca-Cola", unitPriceDa: 100, quantity: 1 }],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: Edit network config including psnCredential
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      name: "POST 1 VIP",
      label: "Poste 1",
      platform: "PS5",
      hourlyRateDa: 350,
      ipAddress: "192.168.1.55",
      macAddress: "AA:BB:CC:DD:EE:FF",
      xboxLiveId: "",
      psnCredential: "psn_cred_token_0123456789abcdef",
      powerOnUrl: "http://192.168.1.100/relay/0?turn=on",
      powerOffUrl: "http://192.168.1.100/relay/0?turn=off",
      streamUrl: "rtsp://192.168.1.55:554/live",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Create station WITH psnCredential, psnAccountId & rpKey succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_ps5_cred").set({
      ...validStationPayload(ALICE_UID, created),
      psnCredential: "a1b2c3d4e5f6",
      psnAccountId: "QUJDREVGR0g=",
      rpKey: "0123456789abcdef0123456789abcdef",
    })
  );

  // Action: Save pairing keys (partial update from saveStationPairingKeys)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      psnAccountId: "QUJDREVGR0g=",
      psnCredential: "a1b2c3d4e5f6",
      rpKey: "0123456789abcdef0123456789abcdef",
      macAddress: "11:22:33:44:55:66",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Oversized psnCredential (> 128 chars) or rpKey (> 64 chars) must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      psnCredential: "x".repeat(129),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      rpKey: "a".repeat(65),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("stations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").get());

  // Invalid platform enum denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stations").doc("station_1").update({
      platform: "NINTENDO_INVALID",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("BarItems & SessionRecords: Kotlin flows succeed; immutable session update & mismatched total fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // BarItem create & stock decrement
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("barItems").doc("item_1").set(
      validBarItemPayload(ALICE_UID, created)
    )
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("barItems").doc("item_1").update({
      stockQuantity: 23,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("barItems").get());

  // SessionRecord create & orderBy query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").set(
      validSessionRecordPayload(ALICE_UID, created)
    )
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").orderBy("completedAt", "desc").limit(100).get()
  );

  // SessionRecord is immutable (update must fail)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").update({
      totalCostDa: 9999,
    })
  );

  // SessionRecord math invariant: totalCostDa must equal playCostDa + barCostDa
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_bad").set({
      ...validSessionRecordPayload(ALICE_UID, created),
      totalCostDa: 999,
    })
  );

  // Cross-user isolation on sessions & barItems
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("barItems").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sessions").get());
});
