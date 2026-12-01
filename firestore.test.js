const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ADMIN_UID = "admin_789";
const ADMIN_EMAIL = "prabinkumarmahato800@gmail.com";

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

function makeValidUserPayload(uid, email = "alice@example.com", overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: "Alice",
    email,
    photoUrl: "https://example.com/photo.jpg",
    role: "user",
    plan: "free",
    status: "active",
    preferredLanguage: "auto",
    preferredVoice: "Female",
    dailyUsageCount: 0,
    lastActiveDate: "2026-12-01",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidAppConfigPayload(overrides = {}) {
  return {
    maintenanceMode: false,
    chatEnabled: true,
    voiceEnabled: true,
    imageGenEnabled: true,
    mathSolverEnabled: true,
    searchGroundingEnabled: true,
    highThinkingEnabled: true,
    defaultChatModel: "gemini-4-hydrogen",
    defaultImageModel: "gemini-nano-banana-2.1",
    freeDailyLimit: 50,
    premiumDailyLimit: 1000,
    announcementTitle: "Welcome to SmartAI",
    announcementBody: "Nepali and English AI Assistant is live!",
    announcementActive: true,
    updatedAt: new Date(Date.now() - 1000),
    ...overrides,
  };
}

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(makeValidUserPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("app_config").doc("global").get());
  await assertFails(unauthDb.collection("error_logs").get());
});

test("User profile creation, self-update, and privilege escalation prevention", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Cannot create profile with admin role, blocked/premium escalation, or wrong userId
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(
      makeValidUserPayload(ALICE_UID, "alice@example.com", { role: "admin" })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(
      makeValidUserPayload(ALICE_UID, "alice@example.com", { plan: "premium" })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set(
      makeValidUserPayload(BOB_UID, "alice@example.com")
    )
  );

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(makeValidUserPayload(ALICE_UID))
  );

  // Valid partial update of preferences succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "ne",
      preferredVoice: "Male",
      dailyUsageCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cannot escalate own role or plan via update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      plan: "premium",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Cannot list all users as non-admin
  await assertFails(aliceDb.collection("users").get());
});

test("Cross-user isolation for conversations, messages, and generated_images", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(makeValidUserPayload(ALICE_UID))
  );

  // Alice creates conversation & message
  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_1");

  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Nepali Translation",
      mode: "chat",
      language: "ne",
      lastMessagePreview: "नमस्ते!",
      messageCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice creates a human_talk mode conversation
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_human")
      .set({
        userId: ALICE_UID,
        title: "Human Talk Spanish",
        mode: "human_talk",
        language: "auto",
        lastMessagePreview: "¡Hola amigo!",
        messageCount: 1,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Reject ghost `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_2")
      .set({
        id: "conv_2",
        userId: ALICE_UID,
        title: "Bad Doc",
        mode: "chat",
        language: "en",
        lastMessagePreview: "",
        messageCount: 0,
        createdAt: now,
        updatedAt: now,
      })
  );

  const msgRef = convRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      role: "model",
      text: "नमस्ते! म तपाईंलाई कसरी मद्दत गर्न सक्छु?",
      hasImage: false,
      rating: 0,
      modelUsed: "gemini-4-hydrogen",
      searchSources: ["https://example.com"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update of message rating succeeds
  await assertSucceeds(
    msgRef.update({
      rating: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice lists her conversations and messages
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertSucceeds(convRef.collection("messages").get());

  // Bob cannot read, list, create, or delete Alice's data
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).get().then(() => bobDb.collection("users").doc(ALICE_UID).get()));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("generated_images").doc("img_1").set({
      userId: ALICE_UID,
      prompt: "Spoof",
      style: "3D",
      quality: "1K",
      aspectRatio: "1:1",
      modelUsed: "gemini-nano-banana-2.1",
      localPath: "/tmp/a.png",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice saves a generated image
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("generated_images").doc("img_1").set({
      userId: ALICE_UID,
      prompt: "Lord Shiva in the Himalayas",
      style: "Cinematic",
      quality: "2K",
      aspectRatio: "16:9",
      modelUsed: "gemini-3-pro-image-preview",
      localPath: "/data/user/0/app/files/img_1.png",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Admin RBAC: spoofed unverified admin email fails; verified admin succeeds", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext(BOB_UID, {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  const verifiedAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const regularUserDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Spoofed email with email_verified=false cannot write app_config or list users
  await assertFails(
    spoofedAdminDb.collection("app_config").doc("global").set(makeValidAppConfigPayload())
  );
  await assertFails(spoofedAdminDb.collection("users").get());
  await assertFails(spoofedAdminDb.collection("error_logs").get());

  // Regular user cannot write app_config
  await assertFails(
    regularUserDb.collection("app_config").doc("global").set(makeValidAppConfigPayload())
  );

  // Verified admin can write & update app_config, list users, block user, and read error_logs
  await assertSucceeds(
    verifiedAdminDb.collection("app_config").doc("global").set(makeValidAppConfigPayload())
  );
  await assertSucceeds(regularUserDb.collection("app_config").doc("global").get());

  await assertSucceeds(
    regularUserDb.collection("users").doc(ALICE_UID).set(makeValidUserPayload(ALICE_UID))
  );
  await assertSucceeds(verifiedAdminDb.collection("users").get());
  await assertSucceeds(
    verifiedAdminDb.collection("users").doc(ALICE_UID).update({
      status: "blocked",
      plan: "premium",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Regular user can create own error_log / feedback, only admin can list
  await assertSucceeds(
    regularUserDb.collection("error_logs").doc("log_1").set({
      userId: ALICE_UID,
      category: "feedback",
      message: "Great Nepali voice support!",
      rating: 5,
      screen: "ProfileScreen",
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(regularUserDb.collection("error_logs").get());
  await assertSucceeds(verifiedAdminDb.collection("error_logs").get());
});
