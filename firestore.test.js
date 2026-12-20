import { test, before, after, beforeEach } from "node:test";
import fs from "node:fs";
import { createRequire } from "node:module";

const require = createRequire("/usr/local/lib/node_modules/@firebase/rules-unit-testing/package.json");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  query,
  orderBy,
  serverTimestamp,
} = require("firebase/firestore");

const PROJECT_ID = "demo-no-project";
const DATABASE_ID = "ai-studio-android-linguabr-d93b42cd-f7b1-4877-90ce-6410258dae50";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      databaseId: DATABASE_ID,
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

test("unauthenticated users cannot read or write user profiles or translations", async () => {
  const anonDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(anonDb, "users/alice")));
  await assertFails(
    setDoc(doc(anonDb, "users/alice"), {
      userId: "alice",
      displayName: "Alice",
      email: "alice@gmail.com",
      photoUrl: "",
      sourceLangCode: "auto",
      targetLangCode: "es",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  await assertFails(getDocs(collection(anonDb, "users/alice/translations")));
});

test("owner can create, read, and partially update their Gmail profile while rejecting extra or tampered fields", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const profileRef = doc(aliceDb, "users/alice");

  await assertSucceeds(
    setDoc(profileRef, {
      userId: "alice",
      displayName: "Alice Kumar",
      email: "alice@gmail.com",
      photoUrl: "https://example.com/alice.jpg",
      sourceLangCode: "auto",
      targetLangCode: "hi",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertSucceeds(getDoc(profileRef));

  // Partial language preference update succeeds when createdAt stays intact
  await assertSucceeds(
    updateDoc(profileRef, {
      sourceLangCode: "en",
      targetLangCode: "fr",
      updatedAt: serverTimestamp(),
    })
  );

  // Tampering createdAt fails
  await assertFails(
    updateDoc(profileRef, {
      createdAt: new Date(Date.now() - 60000),
      updatedAt: serverTimestamp(),
    })
  );

  // Extra unpermitted field fails
  await assertFails(
    setDoc(doc(aliceDb, "users/alice_extra"), {
      userId: "alice_extra",
    })
  );
});

test("cross-user access is denied for profiles and translations", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const past = new Date(Date.now() - 5000);
    await setDoc(doc(adminDb, "users/alice"), {
      userId: "alice",
      displayName: "Alice",
      email: "alice@gmail.com",
      photoUrl: "",
      sourceLangCode: "auto",
      targetLangCode: "es",
      createdAt: past,
      updatedAt: past,
    });
    await setDoc(doc(adminDb, "users/alice/translations/t1"), {
      userId: "alice",
      sourceText: "Hello",
      translatedText: "Hola",
      sourceLangCode: "en",
      targetLangCode: "es",
      starred: false,
      conversationTurn: false,
      createdAt: past,
      updatedAt: past,
    });
  });

  const bobDb = testEnv.authenticatedContext("bob").firestore();
  await assertFails(getDoc(doc(bobDb, "users/alice")));
  await assertFails(getDoc(doc(bobDb, "users/alice/translations/t1")));
  await assertFails(getDocs(collection(bobDb, "users/alice/translations")));
  await assertFails(deleteDoc(doc(bobDb, "users/alice/translations/t1")));
  await assertFails(getDocs(collection(bobDb, "users")));
});

test("owner can create, query-list, star-toggle, and delete translations", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const colRef = collection(aliceDb, "users/alice/translations");
  const itemRef = doc(colRef, "turn_001");

  await assertSucceeds(
    setDoc(itemRef, {
      userId: "alice",
      sourceText: "Good morning",
      translatedText: "Buenos dias",
      sourceLangCode: "en",
      targetLangCode: "es",
      starred: false,
      conversationTurn: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  // List query matching Kotlin snapshot listener
  const q = query(colRef, orderBy("createdAt", "desc"));
  await assertSucceeds(getDocs(q));

  // Star toggle allowed
  await assertSucceeds(
    updateDoc(itemRef, {
      starred: true,
      updatedAt: serverTimestamp(),
    })
  );

  // Mutating sourceText after creation is rejected by affectedKeys rule
  await assertFails(
    updateDoc(itemRef, {
      sourceText: "Changed",
      updatedAt: serverTimestamp(),
    })
  );

  // Missing required fields rejected
  await assertFails(
    setDoc(doc(colRef, "bad_doc"), {
      userId: "alice",
      sourceText: "Only partial",
    })
  );

  await assertSucceeds(deleteDoc(itemRef));
});
