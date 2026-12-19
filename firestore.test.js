const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_teacher_1";
const BOB_UID = "bob_teacher_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("standards").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .set({
        userId: ALICE_UID,
        name: "Science 12th",
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, update, and list profile and class data; shadow/id/future-ts rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const now = new Date(Date.now() - 1000);

  // Profile create + update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Prof. Sharma",
      schoolName: "St. Xavier High",
      email: "sharma@example.com",
      themeMode: "LIGHT",
      starterSeeded: true,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Dr. Sharma",
      themeMode: "DARK",
      updatedAt: now,
    })
  );
  // Reject listing /users
  await assertFails(aliceDb.collection("users").get());
  // Reject shadow field on profile
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: now,
    })
  );

  // Standard create + update + list
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .set({
        userId: ALICE_UID,
        name: "Science 12th",
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("standards").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .update({
        name: "Science 12th A",
        updatedAt: now,
      })
  );
  // Reject extra @DocumentId field `id`
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_bad")
      .set({
        id: "std_bad",
        userId: ALICE_UID,
        name: "Bad",
        createdAt: past,
        updatedAt: past,
      })
  );
  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_future")
      .set({
        userId: ALICE_UID,
        name: "Future",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: past,
      })
  );

  // Subject create
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("sub_phy")
      .set({
        userId: ALICE_UID,
        standardId: "std_1",
        name: "Physics",
        maxMarks: 100,
        sortOrder: 0,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Student create + update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .set({
        userId: ALICE_UID,
        standardId: "std_1",
        name: "Aarav Patel",
        subjectIds: ["sub_phy"],
        rollOrder: 1,
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .update({
        name: "Aarav K. Patel",
        subjectIds: ["sub_phy"],
        updatedAt: now,
      })
  );

  // Attendance sheet create + update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("attendance")
      .doc("att_1")
      .set({
        userId: ALICE_UID,
        standardId: "std_1",
        title: "Daily Test Attendance",
        subjectName: "Physics",
        date: "2026-12-18",
        records: { stu_1: "P" },
        createdAt: past,
        updatedAt: past,
      })
  );

  // Test marks poster create + update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tests")
      .doc("test_1")
      .set({
        userId: ALICE_UID,
        standardId: "std_1",
        className: "Science 12th",
        testName: "Unit Test 1",
        date: "2026-12-18",
        subjectMaxMarks: { sub_phy: 100 },
        marks: { sub_phy__stu_1: "86" },
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tests")
      .doc("test_1")
      .update({
        marks: { sub_phy__stu_1: "A" },
        updatedAt: now,
      })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 5000);
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      schoolName: "School A",
      themeMode: "SYSTEM",
      starterSeeded: true,
      createdAt: past,
      updatedAt: past,
    });
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .set({
        userId: ALICE_UID,
        name: "Science 12th",
        createdAt: past,
        updatedAt: past,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("standards").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .update({
        name: "Hijacked",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("standards")
      .doc("std_1")
      .delete()
  );
});

test("Immutable fields and invalid bounds are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .set({
        userId: ALICE_UID,
        standardId: "std_1",
        name: "Diya",
        subjectIds: [],
        rollOrder: 1,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Cannot change standardId or createdAt
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .update({
        standardId: "std_2",
        updatedAt: now,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .update({
        createdAt: now,
        updatedAt: now,
      })
  );
  // Empty name blocked
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("stu_1")
      .update({
        name: "",
        updatedAt: now,
      })
  );
});
