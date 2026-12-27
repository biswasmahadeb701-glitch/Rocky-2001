import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, serverTimestamp } from "firebase/firestore";

const PROJECT_ID = "gen-lang-client-0767629848";
const DATABASE_ID = "ai-studio-android-rockysho-2a03649d-a6c4-4029-a4da-e580005d5513";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

test("unauthenticated users cannot read/write private collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(db, "users/alice")));
  await assertFails(setDoc(doc(db, "users/alice"), { role: "user" }));
  await assertFails(getDoc(doc(db, "emergency_lock_private/current")));
  await assertFails(getDoc(doc(db, "gst_bills/bill1")));
  await assertSucceeds(getDoc(doc(db, "public_website_status/current")));
  await assertSucceeds(getDoc(doc(db, "products/prod1")));
});

test("users can create own user doc with role=user but cannot escalate to admin", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  await assertSucceeds(
    setDoc(doc(aliceDb, "users/alice"), {
      role: "user",
      display_name: "Alice",
      email: "alice@example.com",
      updated_at: serverTimestamp(),
    })
  );
  await assertFails(
    setDoc(doc(aliceDb, "users/alice_bad"), {
      role: "admin",
      display_name: "Hacker",
    })
  );
  await assertFails(
    updateDoc(doc(aliceDb, "users/alice"), { role: "admin" })
  );
  await assertSucceeds(
    updateDoc(doc(aliceDb, "users/alice"), {
      display_name: "Alice Updated",
      updated_at: serverTimestamp(),
    })
  );
});

test("cross-user access to profiles is strictly denied", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  await assertSucceeds(
    setDoc(doc(aliceDb, "business_profiles/alice"), {
      user_id: "alice",
      gst_holder_name: "Alice Store",
      gst_number: "",
      profile_type: "business",
      gst_status: "Pending / No GST",
      config_version: 1,
      updated_at: serverTimestamp(),
    })
  );
  await assertFails(getDoc(doc(bobDb, "business_profiles/alice")));
  await assertFails(
    setDoc(doc(bobDb, "business_profiles/alice"), {
      user_id: "alice",
      gst_holder_name: "Spoofed",
      gst_number: "",
      profile_type: "business",
      gst_status: "Pending / No GST",
      config_version: 1,
      updated_at: serverTimestamp(),
    })
  );
});

test("refund_requests enforced by global app_config and product flag", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "app_config/remote"), { feature_product_refund: true });
    await setDoc(doc(db, "products/p_on"), { refund_enabled: true });
    await setDoc(doc(db, "products/p_off"), { refund_enabled: false });
  });
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  await assertSucceeds(
    setDoc(doc(aliceDb, "refund_requests/r1"), {
      user_id: "alice",
      product_id: "p_on",
      reason: "Damaged item",
      status: "requested",
      updated_at: serverTimestamp(),
    })
  );
  await assertFails(
    setDoc(doc(aliceDb, "refund_requests/r2"), {
      user_id: "alice",
      product_id: "p_off",
      reason: "Changed mind",
      status: "requested",
      updated_at: serverTimestamp(),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "app_config/remote"), { feature_product_refund: false });
  });
  await assertFails(
    setDoc(doc(aliceDb, "refund_requests/r3"), {
      user_id: "alice",
      product_id: "p_on",
      reason: "Global off",
      status: "requested",
      updated_at: serverTimestamp(),
    })
  );
});

test("admin-only public_website_status and emergency_lock_private reject regular users", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const adminDb = testEnv.authenticatedContext("owner", { role: "admin" }).firestore();
  await assertFails(
    setDoc(doc(aliceDb, "public_website_status/current"), {
      restricted: true,
      label: "Fake",
      updated_at: serverTimestamp(),
    })
  );
  await assertSucceeds(
    setDoc(doc(adminDb, "public_website_status/current"), {
      restricted: false,
      label: "Live",
      updated_at: serverTimestamp(),
    })
  );
});
