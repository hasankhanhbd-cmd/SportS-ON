const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes on users and favorites", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Unauth",
      preferredCategory: "ALL",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorites").doc("match_1").set({
      userId: ALICE_UID,
      matchKey: "match_1",
      matchTitle: "Arsenal vs Chelsea",
      league: "Premier League",
      category: "Football",
      team1Name: "Arsenal",
      team2Name: "Chelsea",
      note: "",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated owner: valid UserProfile create & partial update succeed; invalid or cross-user rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Fan",
      photoUrl: "https://example.com/avatar.png",
      preferredCategory: "LIVE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update on allowed mutable fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredCategory: "FOOTBALL",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredCategory: "CRICKET",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: FavoriteMatch CRUD & query alignment succeed; @DocumentId leakage and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Empty subcollection list must succeed for owner
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get());

  // Mirror Kotlin FavoriteMatch create payload (NO @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").set({
      userId: ALICE_UID,
      matchKey: "rec_match_01",
      matchTitle: "Real Madrid vs Barcelona",
      league: "La Liga",
      category: "Football",
      team1Name: "Real Madrid",
      team2Name: "Barcelona",
      note: "Watch 2nd half",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial note update matching Kotlin repository
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").update({
      note: "El Clasico tonight!",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get());

  // Reject @DocumentId `id` field inside body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_02").set({
      id: "rec_match_02",
      userId: ALICE_UID,
      matchKey: "rec_match_02",
      matchTitle: "India vs Australia",
      league: "ICC",
      category: "Cricket",
      team1Name: "India",
      team2Name: "Australia",
      note: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject oversized note (> 240 chars)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").update({
      note: "x".repeat(241),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject cross-user read, list, update, delete
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").update({
      note: "Tampered",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").delete());

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("rec_match_01").delete()
  );
});
