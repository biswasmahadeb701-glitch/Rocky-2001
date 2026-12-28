# Release Notes — SUBHOM ( M R B ) MARKET

**App Name:** SUBHOM ( M R B ) MARKET  
**Package Name:** `com.aistudio.subhombazaar.mrbskx`  
**Owner:** Mahadeb Rajlakshi Biswas Subhom  
**Website:** [https://mahadebrajlakshibiswassubhom.com](https://mahadebrajlakshibiswassubhom.com)

---

## Version 1.0.46 (versionCode 47) — Current Codebase Release

**Release Date:** December 28, 2026  
**Channel:** Stable  
**Min Android:** Android 7.0 (API 24) | **Target SDK:** API 36

### What's New (Customer-Facing Highlights)
- **Updated Brand Identity:** Full rebrand to **SUBHOM ( M R B ) MARKET** with responsive typography and layout adjustments across mobile and tablet screens.
- **Automatic Backup & One-Click Restore:** Local backups are automatically created and SHA-256 verified before every data update or import, with safe non-destructive merging (`overwriteExistingRecords: false`), automatic semantic versioning, timestamped backup IDs, **Verify All Backups**, and one-click restore.
- **Enhanced Security & Privacy Protections:**
  - Server-enforced Role-Based Access Control (RBAC) via Cloud Firestore Security Rules.
  - Strict HTTPS validation, rate limiting, and hardened credential storage (Android Keystore + salted PBKDF2-HMAC-SHA256).
  - Explicit consent controls, live status visibility, immediate termination, and audit logging for privileged/remote sessions.
  - Broad storage permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_EXTERNAL_STORAGE`) stripped in favor of Android Photo Picker and Storage Access Framework.
- **Account Deletion & Transparency:** Accessible in-app account deletion confirmation flow and updated Privacy Policy and Google Play Data Safety preparation notes.

### Technical & Verification Notes
- Local Debug APK SHA-256 (`v1.0.46`, build `47`): `89276a081239fd755ada16cf68b50665f248be7ebd4c934c62c8f08f5cd43598`
- Automated unit tests: **19/19 passing** (`BackupAndSafeMergeTest`, `SecurityAndAccessControlTest`, `MarketplaceUpgradeUnitTest`).
- Latest published GitHub Release reference on `biswasmahadeb701-glitch/Rocky-2001`: [`v1.0.47` (Build 48)](https://github.com/biswasmahadeb701-glitch/Rocky-2001/releases/tag/v1.0.47).

---

## Google Play Store — Suggested Customer-Facing "What's New" (Initial Listing)

> Keep public Play Store release notes focused strictly on customer shopping features (see `docs/PLAY_STORE_REVIEW_NOTES.md`).

```text
Welcome to SUBHOM ( M R B ) MARKET!
• Browse products cleanly across phones and tablets.
• Easy cart, wishlist, and order tracking experience.
• Optional Google Sign-In for account sync and support.
• Direct WhatsApp, email, and phone customer assistance.
• Built-in local backup, safe restore, and privacy controls.
```

---

## Version Numbering Note for First Play Store Upload

- Your active project codebase is currently at **`versionName = "1.0.46"` (`versionCode = 47`)** due to automatic build versioning (`AutoVersionValueSource` in `app/build.gradle.kts`).
- Google Play allows your very first uploaded AAB to use `versionCode = 47` (`1.0.46`) — every subsequent upload simply needs a higher `versionCode` (which this project increments automatically on code changes).
