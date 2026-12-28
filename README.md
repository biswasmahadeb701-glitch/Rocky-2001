# SUBHOM ( M R B ) MARKET

**Version:** 1.0.46 (`versionCode`: 47)  
**Business Name:** Mahadeb Rajlakshi Biswas Subhom  
**Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)  
**Owner & Contact:** [biswasmahadeb701@gmail.com](mailto:biswasmahadeb701@gmail.com)

---

## About the App

**SUBHOM ( M R B ) MARKET** is an initiative and digital marketplace operated by **Mahadeb Rajlakshi Biswas Subhom**, established in loving memory of our beloved grandparents.

The app aims to provide customers, partners, and families with a simple, accessible, and reliable mobile shopping experience—supporting product discovery, order placement, order tracking, wishlist and cart management, WhatsApp order assistance, and offline-resilient local data protection.

---

## Getting Started

1. Install **SUBHOM ( M R B ) MARKET** on your Android device (Android 7.0 or newer).
2. Open the application.
3. Follow the on-screen instructions to browse products or optionally sign in with Google to sync account data across sessions.
4. Use the shopping, search, order tracking, support, and account management features available in the app.

---

## Requirements

- **Android Version:** Android 7.0 (Nougat) or higher (`minSdk = 24`)
- **Target SDK:** API 36 (`targetSdk = 36`, `compileSdk = 36`)
- **Package Name:** `com.aistudio.subhombazaar.mrbskx`
- **Java Compatibility:** Java 11
- **Recommended Connectivity:** Active internet connection for Google Sign-In, cloud sync, product imagery, and WhatsApp support

---

## Build Instructions

1. Clone or download the project source code.
2. Open the project in Android Studio (AGP with built-in Kotlin support and KSP).
3. Configure any optional build-time environment variables using the **AI Studio Secrets panel** or a local `.env` file based on `.env.example` (do **not** place API keys or secrets in `local.properties` or commit them to source control).
4. Ensure `app/google-services.json` is configured for your Firebase project and verify your signing SHA-1/SHA-256 fingerprints in Firebase Console for Google Sign-In.
5. Sync Gradle dependencies.
6. Provide release signing credentials (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) via environment variables / CI secrets.
7. Build the release version or generate a signed Android App Bundle (AAB):
   ```bash
   ./gradlew :app:bundleRelease
   ```
8. Test the release build thoroughly (including Play Internal Testing / Closed Testing tracks) before publishing to production.

---

## Release Information

- **Current Codebase Version:** `1.0.46` (`versionCode`: `47`, `buildNumber`: `47`)
- **Release Date:** `2026-12-28`
- **Release Channel:** Stable
- **Distribution:** Google Play Store (production target) and GitHub Releases (debug/testing APK builds)
- **Debug APK SHA-256 (local v1.0.46 / build 47):** `89276a081239fd755ada16cf68b50665f248be7ebd4c934c62c8f08f5cd43598`
- **Latest Published GitHub Release Reference:** [`v1.0.47` (Build 48) on `biswasmahadeb701-glitch/Rocky-2001`](https://github.com/biswasmahadeb701-glitch/Rocky-2001/releases/tag/v1.0.47)

---

## Documentation

- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Google Play Console — Data Safety Notes](docs/GOOGLE_PLAY_DATA_SAFETY_NOTES.md)
- [Release Notes](docs/RELEASE_NOTES.md)
- [Google Play Publishing Checklist](docs/PLAY_STORE_CHECKLIST.md)
- [Google Play Store Review & App Access Notes](docs/PLAY_STORE_REVIEW_NOTES.md)
- [A Tribute to Our Beloved Grandparents](docs/TRIBUTE.md)

---

## Contact

- **Owner / Business:** Mahadeb Rajlakshi Biswas Subhom
- **Email:** [biswasmahadeb701@gmail.com](mailto:biswasmahadeb701@gmail.com)
- **Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)
