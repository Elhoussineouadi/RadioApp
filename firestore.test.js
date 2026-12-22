const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "uid_admin";
const DOCTOR_UID = "uid_doctor";
const SECRETARY_UID = "uid_secretary";
const TECH_UID = "uid_technician";
const VIEWER_UID = "uid_viewer";
const OUTSIDER_UID = "uid_outsider";
const WS_ID = "ws_rt_main";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowMinus(ms = 2000) {
  return new Date(Date.now() - ms);
}

function validPatientPayload(uid, timestamp = nowMinus(5000)) {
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

function validTreatmentPayload(uid, patientId, timestamp = nowMinus(5000)) {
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
  timestamp = nowMinus(5000)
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

async function seedWorkspaceWithRoles() {
  const ts = nowMinus(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WS_ID).set({
      name: "Service Radiothérapie",
      ownerUid: ADMIN_UID,
      ownerEmail: "admin@chu.ma",
      createdAt: ts,
      updatedAt: ts,
    });
    const members = [
      [ADMIN_UID, "admin@chu.ma", "Dr. Admin", "ADMIN"],
      [DOCTOR_UID, "doctor@chu.ma", "Dr. Karim", "DOCTOR"],
      [SECRETARY_UID, "sec@chu.ma", "Amina Sec", "SECRETARY"],
      [TECH_UID, "tech@chu.ma", "Youssef Manip", "TECHNICIAN"],
      [VIEWER_UID, "viewer@chu.ma", "Observateur", "VIEWER"],
    ];
    for (const [uid, email, displayName, role] of members) {
      await db
        .collection("workspaces")
        .doc(WS_ID)
        .collection("members")
        .doc(uid)
        .set({
          uid,
          email,
          displayName,
          role,
          inviteId: "",
          joinedAt: ts,
          updatedAt: ts,
        });
    }
    await db
      .collection("workspaces")
      .doc(WS_ID)
      .collection("patients")
      .doc("pat_1")
      .set(validPatientPayload(ADMIN_UID, ts));
    await db
      .collection("workspaces")
      .doc(WS_ID)
      .collection("treatments")
      .doc("tr_1")
      .set(validTreatmentPayload(DOCTOR_UID, "pat_1", ts));
    await db
      .collection("workspaces")
      .doc(WS_ID)
      .collection("appointments")
      .doc("rdv_1")
      .set(validAppointmentPayload(SECRETARY_UID, "pat_1", "tr_1", ts));
  });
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

test("Legacy user-scoped patients/treatments/appointments stay isolated", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const ts = nowMinus(5000);

  await assertSucceeds(
    adminDb
      .collection("users")
      .doc(ADMIN_UID)
      .collection("patients")
      .doc("pat_legacy")
      .set(validPatientPayload(ADMIN_UID, ts))
  );
  await assertFails(
    outsiderDb.collection("users").doc(ADMIN_UID).collection("patients").get()
  );
});

test("Admin can bootstrap workspace and invite verified team member; spoofed/self-assigned role rejected", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "admin@chu.ma",
      email_verified: true,
    })
    .firestore();
  const ts = nowMinus(5000);

  // Create workspace
  await assertSucceeds(
    adminDb.collection("workspaces").doc("ws_new").set({
      name: "Unité RT Rabat",
      ownerUid: ADMIN_UID,
      ownerEmail: "admin@chu.ma",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bootstrap creator as ADMIN
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc(ADMIN_UID)
      .set({
        uid: ADMIN_UID,
        email: "admin@chu.ma",
        displayName: "Dr. Admin",
        role: "ADMIN",
        inviteId: "",
        joinedAt: ts,
        updatedAt: ts,
      })
  );

  // Admin creates SECRETARY invite
  await assertSucceeds(
    adminDb.collection("workspaceInvites").doc("inv_sec_1").set({
      workspaceId: "ws_new",
      workspaceName: "Unité RT Rabat",
      workspaceOwnerUid: ADMIN_UID,
      email: "amina@chu.ma",
      role: "SECRETARY",
      status: "PENDING",
      invitedByUid: ADMIN_UID,
      invitedByName: "Dr. Admin",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unverified email CANNOT discover or accept invite
  const unverifiedDb = testEnv
    .authenticatedContext("uid_unverified", {
      email: "amina@chu.ma",
      email_verified: false,
    })
    .firestore();
  await assertFails(
    unverifiedDb.collection("workspaceInvites").doc("inv_sec_1").get()
  );
  await assertFails(
    unverifiedDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc("uid_unverified")
      .set({
        uid: "uid_unverified",
        email: "amina@chu.ma",
        displayName: "Fake",
        role: "SECRETARY",
        inviteId: "inv_sec_1",
        joinedAt: nowMinus(1000),
        updatedAt: nowMinus(1000),
      })
  );

  // Verified invitee CAN discover invite, CANNOT escalate role to ADMIN
  const secDb = testEnv
    .authenticatedContext(SECRETARY_UID, {
      email: "amina@chu.ma",
      email_verified: true,
    })
    .firestore();
  await assertSucceeds(
    secDb
      .collection("workspaceInvites")
      .where("email", "==", "amina@chu.ma")
      .get()
  );
  await assertFails(
    secDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc(SECRETARY_UID)
      .set({
        uid: SECRETARY_UID,
        email: "amina@chu.ma",
        displayName: "Amina",
        role: "ADMIN", // escalation attempt
        inviteId: "inv_sec_1",
        joinedAt: nowMinus(1000),
        updatedAt: nowMinus(1000),
      })
  );

  // Verified invitee CAN join with matching SECRETARY role and mark invite ACCEPTED
  await assertSucceeds(
    secDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc(SECRETARY_UID)
      .set({
        uid: SECRETARY_UID,
        email: "amina@chu.ma",
        displayName: "Amina",
        role: "SECRETARY",
        inviteId: "inv_sec_1",
        joinedAt: nowMinus(1000),
        updatedAt: nowMinus(1000),
      })
  );
  await assertSucceeds(
    secDb.collection("workspaceInvites").doc("inv_sec_1").update({
      status: "ACCEPTED",
      updatedAt: nowMinus(500),
    })
  );

  // Secretary cannot update own role to ADMIN
  await assertFails(
    secDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc(SECRETARY_UID)
      .update({
        role: "ADMIN",
        updatedAt: nowMinus(200),
      })
  );

  // Outsider cannot read workspace or create self as member
  const outsiderDb = testEnv
    .authenticatedContext(OUTSIDER_UID, {
      email: "outsider@evil.com",
      email_verified: true,
    })
    .firestore();
  await assertFails(outsiderDb.collection("workspaces").doc("ws_new").get());
  await assertFails(
    outsiderDb
      .collection("workspaces")
      .doc("ws_new")
      .collection("members")
      .doc(OUTSIDER_UID)
      .set({
        uid: OUTSIDER_UID,
        email: "outsider@evil.com",
        displayName: "Evil",
        role: "ADMIN",
        inviteId: "",
        joinedAt: nowMinus(1000),
        updatedAt: nowMinus(1000),
      })
  );
});

test("RBAC matrix enforced across ADMIN, DOCTOR, SECRETARY, TECHNICIAN, VIEWER, and OUTSIDER", async () => {
  await seedWorkspaceWithRoles();

  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const doctorDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const secDb = testEnv.authenticatedContext(SECRETARY_UID).firestore();
  const techDb = testEnv.authenticatedContext(TECH_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  const wsRef = (db) => db.collection("workspaces").doc(WS_ID);

  // ── READ (all members allowed, outsider rejected) ──────────────────────────
  for (const db of [adminDb, doctorDb, secDb, techDb, viewerDb]) {
    await assertSucceeds(wsRef(db).collection("patients").get());
    await assertSucceeds(wsRef(db).collection("treatments").get());
    await assertSucceeds(wsRef(db).collection("appointments").get());
    await assertSucceeds(wsRef(db).collection("members").get());
  }
  await assertFails(wsRef(outsiderDb).collection("patients").get());
  await assertFails(wsRef(outsiderDb).collection("treatments").get());
  await assertFails(wsRef(outsiderDb).collection("appointments").get());
  await assertFails(wsRef(outsiderDb).collection("members").get());

  // ── PATIENTS (create/edit: ADMIN/DOCTOR/SECRETARY; delete: ADMIN only) ────
  await assertSucceeds(
    wsRef(secDb)
      .collection("patients")
      .doc("pat_sec")
      .set(validPatientPayload(SECRETARY_UID))
  );
  await assertSucceeds(
    wsRef(doctorDb).collection("patients").doc("pat_1").update({
      careStage: "SUIVI",
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(
    wsRef(techDb)
      .collection("patients")
      .doc("pat_tech")
      .set(validPatientPayload(TECH_UID))
  );
  await assertFails(
    wsRef(viewerDb).collection("patients").doc("pat_1").update({
      notes: "hack",
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(wsRef(doctorDb).collection("patients").doc("pat_sec").delete());
  await assertFails(wsRef(secDb).collection("patients").doc("pat_sec").delete());
  await assertSucceeds(wsRef(adminDb).collection("patients").doc("pat_sec").delete());

  // ── TREATMENTS (create/protocol edit: ADMIN/DOCTOR; +1 session: +TECH/SEC; delete: ADMIN)
  await assertSucceeds(
    wsRef(doctorDb)
      .collection("treatments")
      .doc("tr_doc")
      .set(validTreatmentPayload(DOCTOR_UID, "pat_1"))
  );
  await assertFails(
    wsRef(secDb)
      .collection("treatments")
      .doc("tr_sec")
      .set(validTreatmentPayload(SECRETARY_UID, "pat_1"))
  );
  // Technician can log session progress
  await assertSucceeds(
    wsRef(techDb).collection("treatments").doc("tr_1").update({
      fractionsCompleted: 13,
      sessionDates: ["2026-12-01", "2026-12-02", "2026-12-22"],
      endDate: "2026-12-22",
      updatedAt: nowMinus(1000),
    })
  );
  // Technician CANNOT alter prescribed dose
  await assertFails(
    wsRef(techDb).collection("treatments").doc("tr_1").update({
      doseTotalGy: 70.0,
      updatedAt: nowMinus(1000),
    })
  );
  // Secretary CANNOT alter prescribed dose
  await assertFails(
    wsRef(secDb).collection("treatments").doc("tr_1").update({
      technique: "SBRT",
      updatedAt: nowMinus(1000),
    })
  );
  // Secretary CAN log +1 session linked to completed appointment
  await assertSucceeds(
    wsRef(secDb).collection("treatments").doc("tr_1").update({
      fractionsCompleted: 14,
      sessionDates: ["2026-12-01", "2026-12-02", "2026-12-22", "2026-12-23"],
      endDate: "2026-12-23",
      updatedAt: nowMinus(500),
    })
  );
  // Viewer cannot log sessions
  await assertFails(
    wsRef(viewerDb).collection("treatments").doc("tr_1").update({
      fractionsCompleted: 15,
      sessionDates: ["2026-12-01"],
      endDate: "2026-12-23",
      updatedAt: nowMinus(200),
    })
  );
  // Only ADMIN deletes treatment
  await assertFails(wsRef(doctorDb).collection("treatments").doc("tr_doc").delete());
  await assertSucceeds(wsRef(adminDb).collection("treatments").doc("tr_doc").delete());

  // ── APPOINTMENTS (CRUD: ADMIN/DOCTOR/SECRETARY; status: +TECH; VIEWER read-only)
  await assertSucceeds(
    wsRef(secDb)
      .collection("appointments")
      .doc("rdv_sec")
      .set(validAppointmentPayload(SECRETARY_UID, "pat_1", "tr_1"))
  );
  await assertSucceeds(
    wsRef(techDb).collection("appointments").doc("rdv_1").update({
      status: "ARRIVE",
      updatedAt: nowMinus(1000),
    })
  );
  // Tech CANNOT reschedule time/room
  await assertFails(
    wsRef(techDb).collection("appointments").doc("rdv_1").update({
      timeSlot: "15:00",
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(
    wsRef(techDb)
      .collection("appointments")
      .doc("rdv_tech")
      .set(validAppointmentPayload(TECH_UID, "pat_1", "tr_1"))
  );
  await assertFails(
    wsRef(techDb).collection("appointments").doc("rdv_sec").delete()
  );
  await assertSucceeds(
    wsRef(secDb).collection("appointments").doc("rdv_sec").delete()
  );

  // ── MEMBER MANAGEMENT (ADMIN only; owner protected) ────────────────────────
  await assertFails(
    wsRef(doctorDb).collection("members").doc(TECH_UID).update({
      role: "DOCTOR",
      updatedAt: nowMinus(1000),
    })
  );
  await assertSucceeds(
    wsRef(adminDb).collection("members").doc(VIEWER_UID).update({
      role: "TECHNICIAN",
      updatedAt: nowMinus(1000),
    })
  );
  // Owner cannot be demoted even by another update
  await assertFails(
    wsRef(adminDb).collection("members").doc(ADMIN_UID).update({
      role: "VIEWER",
      updatedAt: nowMinus(500),
    })
  );
  await assertSucceeds(
    wsRef(adminDb).collection("members").doc(VIEWER_UID).delete()
  );
  // Once removed, VIEWER immediately loses read access
  await assertFails(wsRef(viewerDb).collection("patients").get());
});

test("Strict field format validation rejects symbols/digits in names and non-digits in phones", async () => {
  await seedWorkspaceWithRoles();

  const secDb = testEnv.authenticatedContext(SECRETARY_UID).firestore();
  const docDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const wsRef = (db) => db.collection("workspaces").doc(WS_ID);

  // Valid accented/compound names + optional secondaryPhone (digits only)
  await assertSucceeds(
    wsRef(secDb)
      .collection("patients")
      .doc("pat_valid_2")
      .set({
        ...validPatientPayload(SECRETARY_UID),
        nom: "El Amrani",
        prenom: "Benoît Zohra",
        origine: "Fès Meknès",
        phone: "0661234567",
        secondaryPhone: "0522334455",
        dossierNumber: "RT-2026/099",
      })
  );

  // Updating secondaryPhone alone with digits succeeds; empty string clears it
  await assertSucceeds(
    wsRef(secDb).collection("patients").doc("pat_valid_2").update({
      secondaryPhone: "0677889900",
      updatedAt: nowMinus(1000),
    })
  );
  await assertSucceeds(
    wsRef(secDb).collection("patients").doc("pat_valid_2").update({
      secondaryPhone: "",
      updatedAt: nowMinus(500),
    })
  );

  // Invalid names: digits or symbols rejected
  for (const badName of ["Benali2", "Fatima@", "Ben-Ali", "Dr. Karim", "Nom!"]) {
    await assertFails(
      wsRef(secDb)
        .collection("patients")
        .doc("pat_bad_name")
        .set({
          ...validPatientPayload(SECRETARY_UID),
          nom: badName,
        })
    );
    await assertFails(
      wsRef(secDb)
        .collection("patients")
        .doc("pat_bad_prenom")
        .set({
          ...validPatientPayload(SECRETARY_UID),
          prenom: badName,
        })
    );
  }

  // Invalid origine: digits or symbols rejected
  await assertFails(
    wsRef(secDb)
      .collection("patients")
      .doc("pat_bad_orig")
      .set({
        ...validPatientPayload(SECRETARY_UID),
        origine: "Casablanca 20000",
      })
  );

  // Invalid primary/secondary phone: spaces, symbols, letters, or too short rejected
  for (const badPhone of ["06 61 23 45 67", "+212661234567", "0661abc567", "12345", "0661-234567"]) {
    await assertFails(
      wsRef(secDb)
        .collection("patients")
        .doc("pat_bad_phone")
        .set({
          ...validPatientPayload(SECRETARY_UID),
          phone: badPhone,
        })
    );
    await assertFails(
      wsRef(secDb).collection("patients").doc("pat_1").update({
        secondaryPhone: badPhone,
        updatedAt: nowMinus(1000),
      })
    );
  }

  // Invalid dossierNumber with illegal symbols
  await assertFails(
    wsRef(secDb).collection("patients").doc("pat_1").update({
      dossierNumber: "RT@2026#01",
      updatedAt: nowMinus(1000),
    })
  );

  // Treatment localisation/technique allow expected clinical chars ('/', '-') but reject illegal symbols
  await assertSucceeds(
    wsRef(docDb)
      .collection("treatments")
      .doc("tr_ok_chars")
      .set({
        ...validTreatmentPayload(DOCTOR_UID, "pat_1"),
        localisation: "ORL / Cavum",
        technique: "3D-CRT",
      })
  );
  await assertFails(
    wsRef(docDb)
      .collection("treatments")
      .doc("tr_bad_loc")
      .set({
        ...validTreatmentPayload(DOCTOR_UID, "pat_1"),
        localisation: "Sein@gauche!",
      })
  );
  await assertFails(
    wsRef(docDb)
      .collection("treatments")
      .doc("tr_bad_tech")
      .set({
        ...validTreatmentPayload(DOCTOR_UID, "pat_1"),
        technique: "VMAT$1",
      })
  );
});

test("Only Admin can configure workspace machines and timeSlots with strict validation", async () => {
  await seedWorkspaceWithRoles();

  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const secDb = testEnv.authenticatedContext(SECRETARY_UID).firestore();
  const docDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const wsRef = (db) => db.collection("workspaces").doc(WS_ID);

  // Admin can save valid machines and timeSlots
  await assertSucceeds(
    wsRef(adminDb).update({
      machines: ["Accélérateur 1 (LINAC 1)", "Accélérateur 2 (LINAC 2)", "Scanner Sim"],
      timeSlots: ["08:00", "08:30", "09:00", "14:00"],
      updatedAt: nowMinus(1000),
    })
  );

  // Non-admins cannot alter workspace schedule config
  for (const db of [secDb, docDb]) {
    await assertFails(
      wsRef(db).update({
        machines: ["LINAC Hack"],
        updatedAt: nowMinus(1000),
      })
    );
    await assertFails(
      wsRef(db).update({
        timeSlots: ["07:00"],
        updatedAt: nowMinus(1000),
      })
    );
  }

  // Invalid machine name or time slot rejected even for Admin
  await assertFails(
    wsRef(adminDb).update({
      machines: ["LINAC@1!"],
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(
    wsRef(adminDb).update({
      timeSlots: ["25:99"],
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(
    wsRef(adminDb).update({
      machines: [],
      updatedAt: nowMinus(1000),
    })
  );
});


