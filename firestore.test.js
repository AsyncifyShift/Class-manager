const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const crypto = require("node:crypto");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "teacher_alice";
const BOB_UID = "teacher_bob";
const PARENT_UID = "parent_viewer";

function accessKey(customId, pin) {
  return crypto.createHash("sha256").update(`${customId.trim().toUpperCase()}:${pin.trim()}`).digest("hex");
}

const SAMPLE_KEY = accessKey("SC12-001", "482910");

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

const OWNER_EMAIL = "xdshorts46@gmail.com";

function ownerContext() {
  return testEnv.authenticatedContext(ALICE_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  });
}

function nonOwnerContext(uid = BOB_UID, email = "other@example.com") {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
  });
}

test("Unauthenticated users cannot read private data, list parentReports, or write anything", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("students").get());
  await assertFails(unauth.collection("parentReports").get());
  await assertFails(unauth.collection("parentReports").doc("SC12-001").get());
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
  await assertFails(
    unauth.collection("parentReports").doc(SAMPLE_KEY).set({
      ownerId: ALICE_UID,
      customId: "SC12-001",
      studentName: "Tampered",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      totalFees: 0,
      paidFees: 0,
      feeDueDate: "",
      teacherRemarks: "",
      attendanceEntries: [],
      testEntries: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Only verified owner email can manage private profile and students", async () => {
  const alice = ownerContext().firestore();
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
      parentPin: "482910",
      teacherRemarks: "Strong progress in Physics.",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
      paidFees: 3500,
      teacherRemarks: "Excellent work in Unit Test 2!",
      updatedAt: updated,
    })
  );

  // Reject invalid PIN format (letters or too short)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
      parentPin: "12",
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

  // Reject unverified owner email even with same email string
  const unverifiedOwner = testEnv.authenticatedContext(ALICE_UID, {
    email: OWNER_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(unverifiedOwner.collection("users").doc(ALICE_UID).collection("students").get());

  // Reject non-owner Google account even writing under their own UID
  const bob = nonOwnerContext().firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("students").doc("stu_1").update({
    name: "Hijacked",
    updatedAt: updated,
  }));
  await assertFails(
    bob.collection("users").doc(BOB_UID).collection("standards").doc("std_b").set({
      userId: BOB_UID,
      name: "Unauthorized Class",
      createdAtMillis: 1000,
      updatedAtMillis: 1000,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Parent report allows single-doc SHA-256 get without sign-in, blocks listing, and restricts writes to verified owner", async () => {
  const alice = ownerContext().firestore();
  const unauthParent = testEnv.unauthenticatedContext().firestore();
  const otherSignedIn = nonOwnerContext(PARENT_UID, "parent@example.com").firestore();
  const bob = nonOwnerContext().firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection("parentReports").doc(SAMPLE_KEY).set({
      ownerId: ALICE_UID,
      customId: "SC12-001",
      studentName: "Aarav Patel",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      totalFees: 5000,
      paidFees: 2000,
      feeDueDate: "2026-12-31",
      teacherRemarks: "Consistent attendance and effort.",
      attendanceEntries: [{ title: "Unit 1", subjectName: "Physics", date: "2026-12-19", status: "P" }],
      testEntries: [{ testName: "Test 1", date: "2026-12-19", totalObtained: 45, totalMax: 50, rows: [] }],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Parent without Google Sign-In can fetch exact SHA-256 accessKey report
  await assertSucceeds(unauthParent.collection("parentReports").doc(SAMPLE_KEY).get());
  // Reject non-hashed plain customId lookup
  await assertFails(unauthParent.collection("parentReports").doc("SC12-001").get());
  // Nobody can list/scrape all student reports
  await assertFails(unauthParent.collection("parentReports").get());
  await assertFails(otherSignedIn.collection("parentReports").get());
  await assertFails(alice.collection("parentReports").get());
  // Parent or non-owner teacher cannot edit or delete
  await assertFails(unauthParent.collection("parentReports").doc(SAMPLE_KEY).update({ paidFees: 5000, updatedAt: updated }));
  await assertFails(otherSignedIn.collection("parentReports").doc(SAMPLE_KEY).update({ paidFees: 5000, updatedAt: updated }));
  await assertFails(bob.collection("parentReports").doc(SAMPLE_KEY).delete());
  // Reject phone PII or plaintext PIN in parentReports
  await assertFails(
    alice.collection("parentReports").doc(accessKey("SC12-002", "112233")).set({
      ownerId: ALICE_UID,
      customId: "SC12-002",
      studentName: "Test",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      parentPhone: "9876543210",
      totalFees: 0,
      paidFees: 0,
      feeDueDate: "",
      teacherRemarks: "",
      attendanceEntries: [],
      testEntries: [],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    alice.collection("parentReports").doc(accessKey("SC12-003", "112233")).set({
      ownerId: ALICE_UID,
      customId: "SC12-003",
      studentName: "Test",
      standardName: "Science 12th",
      schoolName: "Educate Academy",
      parentPin: "112233",
      totalFees: 0,
      paidFees: 0,
      feeDueDate: "",
      teacherRemarks: "",
      attendanceEntries: [],
      testEntries: [],
      createdAt: created,
      updatedAt: created,
    })
  );
});
