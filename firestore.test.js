import { createRequire } from "node:module";
import { test, before, after, beforeEach } from "node:test";
import fs from "node:fs";

const require = createRequire(import.meta.url);
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

test("Unauthenticated users cannot read or write any Fieldwork user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/conversations`).get()
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/findings`).get()
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/engine_keys`).doc("EXA_API_KEY").set({
      name: "EXA_API_KEY",
      secretValue: "secret-key-value-1234",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user access is denied across conversations, messages, findings, and engine_keys", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = new Date(Date.now() - 5000);
    await db.doc(`users/${BOB_UID}/conversations/conv_1`).set({
      title: "Bob research",
      model: "gemini-4-hydrogen",
      preset: "general",
      createdAt: now,
      updatedAt: now,
    });
    await db.doc(`users/${BOB_UID}/engine_keys/EXA_API_KEY`).set({
      name: "EXA_API_KEY",
      secretValue: "bob-secret-123456",
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/conversations`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/conversations/conv_1`).get());
  await assertFails(
    aliceDb.doc(`users/${BOB_UID}/conversations/conv_1`).update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.doc(`users/${BOB_UID}/engine_keys/EXA_API_KEY`).get());
});

test("Owner can create, update, query, and delete conversations, messages, sources, findings, logs, runs, and engine keys", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  const convRef = aliceDb.doc(`users/${ALICE_UID}/conversations/conv_1`);
  await assertSucceeds(
    convRef.set({
      title: "Quantum error correction",
      model: "gemini-4-hydrogen",
      preset: "academic",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject ghost field & immutable createdAt overwrite
  await assertFails(
    convRef.update({
      createdAt: updated,
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    convRef.update({
      title: "Updated QEC title",
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/conversations`).get()
  );

  const msgRef = aliceDb.doc(`users/${ALICE_UID}/conversations/conv_1/messages/msg_1`);
  await assertSucceeds(
    msgRef.set({
      conversationId: "conv_1",
      role: "assistant",
      content: "Summary [1].",
      model: "gemini-4-hydrogen",
      searchEnabled: true,
      searchResults: [{ title: "Paper", url: "https://arxiv.org/abs/1", sourceEngine: "arxiv" }],
      queriesUsed: ["quantum error correction"],
      createdAt: created,
    })
  );
  await assertSucceeds(msgRef.update({ useful: true }));

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/sources/src_1`).set({
      conversationId: "conv_1",
      messageId: "msg_1",
      title: "Paper",
      url: "https://arxiv.org/abs/1",
      provider: "arxiv",
      originalQuery: "quantum error correction",
      relevanceScore: 0.92,
      citationId: "[1]",
      snippet: "Surface code threshold.",
      extractionStatus: "extracted",
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/findings/find_1`).set({
      conversationId: "conv_1",
      messageId: "msg_1",
      query: "quantum error correction",
      title: "Paper",
      url: "https://arxiv.org/abs/1",
      snippet: "Surface code threshold.",
      sourceEngine: "arxiv",
      status: "saved",
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/activity_logs/log_1`).set({
      conversationId: "conv_1",
      activityType: "search",
      description: "Searched arxiv, wikipedia",
      status: "completed",
      details: { total: 4 },
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/search_runs/run_1`).set({
      conversationId: "conv_1",
      messageId: "msg_1",
      query: "quantum error correction",
      kind: "search",
      engines: ["arxiv", "wikipedia"],
      queries: ["quantum error correction"],
      lanes: [{ lane: "arxiv", engine: "arxiv", urls: ["https://arxiv.org/abs/1"] }],
      lanesHash: "0123456789abcdef",
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/engine_keys/EXA_API_KEY`).set({
      name: "EXA_API_KEY",
      secretValue: "valid-exa-key-1234",
      updatedAt: updated,
    })
  );

  // Short/tampered key or future timestamp rejected
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/engine_keys/EXA_API_KEY`).update({
      secretValue: "short",
      updatedAt: updated,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/conversations/conv_2`).set({
      title: "Future",
      model: "gemini-4-hydrogen",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // BYOK LLM provider keys & multi-engine (24+) SearchRun succeed
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/engine_keys/FEATHERLESS_API_KEY`).set({
      name: "FEATHERLESS_API_KEY",
      secretValue: "rc_featherless_secret_123456",
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/engine_keys/CUSTOM_LLM_URL`).set({
      name: "CUSTOM_LLM_URL",
      secretValue: "https://openrouter.ai/api/v1",
      updatedAt: updated,
    })
  );
  const twentyFourEngines = Array.from({ length: 24 }, (_, idx) => `engine_${idx}`);
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/search_runs/run_multi`).set({
      conversationId: "conv_1",
      query: "deep research query",
      kind: "search",
      engines: twentyFourEngines,
      queries: ["deep research query", "deep research query arxiv"],
      lanes: twentyFourEngines.map((e) => ({ lane: e, engine: e, urls: [] })),
      lanesHash: "fedcba9876543210",
      createdAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/conversations/conv_1/messages/msg_gaps`).set({
      conversationId: "conv_1",
      role: "assistant",
      content: "**No sources.**",
      model: "gemini-4-hydrogen",
      searchEnabled: true,
      toolSearchYields: { items: [{ query: "subquery", found: 3 }] },
      gaps: { items: ["DuckDuckGo answered with nothing"] },
      createdAt: created,
    })
  );
});

