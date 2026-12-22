const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "clinician_alice_1";
const BOB_UID = "clinician_bob_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validPatientPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    nom: "Benali",
    prenom: "Fatima",
    origine: "Casablanca",
    dossierNumber: "RT-2026-0142",
    notes: "Patiente orientée par oncologie médicale",
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validTreatmentPayload(
  uid,
  patientId,
  timestamp = new Date(Date.now() - 2000)
) {
  return {
    userId: uid,
    patientId,
    localisation: "Sein gauche",
    technique: "VMAT",
    doseTotalGy: 50.0,
    fractionsCompleted: 12,
    fractionsPlanned: 25,
    startDate: "2026-12-01",
    endDate: "2026-12-22",
    sessionDates: ["2026-12-01", "2026-12-02"],
    notes: "6 MV, décubitus dorsal",
    createdAt: timestamp,
    updatedAt: timestamp,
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

test("Unauthenticated user cannot list, read, or write patients or treatments", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("patients").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .set(validPatientPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("treatments").get()
  );
});

test("Owner can create, list, update, and delete a valid patient", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const patRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("patients")
    .doc("pat_1");

  await assertSucceeds(patRef.set(validPatientPayload(ALICE_UID, created)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("patients").get()
  );

  // Partial update mirroring Kotlin PatientRepository.updatePatient
  await assertSucceeds(
    patRef.update({
      nom: "Benali-El Idrissi",
      prenom: "Fatima",
      origine: "Rabat",
      dossierNumber: "RT-2026-0142",
      notes: "Suivi hebdomadaire",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    patRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / @DocumentId 'id' field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_2")
      .set({
        ...validPatientPayload(ALICE_UID, created),
        id: "pat_2",
      })
  );

  // Reject future tampered timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_3")
      .set(validPatientPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  await assertSucceeds(patRef.delete());
});

test("Owner can create treatment only for existing patient, log fractions, and edit", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Orphan treatment rejected when parent patient does not exist
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("treatments")
      .doc("tr_orphan")
      .set(validTreatmentPayload(ALICE_UID, "missing_pat", created))
  );

  // Create parent patient first
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .set(validPatientPayload(ALICE_UID, created))
  );

  const trRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("treatments")
    .doc("tr_1");

  await assertSucceeds(
    trRef.set(validTreatmentPayload(ALICE_UID, "pat_1", created))
  );

  // List treatments succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("treatments").get()
  );

  // Action 1: Quick increment fraction + append session date
  await assertSucceeds(
    trRef.update({
      fractionsCompleted: 13,
      sessionDates: ["2026-12-01", "2026-12-02", "2026-12-22"],
      endDate: "2026-12-22",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject fractionsCompleted > fractionsPlanned
  await assertFails(
    trRef.update({
      fractionsCompleted: 26,
      sessionDates: ["2026-12-01"],
      endDate: "2026-12-22",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Full clinical edit
  await assertSucceeds(
    trRef.update({
      localisation: "Sein gauche + Aires ganglionnaires",
      technique: "IMRT",
      doseTotalGy: 60.0,
      fractionsCompleted: 15,
      fractionsPlanned: 30,
      startDate: "2026-12-01",
      endDate: "2026-12-22",
      sessionDates: ["2026-12-01", "2026-12-02", "2026-12-22"],
      notes: "Dose ajustée à 60 Gy",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject changing immutable patientId
  await assertFails(
    trRef.update({
      patientId: "pat_other",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid dose <= 0
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("treatments")
      .doc("tr_bad_dose")
      .set({
        ...validTreatmentPayload(ALICE_UID, "pat_1", created),
        doseTotalGy: 0,
      })
  );

  await assertSucceeds(trRef.delete());
});

test("Cross-user isolation: Bob cannot read, list, create, update, or delete Alice's records", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .set(validPatientPayload(ALICE_UID, created));
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("treatments")
      .doc("tr_1")
      .set(validTreatmentPayload(ALICE_UID, "pat_1", created));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("patients").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .update({
        nom: "Hijacked",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("treatments").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("treatments")
      .doc("tr_1")
      .delete()
  );
});
