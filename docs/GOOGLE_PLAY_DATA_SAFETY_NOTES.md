# Google Play Console — Data Safety Notes (Preparation Reference)

> **Important:** This document is a **preparation reference** based on the current codebase (`v1.0.46`, `versionCode 47`) to help you accurately complete the **Data Safety** section in Google Play Console. It is **not** a submitted Google Play declaration. Review every answer against your final release AAB and live backend configuration before submitting in Play Console.

**App Name:** SUBHOM ( M R B ) MARKET  
**Package Name:** `com.aistudio.subhombazaar.mrbskx`  
**Owner / Contact:** Mahadeb Rajlakshi Biswas Subhom (`biswasmahadeb701@gmail.com`)  
**Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)

---

## 1. Data Collection & Sharing Summary

| Play Console Data Category | Collected? | Shared with 3rd Parties? | Ephemeral? | Required or Optional? | Purpose & Notes |
| --- | :---: | :---: | :---: | :---: | --- |
| **Personal Info — Name** | **YES** | **NO** | NO | Optional | Collected via Google Sign-In (`CredentialManager` / Firebase Auth) and optional profile/order forms. Purpose: *Account management, App functionality*. |
| **Personal Info — Email Address** | **YES** | **NO** | NO | Optional | Collected via Google Sign-In / Firebase Auth. Purpose: *Account management, App functionality, Security*. |
| **Personal Info — User IDs** | **YES** | **NO** | NO | Optional | Firebase Auth `uid` assigned upon sign-in. Purpose: *Account management, Fraud prevention & security*. |
| **Personal Info — Address** | **YES** | **NO** | NO | Optional | Delivery/shipping address entered voluntarily by the user. Purpose: *App functionality (order fulfillment)*. |
| **Personal Info — Phone Number** | **YES** | **NO** | NO | Optional | Entered voluntarily for orders or support callbacks. Purpose: *App functionality*. |
| **Location — Approximate (`ACCESS_COARSE_LOCATION`)** | **YES** (when used) | **NO** | YES (foreground use) | Optional | Requested only in foreground when user activates location-based features. No background location collected. |
| **Location — Precise (`ACCESS_FINE_LOCATION`)** | **YES** (when used) | **NO** | YES (foreground use) | Optional | Same as above — foreground-only, strictly optional. |
| **Photos and Videos** | **YES** (when uploaded) | **NO** | NO (if user uploads) | Optional | Selected via zero-permission Android Photo Picker (`PickVisualMedia`) or `CAMERA` when user initiates visual search or media upload. |
| **Audio Files / Voice** | **YES** (when recorded/spoken) | **NO** | YES (speech recognition) | Optional | `RECORD_AUDIO` requested only when user taps audio/voice features. |
| **App Activity — In-app search / interactions** | **YES** | **NO** | NO | Optional / App functionality | Orders, cart, wishlist, and local app preferences saved in Room/DataStore and (when signed in) Cloud Firestore. |
| **App Info and Performance — Security / Audit Logs** | **YES** | **NO** | NO | Required (for signed-in/security operations) | Security audit outcomes and session timestamps in Firestore/local logs. Purpose: *Fraud prevention, security, and compliance*. |
| **Device or Other IDs** | **NO** (no Advertising ID / cross-app tracking) | **NO** | N/A | N/A | No AdMob/advertising SDKs are integrated. Verify Firebase App Check / Play Integrity behavior before finalizing. |
| **Financial Info — Payment Card / Bank** | **NO** (not collected in app currently) | **NO** | N/A | N/A | No payment card processor SDK is included in `app/build.gradle.kts`. If external checkout is added later, update this declaration. |
| **Contacts / SMS / Call Logs** | **NO** | **NO** | N/A | N/A | Not requested or accessed. |
| **Health & Fitness** | **NO** | **NO** | N/A | N/A | Not requested or accessed. |

*(Note: Under Google Play definitions, transferring data to a service provider like Firebase acting strictly as a processor on your behalf generally does not count as "Sharing" with third parties.)*

---

## 2. Active SDKs & Libraries Included in Build

Verified from `app/build.gradle.kts`:
- **Firebase Authentication** (`com.google.firebase:firebase-auth`)
- **Cloud Firestore** (`com.google.firebase:firebase-firestore`)
- **Firebase AI Logic (Gemini)** (`com.google.firebase:firebase-ai`)
- **Firebase App Check** (`firebase-appcheck-recaptcha`; note: `firebase-appcheck-debug` is currently under `implementation` — switch to `debugImplementation` before Play Store release)
- **AndroidX Credentials & Google Identity** (`androidx.credentials`, `androidx.credentials.play.services`, `googleid`)
- **AndroidX Room & DataStore Preferences** (local-only SQLite & preferences storage)
- **Coil Compose** (HTTPS image loading & caching)
- **Jetpack Compose, Material 3, Navigation Compose, Lifecycle, Kotlinx Coroutines**

*Commented out (NOT included in APK/AAB):* Retrofit, OkHttp, Moshi, Accompanist Permissions, CameraX, Google Play Services Location.

---

## 3. Security Practices

| Play Console Question | Answer | Evidence in Codebase |
| --- | :---: | --- |
| **Is all user data encrypted in transit?** | **YES** | All network calls enforce HTTPS/TLS; `InputSanitizer.validateSafeHttpsUrl` blocks non-HTTPS URLs and unsafe redirects. |
| **Do you provide a way for users to request data deletion?** | **YES** | Email request channel (`biswasmahadeb701@gmail.com`) documented in `docs/PRIVACY_POLICY.md`. |
| **Do you support in-app account deletion?** | **YES** | **Account → Delete Account** confirmation flow calls `MainViewModel.deleteAccountAndPersonalData()`. |
| **Does the app restrict broad storage permissions?** | **YES** | `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, and `READ_EXTERNAL_STORAGE` are explicitly removed via `tools:node="remove"` in `AndroidManifest.xml`. |
| **Does the app follow Play Store App Access guidelines for admin screens?** | **YES** | Documented in `docs/PLAY_STORE_REVIEW_NOTES.md` (owner features strictly gated behind server-verified `role === "owner"` and `show_website_control = false` by default). |

---

## 4. Play Console Permissions Review Note

Before uploading your release AAB, verify **`REQUEST_INSTALL_PACKAGES`** in `app/src/main/AndroidManifest.xml`:
- Google Play treats `REQUEST_INSTALL_PACKAGES` as a **high-risk restricted permission**.
- For apps distributed through Google Play Store, Google Play handles app updates directly—so you should **remove `REQUEST_INSTALL_PACKAGES` from Play Store AAB builds** (or split into a non-Play direct-distribution flavor only if needed) unless your app qualifies for a permitted core-functionality exception.
- Also confirm your **Privacy Policy URL** is publicly accessible (no login required) at `https://mahadebrajlakshibiswassubhom.com` (for example, `/privacy-policy`) and paste that exact URL into Play Console → *App content → Privacy policy*.
