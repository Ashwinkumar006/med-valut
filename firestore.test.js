const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_operator_01";
const BOB_UID = "bob_operator_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validMedicationPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "Epinephrine Auto-Injector 0.3mg",
    category: "EPINEPHRINE",
    sector: "SPACE",
    compartment: "Cryo-Bay A2",
    lotNumber: "LOT-2026-SP9",
    quantity: 4,
    expiryEpochMs: Date.now() + 86400000 * 120,
    expirationText: "2027-04-18",
    minTempC: 15.0,
    maxTempC: 25.0,
    maxGForce: 8.5,
    alertLeadDays: 30,
    detectionSource: "ML_OBJECT_OCR",
    scanConfidence: 0.94,
    status: "ACTIVE",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validTelemetryPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    sector: "MARINE",
    stationName: "Subsea Hull MedBay-1",
    temperatureC: 18.4,
    pressureHpa: 1013.2,
    humidityPct: 44.0,
    lightLux: 120.0,
    gForcePeak: 1.2,
    magneticUt: 45.5,
    stabilityScore: 96,
    excursionFlag: false,
    sensorMode: "HARDWARE_LIVE",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validStationPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    sector: "NUCLEAR",
    stationCode: "NUC-VAULT-01",
    stationName: "Reactor Shield Dispensary",
    minTempC: 10.0,
    maxTempC: 24.0,
    maxHumidityPct: 55.0,
    maxGForce: 4.0,
    minPressureHpa: 950.0,
    maxPressureHpa: 1060.0,
    alertLeadDays: 45,
    offlineModeEnabled: true,
    remoteSyncActive: true,
    createdAt: past,
    updatedAt: past,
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

test("Unauthenticated context is denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("medications").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("medications")
      .doc("med_1")
      .set(validMedicationPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("telemetry_snapshots")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vault_stations")
      .get()
  );
});

test("Owner can list empty user-scoped collections and create/update valid medication", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const medsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("medications");

  // Empty list query must succeed (no existing() dependency in allow list)
  await assertSucceeds(medsCol.get());

  // Create without optional fields (barcodeValue, notes omitted)
  await assertSucceeds(medsCol.doc("med_01").set(validMedicationPayload(ALICE_UID)));

  // Partial update of mutable fields succeeds
  await assertSucceeds(
    medsCol.doc("med_01").update({
      quantity: 3,
      status: "EXPIRING_SOON",
      notes: "Moved to secondary cold rack",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Quick quantity consume to terminal state CONSUMED succeeds
  await assertSucceeds(
    medsCol.doc("med_01").update({
      quantity: 0,
      status: "CONSUMED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: once CONSUMED, further updates are rejected
  await assertFails(
    medsCol.doc("med_01").update({
      quantity: 2,
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Medication validation rejects @DocumentId 'id', shadow fields, future timestamps, and invalid sector", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const medsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("medications");

  // Ghost / @DocumentId 'id' field rejected
  await assertFails(
    medsCol.doc("med_bad_id").set(validMedicationPayload(ALICE_UID, { id: "med_bad_id" }))
  );

  // Shadow field rejected
  await assertFails(
    medsCol.doc("med_shadow").set(validMedicationPayload(ALICE_UID, { isVerified: true }))
  );

  // Invalid sector rejected
  await assertFails(
    medsCol.doc("med_sector").set(validMedicationPayload(ALICE_UID, { sector: "DESERT" }))
  );

  // Future timestamp rejected
  await assertFails(
    medsCol
      .doc("med_future")
      .set(validMedicationPayload(ALICE_UID, { createdAt: new Date(Date.now() + 120000) }))
  );

  // Invalid path ID rejected
  await assertFails(
    medsCol.doc("bad id!@#").set(validMedicationPayload(ALICE_UID))
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's medications, telemetry, and stations", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("medications")
      .doc("alice_med")
      .set(validMedicationPayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("telemetry_snapshots")
      .doc("alice_snap")
      .set(validTelemetryPayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("vault_stations")
      .doc("alice_station")
      .set(validStationPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("medications").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("medications")
      .doc("alice_med")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("medications")
      .doc("alice_med")
      .update({ quantity: 0, status: "CONSUMED", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("telemetry_snapshots").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vault_stations").get()
  );
});

test("Telemetry snapshots are append-only and VaultStation supports create + partial update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const snapRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("telemetry_snapshots")
    .doc("snap_01");

  await assertSucceeds(
    snapRef.set(
      validTelemetryPayload(ALICE_UID, {
        excursionFlag: true,
        excursionReason: "G-Force spike > 4.0G",
      })
    )
  );
  // Telemetry update must fail (immutable audit log)
  await assertFails(snapRef.update({ stabilityScore: 100 }));

  const stationRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("vault_stations")
    .doc("station_nuc");

  await assertSucceeds(stationRef.set(validStationPayload(ALICE_UID)));
  await assertSucceeds(
    stationRef.update({
      alertLeadDays: 60,
      offlineModeEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Immutable userId / createdAt change must fail
  await assertFails(
    stationRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
