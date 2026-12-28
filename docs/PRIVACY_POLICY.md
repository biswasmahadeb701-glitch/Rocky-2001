# Privacy Policy — SUBHOM ( M R B ) MARKET

**App Name:** SUBHOM ( M R B ) MARKET  
**Package Name:** `com.aistudio.subhombazaar.mrbskx`  
**Operated By:** Mahadeb Rajlakshi Biswas Subhom  
**Effective Date:** December 28, 2026  
**Version:** 1.0.46 (`versionCode`: 47)  
**Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)  
**Contact Email:** [biswasmahadeb701@gmail.com](mailto:biswasmahadeb701@gmail.com)

---

## 1. Introduction

This Privacy Policy explains how **SUBHOM ( M R B ) MARKET** collects, uses, stores, protects, and deletes user information.

The application is operated by **Mahadeb Rajlakshi Biswas Subhom**, an initiative and business established in loving memory of our beloved grandparents. We respect your privacy and collect only the information needed to deliver the features you choose to use.

---

## 2. Information We Collect

Depending on the features you actively use, **SUBHOM ( M R B ) MARKET** may process the following categories of information:

### a. Personal & Account Information (Optional — when signing in or placing orders)
- **Google Sign-In Account Data:** Display name, email address, profile photo URL, and Firebase User ID (`uid`) via Android Credential Manager and Firebase Authentication.
- **Shopping & Order Details:** Name, shipping/delivery address, phone number, cart items, wishlist items, and order history you voluntarily enter or save.
- **Support Messages:** Information you choose to send when opening WhatsApp support, email (`mailto:`), or phone (`tel:`) intents.

### b. Optional Media, Camera & Audio (Only on explicit user action)
- **Photos / Videos (`CAMERA` or Android Photo Picker):** Only when you choose to upload product/listing media or use visual/camera search. We do **not** request broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`); media selection uses the zero-permission Android Photo Picker and Storage Access Framework (`OpenDocument`).
- **Voice / Microphone (`RECORD_AUDIO`):** Only when you activate audio recording inside the media studio or speech recognition features. Audio is processed only during the active session you initiate.

### c. Optional Location Information (Foreground only)
- **Approximate / Precise Location (`ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`):** Requested only in the foreground when you tap a location-assisted feature (such as helping fill a delivery address). The app does **not** request or collect background location (`ACCESS_BACKGROUND_LOCATION`).

### d. Device, Security & App Integrity Information
- **App Security & Integrity Tokens:** Firebase App Check tokens (reCAPTCHA / Play integrity verification) to protect backend services against abuse.
- **Security & Audit Logs:** Timestamps, action outcomes, and authentication verification records stored for account security, tamper detection, and role-based access enforcement.
- **Local App Preferences & Backups:** Stored locally on your device using Room (`subhom_bazaar_db`), DataStore (`subhom_bazaar_prefs`), and user-initiated local backup snapshots inside app-private storage (`DataProtection/`).

### e. Categories We Do NOT Collect
- We do **not** sell your personal information to third parties.
- We do **not** collect contacts, SMS messages, call logs, background location, or broad photo/video library access.
- We do **not** run third-party advertising SDKs or cross-app ad tracking.

---

## 3. How We Use Information

Information processed by the app is used solely to:
- Provide, authenticate, and maintain marketplace and account services.
- Save and synchronize your orders, cart, wishlist, and preferences.
- Fulfill optional user-initiated actions (such as visual search, media uploads, notifications, and WhatsApp/email support).
- Protect the application against unauthorized access, fraud, privilege escalation, and abuse.
- Support optional local backups, safe data merging, and user-initiated data restoration.
- Respond to customer support inquiries and legal or regulatory obligations.

---

## 4. Third-Party Services & SDKs

The application uses the following active services/libraries to operate core features:
- **Firebase Authentication** & **Android Credential Manager (Google Sign-In)** — user authentication.
- **Cloud Firestore (Firebase)** — cloud database storage and synchronization for authenticated users (`asia-south1` region).
- **Firebase AI Logic (Gemini)** — optional AI-assisted features where enabled.
- **Firebase App Check** — app integrity and backend abuse protection.
- **Coil** — image loading and caching.
- **AndroidX Room & DataStore** — local on-device storage and preferences.

Each third-party Google/Firebase service processes data according to Google's privacy policy and terms of service: [https://policies.google.com/privacy](https://policies.google.com/privacy).

---

## 5. Data Sharing & Disclosure

We do **not** sell, rent, or trade your personal information. Data may be disclosed only:
- **To Service Providers:** Google Firebase infrastructure solely to host authentication, database, security verification, and AI capabilities on our behalf.
- **When You Initiate External Actions:** When you explicitly tap to contact us via WhatsApp, email, or phone, the message you approve is passed to that app.
- **For Legal Compliance:** When required by law, court order, or valid governmental request, or to protect user safety and prevent fraud.

---

## 6. Data Security

We implement technical and organizational safeguards designed to protect your information:
- **Encryption in Transit:** All network communication uses HTTPS/TLS.
- **On-Device Secret Protection:** Sensitive tokens and configuration credentials are protected using Android Keystore-backed encryption (AES-256-GCM) and excluded from automatic cloud backups where appropriate.
- **Access Control:** Role-Based Access Control (RBAC) is enforced on the backend via Cloud Firestore Security Rules and authenticated tokens; regular customer accounts cannot perform restricted administrative actions.
- **Consent & Auditability:** Privileged/remote sessions require explicit user consent, display clear session status with immediate termination controls, and record tamper-evident audit logs.
- **Password / PIN Hashing:** Administrative unlock credentials use salted PBKDF2-HMAC-SHA256 hashing with rate-limiting protection.

No method of electronic transmission or storage is 100% secure, and we encourage users to keep their Android devices and Google accounts protected.

---

## 7. Data Retention & Account Deletion

- **Retention:** We retain account and order data only as long as your account remains active or as required to resolve disputes, maintain transaction records, or satisfy legal obligations.
- **In-App Account Deletion:** You can delete your account and personal data directly inside the app via **Account → Delete Account** (protected by a confirmation dialog).
- **Email Deletion Request:** You may also request deletion or a copy of your personal data at any time by emailing **[biswasmahadeb701@gmail.com](mailto:biswasmahadeb701@gmail.com)** from your registered email address with the subject line `"Data / Account Deletion Request — SUBHOM ( M R B ) MARKET"`. Verified requests are processed promptly.

---

## 8. Children's Privacy

**SUBHOM ( M R B ) MARKET** is a general-audience shopping and business application and is **not** directed to children under 13 years of age (or the applicable age of digital consent in your jurisdiction). We do not knowingly collect personal information from children. If you believe a child has provided personal information, please contact us so we can promptly remove it.

---

## 9. Changes to This Privacy Policy

We may update this Privacy Policy from time to time to reflect app updates, security enhancements, or legal requirements. When changes occur, the updated version and effective date will be published at [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com) and within the project documentation.

---

## 10. Contact Us

For privacy questions, data access inquiries, or deletion requests, please contact:

- **Operator / Owner:** Mahadeb Rajlakshi Biswas Subhom
- **App:** SUBHOM ( M R B ) MARKET
- **Email:** [biswasmahadeb701@gmail.com](mailto:biswasmahadeb701@gmail.com)
- **Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)
