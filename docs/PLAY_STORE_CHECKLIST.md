# Google Play Publishing Checklist — SUBHOM ( M R B ) MARKET

Use this checklist before uploading your signed Android App Bundle (AAB) to Google Play Console.

**App Name:** SUBHOM ( M R B ) MARKET *(24 characters — within the 30-character limit)*  
**Package Name:** `com.aistudio.subhombazaar.mrbskx`  
**Current Codebase Version:** `1.0.46` (`versionCode`: `47`)  
**Owner Contact:** `biswasmahadeb701@gmail.com`

---

## 1. Release Build & Signing
- [ ] Configure your permanent **upload keystore** (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) via CI/environment secrets (never commit `.jks` or passwords to Git).
- [ ] Enroll in **Google Play App Signing** when creating the app in Play Console.
- [ ] Generate the release bundle using:
  ```bash
  ./gradlew :app:bundleRelease
  ```
- [ ] Register both your **upload key** and **Play App Signing key** SHA-1 and SHA-256 fingerprints in Firebase Console so Google Sign-In (`CredentialManager`) works in production installs.
- [ ] Change `firebase-appcheck-debug` in `app/build.gradle.kts` from `implementation(...)` to `debugImplementation(...)` so debug App Check providers are excluded from release AABs.

---

## 2. Permissions & Policy Compliance (Critical Pre-Check)
- [ ] **Review `REQUEST_INSTALL_PACKAGES`:** This permission is declared in `app/src/main/AndroidManifest.xml` for optional self-updates. Google Play classifies it as a **high-risk restricted permission** and rejects apps that distribute self-updaters on Play Store. Remove it for Play Store AAB builds (let Google Play manage updates).
- [ ] **Broad Storage Permissions:** Confirmed stripped via `tools:node="remove"` (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_EXTERNAL_STORAGE`). Keep using Android Photo Picker & SAF.
- [ ] **Location Access:** Confirm `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` are only requested in foreground on user interaction (no `ACCESS_BACKGROUND_LOCATION`).
- [ ] **Title & Metadata:** App name `SUBHOM ( M R B ) MARKET` is 24 characters with no emojis or promotional buzzwords. Note that Play Store metadata guidelines advise avoiding excessive ALL CAPS unless representing an established brand wordmark—have your brand documentation ready if reviewers ask.
- [ ] **No Internal Admin References in Public Listing:** Keep store descriptions, screenshots, and release notes strictly focused on customer shopping features (per `docs/PLAY_STORE_REVIEW_NOTES.md`).

---

## 3. Privacy Policy, Data Safety & App Content Forms
- [ ] Host `docs/PRIVACY_POLICY.md` publicly over HTTPS (no login wall) on `https://mahadebrajlakshibiswassubhom.com` (e.g., `/privacy-policy`) and submit the URL in **Play Console → Policy → App content → Privacy policy**.
- [ ] Complete **Play Console → Data safety** using [docs/GOOGLE_PLAY_DATA_SAFETY_NOTES.md](GOOGLE_PLAY_DATA_SAFETY_NOTES.md) as a reference; verify every answer matches the exact final AAB.
- [ ] Provide the **Account Deletion URL** (if requesting external web deletion alongside the in-app **Account → Delete Account** flow) in Play Console.
- [ ] Complete **App Access** instructions using [docs/PLAY_STORE_REVIEW_NOTES.md](PLAY_STORE_REVIEW_NOTES.md) and confirm `show_website_control` defaults to `false` during review.
- [ ] Complete **Content Rating (IARC)**, **Target Audience** (general audience, not directed to children under 13), **Ads Declaration** (No ads), and **Financial / News / Government Apps** declarations.

---

## 4. Store Listing Assets
- [ ] App icon (512 × 512 PNG, adaptive launcher icon already configured in `res/mipmap`).
- [ ] Feature graphic (1024 × 500 PNG).
- [ ] Phone screenshots (2–8 screenshots showing customer shopping, product details, cart/orders, and support — no admin screens).
- [ ] Short description (≤ 80 characters) and full description (≤ 4,000 characters), including the brand story if desired.
- [ ] Developer contact email (`biswasmahadeb701@gmail.com`) and website (`https://mahadebrajlakshibiswassubhom.com`).

---

## 5. Testing & Rollout
- [ ] Upload the signed AAB to the **Internal testing** track first and test:
  - Google Sign-In on a fresh install signed by Play App Signing.
  - Cloud Firestore read/write and RBAC denial for non-owner accounts.
  - Photo Picker, camera search, location fill, WhatsApp/email intents, and notification prompts.
  - Backup, safe merge, verify all backups, and one-click restore flow.
  - In-app **Delete Account** confirmation flow.
- [ ] Complete **Closed testing** requirements (if applicable to your Play Console account type) before promoting to **Production** via staged rollout.
- [ ] Monitor **Android vitals** (crashes, ANRs) and **Pre-launch report** issues after upload.

---

## 6. Secrets & Environment Hygiene
- [ ] Verify `.env` is ignored by Git and never committed.
- [ ] Store third-party build variables in AI Studio Secrets or GitHub Actions Secrets — never in `local.properties` or source code.
