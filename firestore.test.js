const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "teacher_alice";
const BOB_UID = "teacher_bob";
const PARENT_UID = "parent_viewer";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any teacher or parent data", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("students").get());
  await assertFails(unauth.collection("parentReports").doc("SC12-001").get());
  await assertFails(unauth.collection("parentReports").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("standards").doc("std_1").set({
      userId: ALICE_UID,
      name: "Science 12th",
      createdAtMillis: 1000,
      updatedAtMillis: 1000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Owner can manage private profile, standards, students, attendance, and tests", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("profile").doc("main").set({
      userId: ALICE_UID,
      displayName: "Teacher",
      schoolName: "Educate Academy",
      themeMode: "SYSTEM",
      starterSeeded: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").set({
      userId: ALICE_UID,
      standardId: "std_1",
      name: "Aarav Patel",
      subjectIds: ["sub_1"],
      rollOrder: 1,
      parentPhone: "9876543210",
      totalFees: 5000,
      paidFees: 2000,
      feeDueDate: "2026-12-31",
      customId: "SC12-001",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
      paidFees: 3500,
      updatedAt: updated,
    })
  );

  // Reject ghost field / shadow write
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
      isAdmin: true,
      updatedAt: updated,
    })
  );

  // Reject future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
      paidFees: 4000,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject cross-user read and write
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
    name: "Hijacked",
    updatedAt: updated,
  }));
});

test("Parent report allows single-doc get for signed-in users but blocks listing and unauthorized edits", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const parent = testEnv.authenticatedContext(PARENT_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection("parentReports").doc("SC12-001").set({
      ownerId: ALICE_UID,
      customId: "SC12-001",
      studentName: "Aarav Patel",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      totalFees: 5000,
      paidFees: 2000,
      feeDueDate: "2026-12-31",
      attendanceEntries: [{ title: "Unit 1", subjectName: "Physics", date: "2026-12-19", status: "P" }],
      testEntries: [{ testName: "Test 1", date: "2026-12-19", totalObtained: 45, totalMax: 50, rows: [] }],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Parent can fetch exact Student ID report
  await assertSucceeds(parent.collection("parentReports").doc("SC12-001").get());
  // Nobody can list/scrape all student reports
  await assertFails(parent.collection("parentReports").get());
  await assertFails(alice.collection("parentReports").get());
  // Parent or other teacher cannot edit or delete
  await assertFails(parent.collection("parentReports").doc("SC12-001").update({ paidFees: 5000, updatedAt: updated }));
  await assertFails(bob.collection("parentReports").doc("SC12-001").delete());
  // Reject phone PII field in parentReports
  await assertFails(
    alice.collection("parentReports").doc("SC12-002").set({
      ownerId: ALICE_UID,
      customId: "SC12-002",
      studentName: "Test",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      parentPhone: "9876543210",
      totalFees: 0,
      paidFees: 0,
      feeDueDate: "",
      attendanceEntries: [],
      testEntries: [],
      createdAt: created,
      updatedAt: created,
    })
  );
});
