const {
  initializeTestEnvironment,
  assertFails,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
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

test("Default-deny rules block unauthenticated reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("bookmarks").get());
  await assertFails(unauthDb.collection("bookmarks").doc("b1").set({ title: "Test" }));
});

test("Default-deny rules block authenticated reads and writes because browser data is local-only", async () => {
  const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
  await assertFails(aliceDb.collection("users").doc("alice_123").get());
  await assertFails(aliceDb.collection("users").doc("alice_123").set({ name: "Alice" }));
});
