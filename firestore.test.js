import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, serverTimestamp, Timestamp } from "firebase/firestore";

const PROJECT_ID = "gen-lang-client-0767629848";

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

test("unauthenticated users cannot read/write private collections or audit logs", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(db, "users/alice")));
  await assertFails(setDoc(doc(db, "users/alice"), { role: "user", display_name: "A", email: "a@x.com", updated_at: serverTimestamp() }));
  await assertFails(getDoc(doc(db, "emergency_lock_private/current")));
  await assertFails(getDoc(doc(db, "gst_bills/bill1")));
  await assertFails(getDoc(doc(db, "remote_sessions/s1")));
  await assertFails(getDoc(doc(db, "security_audit_logs/l1")));
  await assertSucceeds(getDoc(doc(db, "public_website_status/current")));
  await assertSucceeds(getDoc(doc(db, "products/prod1")));
});

test("users cannot escalate role, inject extra fields, or clear revocation", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  await assertSucceeds(
    setDoc(doc(aliceDb, "users/alice"), {
      role: "user",
      display_name: "Alice",
      email: "alice@example.com",
      updated_at: serverTimestamp(),
    })
  );
  // Extra privileged field blocked on create
  await assertFails(
    setDoc(doc(aliceDb, "users/alice_extra"), {
      role: "user",
      display_name: "Alice",
      email: "alice@example.com",
      isAdmin: true,
      updated_at: serverTimestamp(),
    })
  );
  // Direct admin escalation blocked
  await assertFails(
    setDoc(doc(aliceDb, "users/alice_bad"), {
      role: "admin",
      display_name: "Hacker",
      email: "h@example.com",
      updated_at: serverTimestamp(),
    })
  );
  await assertFails(
    updateDoc(doc(aliceDb, "users/alice"), { role: "admin" })
  );
  await assertFails(
    updateDoc(doc(aliceDb, "users/alice"), { disabled: false })
  );
  await assertSucceeds(
    updateDoc(doc(aliceDb, "users/alice"), {
      display_name: "Alice Updated",
      updated_at: serverTimestamp(),
    })
  );
});

test("disabled or revoked users are immediately denied protected access", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "users/revoked_user"), {
      role: "user",
      display_name: "Revoked",
      email: "revoked@example.com",
      disabled: true,
      updated_at: Timestamp.now(),
    });
    await setDoc(doc(ctx.firestore(), "app_config/remote"), {
      feature_product_refund: true,
      updated_at: Timestamp.now(),
    });
  });
  const revokedDb = testEnv.authenticatedContext("revoked_user").firestore();
  await assertFails(getDoc(doc(revokedDb, "users/revoked_user")));
  await assertFails(getDoc(doc(revokedDb, "app_config/remote")));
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

test("refund_requests enforced by global app_config, product flag, and strict schema", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "app_config/remote"), { feature_product_refund: true, updated_at: Timestamp.now() });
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
    setDoc(doc(aliceDb, "refund_requests/r_extra"), {
      user_id: "alice",
      product_id: "p_on",
      reason: "Tampered",
      status: "requested",
      approved_by: "self",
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
});

test("remote_sessions require explicit target-user consent and allow immediate revocation", async () => {
  const adminDb = testEnv.authenticatedContext("owner", { role: "owner" }).firestore();
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  const future = Timestamp.fromMillis(Date.now() + 30 * 60 * 1000);

  // Even an admin CANNOT silently create an active session without consent
  await assertFails(
    setDoc(doc(adminDb, "remote_sessions/rs_secret"), {
      user_id: "alice",
      controller_uid: "owner",
      controller_label: "Owner Support",
      purpose: "Troubleshoot order sync issue",
      allowed_actions: ["view_diagnostics"],
      consent_granted: true,
      status: "active",
      expires_at: future,
      updated_at: serverTimestamp(),
    })
  );

  // Valid pending consent request succeeds
  await assertSucceeds(
    setDoc(doc(adminDb, "remote_sessions/rs1"), {
      user_id: "alice",
      controller_uid: "owner",
      controller_label: "Owner Support",
      purpose: "Troubleshoot order sync issue",
      allowed_actions: ["view_diagnostics"],
      consent_granted: false,
      status: "pending_consent",
      expires_at: future,
      updated_at: serverTimestamp(),
    })
  );

  // Admin/controller CANNOT self-grant consent
  await assertFails(
    updateDoc(doc(adminDb, "remote_sessions/rs1"), {
      consent_granted: true,
      status: "active",
      updated_at: serverTimestamp(),
    })
  );

  // Unrelated user CANNOT read or approve
  await assertFails(getDoc(doc(bobDb, "remote_sessions/rs1")));
  await assertFails(
    updateDoc(doc(bobDb, "remote_sessions/rs1"), {
      consent_granted: true,
      status: "active",
      updated_at: serverTimestamp(),
    })
  );

  // Target user grants consent explicitly
  await assertSucceeds(
    updateDoc(doc(aliceDb, "remote_sessions/rs1"), {
      consent_granted: true,
      status: "active",
      updated_at: serverTimestamp(),
    })
  );

  // Target user immediately revokes the session
  await assertSucceeds(
    updateDoc(doc(aliceDb, "remote_sessions/rs1"), {
      consent_granted: false,
      status: "revoked",
      updated_at: serverTimestamp(),
    })
  );

  // Revoked session CANNOT be re-opened or deleted
  await assertFails(
    updateDoc(doc(aliceDb, "remote_sessions/rs1"), {
      consent_granted: true,
      status: "active",
      updated_at: serverTimestamp(),
    })
  );
  await assertFails(deleteDoc(doc(adminDb, "remote_sessions/rs1")));
});

test("security_audit_logs are append-only and tamper-proof", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  const adminDb = testEnv.authenticatedContext("owner", { role: "admin" }).firestore();

  await assertSucceeds(
    setDoc(doc(aliceDb, "security_audit_logs/log1"), {
      actor_uid: "alice",
      target_uid: "alice",
      action: "remote_session_revoked",
      outcome: "revoked",
      details: "User terminated active session immediately.",
      created_at: serverTimestamp(),
    })
  );
  // Spoofing another actor_uid is denied
  await assertFails(
    setDoc(doc(bobDb, "security_audit_logs/log_spoof"), {
      actor_uid: "alice",
      target_uid: "alice",
      action: "fake_action",
      outcome: "allowed",
      details: "Spoof attempt",
      created_at: serverTimestamp(),
    })
  );
  // Unrelated user cannot read; admin & target can read
  await assertFails(getDoc(doc(bobDb, "security_audit_logs/log1")));
  await assertSucceeds(getDoc(doc(aliceDb, "security_audit_logs/log1")));
  await assertSucceeds(getDoc(doc(adminDb, "security_audit_logs/log1")));
  // Nobody (not even admin) can update or delete audit logs
  await assertFails(updateDoc(doc(adminDb, "security_audit_logs/log1"), { details: "tampered" }));
  await assertFails(deleteDoc(doc(adminDb, "security_audit_logs/log1")));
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
