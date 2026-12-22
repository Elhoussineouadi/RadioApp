const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "secretary_alice_1";
const BOB_UID = "secretary_bob_2";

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
    phone: "0661234567",
    careStage: "EN_TRAITEMENT",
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

function validAppointmentPayload(
  uid,
  patientId,
  treatmentId = "",
  timestamp = new Date(Date.now() - 2000)
) {
  return {
    userId: uid,
    patientId,
    treatmentId,
    date: "2026-12-22",
    timeSlot: "09:30",
    type: "SEANCE",
    machineOrRoom: "Accélérateur 1 (LINAC 1)",
    status: "PLANIFIE",
    notes: "Vessie pleine 30 min avant",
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

test("Unauthenticated user cannot read or write patients, treatments, or appointments", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("patients").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("treatments").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("appointments").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appointments")
      .doc("rdv_1")
      .set(validAppointmentPayload(ALICE_UID, "pat_1"))
  );
});

test("Owner can CRUD patients including phone and careStage, and rejects invalid stage/ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const patRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("patients")
    .doc("pat_1");

  await assertSucceeds(patRef.set(validPatientPayload(ALICE_UID, created)));
  await assertSucceeds(
    patRef.update({
      nom: "Benali",
      prenom: "Fatima",
      origine: "Rabat",
      dossierNumber: "RT-2026-0142",
      phone: "0661998877",
      careStage: "SUIVI",
      notes: "Fin de traitement",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid careStage enum
  await assertFails(
    patRef.update({
      careStage: "INVALID_STAGE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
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

  await assertSucceeds(patRef.delete());
});

test("Owner can CRUD appointments linked to existing patient, update status, and rejects orphan/invalid time", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Orphan appointment fails when patient does not exist
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appointments")
      .doc("rdv_orphan")
      .set(validAppointmentPayload(ALICE_UID, "missing_pat", "", created))
  );

  // Create parent patient + treatment
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("patients")
      .doc("pat_1")
      .set(validPatientPayload(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("treatments")
      .doc("tr_1")
      .set(validTreatmentPayload(ALICE_UID, "pat_1", created))
  );

  const rdvRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("appointments")
    .doc("rdv_1");

  await assertSucceeds(
    rdvRef.set(validAppointmentPayload(ALICE_UID, "pat_1", "tr_1", created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("appointments").get()
  );

  // Action 1: Secretary quick status transition (PLANIFIE -> ARRIVE -> TERMINE)
  await assertSucceeds(
    rdvRef.update({
      status: "ARRIVE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    rdvRef.update({
      status: "TERMINE",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 2: Reschedule / edit appointment
  await assertSucceeds(
    rdvRef.update({
      treatmentId: "tr_1",
      date: "2026-12-23",
      timeSlot: "14:15",
      type: "CONTROLE",
      machineOrRoom: "Salle Consultation",
      status: "CONFIRME",
      notes: "Contrôle hebdomadaire",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject invalid timeSlot format
  await assertFails(
    rdvRef.update({
      timeSlot: "25:99",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject mutating immutable patientId
  await assertFails(
    rdvRef.update({
      patientId: "pat_other",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  await assertSucceeds(rdvRef.delete());
});

test("Cross-user isolation: Bob cannot read or mutate Alice's appointments", async () => {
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
      .collection("appointments")
      .doc("rdv_1")
      .set(validAppointmentPayload(ALICE_UID, "pat_1", "", created));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("appointments").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appointments")
      .doc("rdv_1")
      .update({
        status: "ANNULE",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appointments")
      .doc("rdv_1")
      .delete()
  );
});
