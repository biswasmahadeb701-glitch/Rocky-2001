# Emergency Service Backend, RBAC, Webhook & Security Setup Guide

This document defines the server-side contracts required to connect the modular **Emergency Service** Android feature (`com.example.emergency.*`) without hardcoding secrets or compromising existing app functionality.

## 1. Preserved Existing Project Structure
- Existing Room database (`SubhomDatabase` v14) and `AppPreferences` are untouched.
- Existing `.github/workflows/` (`build-apk.yml`, `deploy.yml`, `expiry-monitor.yml`), `app/build.gradle.kts`, signing configs, and `.env.example` are preserved unchanged.
- Existing `whatsapp://` deep links, commission/delivery split engine, hosting/domain expiration monitor, website control center, and all previous routes remain fully functional.
- Emergency Service state lives in an isolated `DataStore` (`emergency_service_store`) with AES-256-GCM token encryption via Android Keystore (`SecureTokenStore`).

## 2. Backend API Endpoints (HTTPS Only)
All endpoints are mounted under the configured `websiteApiBaseUrl` (set in **Website Control Center → Security**):

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `POST` | `/api/auth/emergency/login` | Public | Verify password hash (`scrypt`/`argon2`). For public accounts, return `role: "public"` + normal `accessToken`. For Owner accounts, return `role: "owner"`, `emailMatched: true`, `passwordMatched: true`, `stepUpRequired: true`, and a short-lived single-use `challengeId` + `challengeNonce` (never an owner token yet). |
| `POST` | `/api/auth/owner/verify-step-up` | Challenge | Validate non-expired unused `challengeId`, live camera photograph (liveness + face match), and hardware ECDSA P-256 signature (`SHA256withECDSA`) over `challengeId|challengeNonce|photoSha256|photoCapturedAtEpochMs`. Return `verified: true`, `role: "owner"`, and short-lived `ownerAccessToken` ONLY when both checks pass; otherwise HTTP `401`/`403`. |
| `POST` | `/api/emergency/auth/register` | Public | Create profile (`businessName`, `email`, `password`, `deviceId`). Always assigns `role: "public"`. |
| `POST` | `/api/emergency/auth/forgot-password` | Public | Send time-limited, single-use email verification reset link. Always return generic `200` to prevent email enumeration. |
| `POST` | `/api/emergency/auth/logout` | Bearer | Revoke current session token server-side (`token_revoked_at`). |
| `GET` | `/api/emergency/auth/verify-owner` | Bearer | Re-verify current token, `role`, and `permissions`. Called after BiometricPrompt unlock or manual re-check. |
| `POST` | `/api/emergency/profile/photo` | Bearer | Validate MIME (`image/jpeg`, `image/png`, `image/webp`) and size (≤ 2 MB), upload to isolated per-account path `profiles/{accountKey}/{uuid}`, return HTTPS `profilePhotoUrl`. |
| `POST` | `/api/emergency/website/sync` | Owner Bearer | Push updated `businessName` / owner metadata to website webhook while keeping `domain` (`mahadebrajlakshibiswassubhom.com`) immutable. |
| `POST` | `/api/emergency/ownership/transfer` | Owner Bearer | Atomically transfer `owner` role to verified `newOwnerEmail`, revoke **all** previous owner tokens/sessions, append immutable audit row, preserve domain, trigger website sync webhook. |
| `POST` | `/api/emergency/backup/save` | Bearer | Save encrypted backup metadata snapshot (`businessName`, `email`, `profilePhotoUrl`, `role`, `permissionsCsv`, `immutableDomain`, `appVersionName`, `buildNumber`). |
| `POST` | `/api/emergency/backup/restore` | Bearer | Restore authorized account backup after fresh server authentication. Never grant `owner` from client payload. |

## 3. Owner Role & RBAC Configuration
- Seed the initial verified Owner account strictly on the backend database (never inside Android source code or APK resources).
- Public sign-ups must ALWAYS receive `role = 'public_user'` and `permissions = []`.
- Reject any client-supplied `role` or `permissions` fields on registration, profile updates, or backup restore.
- Verify every Owner mutation (`website/sync`, `ownership/transfer`, commissions, hosting/domain, website updates) using server-side middleware checking both:
  1. Valid, non-expired, non-revoked Bearer token.
  2. Current DB record `role === 'owner'` and required permission code.

## 4. Website Synchronization Webhook (`mahadebrajlakshibiswassubhom.com`)
When `POST /api/emergency/website/sync` or `POST /api/emergency/ownership/transfer` succeeds, the backend dispatches a signed HTTPS webhook to your website receiver:
- Header: `X-Subhom-Signature: sha256=<HMAC_SHA256(body, WEBSITE_WEBHOOK_SECRET)>`
- Header: `X-Subhom-Timestamp: <unix_epoch_seconds>` (reject replay older than 5 minutes)
- Payload:
  ```json
  {
    "event": "business.updated",
    "domain": "mahadebrajlakshibiswassubhom.com",
    "preserveDomain": true,
    "businessName": "Mahadeb Rajlakshi Biswas Subhom",
    "ownerEmail": "verified-owner@example.com",
    "profilePhotoUrl": "https://storage.example.com/profiles/...",
    "updatedAt": "2026-12-24T00:00:00Z"
  }
  ```
- Verify the HMAC signature using constant-time comparison before updating website branding/owner display metadata. Never alter DNS/domain mapping.

## 5. GitHub Actions Secrets & Server Environment Variables
Never commit `.env`, API tokens, signing keystores, or passwords to Git. Configure these only in **GitHub Repository Settings → Secrets and variables → Actions** and on your backend host:

- `KEYSTORE_BASE64` / `KEYSTORE_PATH` — Android upload keystore
- `STORE_PASSWORD` / `KEY_PASSWORD` — Keystore signing passwords
- `WEBSITE_API_BASE_URL` — Live HTTPS backend origin (e.g., `https://api.mahadebrajlakshibiswassubhom.com`)
- `WEBSITE_WEBHOOK_SECRET` — HMAC-SHA256 secret shared only between backend API and website webhook
- `JWT_SIGNING_SECRET` — Server-side token signing secret (rotate on compromise)
- `SMTP_HOST`, `SMTP_USER`, `SMTP_PASSWORD` — Email provider credentials for Forgot Password verification links
- `CLOUD_STORAGE_BUCKET` / storage credentials — Backend-only cloud storage access for profile photos

## 6. Biometric & Play Store Compliance Notes
- Gallery selection uses the zero-permission Android Photo Picker (`ActivityResultContracts.PickVisualMedia`).
- Camera capture requests `android.permission.CAMERA` strictly on user tap.
- Biometric unlock uses native Android `BiometricPrompt` (`BIOMETRIC_STRONG` on API 30+) to unlock a previously authenticated, non-expired, encrypted local session only — it **never** grants Owner/Admin rights without backend verification.

## 7. Two-Stage Owner Step-Up Contract & Verification Reference
The Android client uses zero hardcoded owner emails, passwords, reference photos, or local bypasses.

### A. `POST /api/auth/emergency/login`
Request:
```json
{
  "businessName": "SUBHOM ( M R B ) MARKET",
  "email": "user@example.com",
  "password": "********",
  "deviceId": "..."
}
```
Response (Public User):
```json
{
  "role": "public",
  "userId": "pub_...",
  "businessName": "SUBHOM ( M R B ) MARKET",
  "email": "user@example.com",
  "accessToken": "<short-lived-public-token>",
  "expiresAtEpochMs": 1790000000000
}
```
Response (Owner — NO `ownerAccessToken` returned yet):
```json
{
  "role": "owner",
  "businessName": "SUBHOM ( M R B ) MARKET",
  "email": "owner@example.com",
  "emailMatched": true,
  "passwordMatched": true,
  "stepUpRequired": true,
  "challengeId": "<uuid>",
  "challengeNonce": "<random-32-byte-hex>",
  "challengeExpiresAtEpochMs": 1790000300000
}
```

### B. `POST /api/auth/owner/verify-step-up`
Request:
```json
{
  "challengeId": "<uuid>",
  "mimeType": "image/jpeg",
  "imageBase64": "<fresh-live-camera-jpeg>",
  "photoSha256": "<hex>",
  "photoCapturedAtEpochMs": 1790000010000,
  "deviceKeyId": "<key-id>",
  "publicKeySpkiBase64": "<der-spki-ec-p256>",
  "signedPayload": "<challengeId>|<challengeNonce>|<photoSha256>|<photoCapturedAtEpochMs>",
  "biometricSignatureBase64": "<der-ecdsa-sha256-sig>",
  "biometricType": "BIOMETRIC_STRONG"
}
```
Server Verification Rules (Node/Express reference):
```js
import crypto from "node:crypto";

// 1. Atomically consume non-expired unused challengeId from Redis/DB (prevents replay)
// 2. Verify SHA-256 of decoded imageBase64 === photoSha256 and check photo freshness
// 3. Run liveness + face match against owner's server-side reference embedding
// 4. Verify Android Keystore EC P-256 signature against enrolled device public key:
const expectedPayload = `${challenge.id}|${challenge.nonce}|${photoSha256.toLowerCase()}|${photoCapturedAtEpochMs}`;
const publicKey = crypto.createPublicKey({
  key: Buffer.from(publicKeySpkiBase64, "base64"),
  format: "der",
  type: "spki",
});
const sigValid = crypto.verify(
  "sha256",
  Buffer.from(signedPayload, "utf8"),
  publicKey,
  Buffer.from(biometricSignatureBase64, "base64")
);
if (signedPayload !== expectedPayload || !sigValid || !faceMatchOk || !livenessOk) {
  return res.status(401).json({ verified: false, message: "Step-up verification failed." });
}
// 5. Return short-lived ownerAccessToken ONLY after both checks succeed:
return res.status(200).json({
  verified: true,
  role: "owner",
  ownerAccessToken,
  expiresAtEpochMs,
  permissions: owner.permissions,
  profilePhotoUrl: storedLivePhotoUrl,
});
```

