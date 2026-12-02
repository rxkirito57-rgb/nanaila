const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const firebaseCompatPath = require.resolve("firebase/compat/app", {
  paths: [__dirname, require.resolve("@firebase/rules-unit-testing")],
});
const firebase = require(firebaseCompatPath);
require(require.resolve("firebase/compat/firestore", {
  paths: [__dirname, require.resolve("@firebase/rules-unit-testing")],
}));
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

test("Unauthenticated user: denied access to all NANAILA collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      memoryEnabled: true,
      autoSpeakResponses: false,
      preferredLanguage: "auto",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get());
});

test("UserProfile: owner create, partial update, delete succeed; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      memoryEnabled: false,
      autoSpeakResponses: false,
      preferredLanguage: "auto",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update on memoryEnabled + updatedAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      memoryEnabled: true,
      preferredLanguage: "bn",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      memoryEnabled: false,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Bob cannot read or write Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice can delete her own profile
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
});

test("PersonalMemory: owner CRUD works; cross-user and invalid category/ID fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const memoriesRef = aliceDb.collection("users").doc(ALICE_UID).collection("memories");

  await assertSucceeds(
    memoriesRef.doc("mem_1").set({
      userId: ALICE_UID,
      content: "User prefers Bengali greetings",
      category: "preference",
      source: "auto",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(memoriesRef.get());

  await assertSucceeds(
    memoriesRef.doc("mem_1").update({
      content: "User prefers polite Bengali and English replies",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId 'id' leakage
  await assertFails(
    memoriesRef.doc("mem_2").set({
      id: "mem_2",
      userId: ALICE_UID,
      content: "Should fail",
      category: "fact",
      source: "manual",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid category
  await assertFails(
    memoriesRef.doc("mem_3").set({
      userId: ALICE_UID,
      content: "Bad category",
      category: "secret",
      source: "manual",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete());

  await assertSucceeds(memoriesRef.doc("mem_1").delete());
});

test("Conversations and Messages: owner CRUD & isolation enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");

  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Bengali Poetry Help",
      lastMessagePreview: "কেমন আছো নানাইলা?",
      languageHint: "bn",
      messageCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  const msgRef = convRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      text: "কেমন আছো নানাইলা?",
      status: "completed",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Model error reply with optional errorMessage
  const errMsgRef = convRef.collection("messages").doc("msg_2");
  await assertSucceeds(
    errMsgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "model",
      text: "Response failed",
      status: "error",
      errorMessage: "Timeout exceeded",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Retry an error message to completed and clear errorMessage using FieldValue.delete()
  await assertSucceeds(
    errMsgRef.update({
      text: "আমি ভালো আছি, ধন্যবাদ!",
      status: "completed",
      errorMessage: firebase.firestore.FieldValue.delete(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Role immutability on message update
  await assertFails(
    msgRef.update({
      role: "model",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot list Alice's conversations or messages
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get());

  // Owner cleanup
  await assertSucceeds(msgRef.delete());
  await assertSucceeds(errMsgRef.delete());
  await assertSucceeds(convRef.delete());
});
