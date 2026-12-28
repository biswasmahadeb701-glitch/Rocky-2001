# Google Play Store Review & App Content Notes — SUBHOM ( M R B ) MARKET

Use this guide when completing **App Content**, **App Access**, and **Store Listing** in Google Play Console. It documents the legitimate role-based owner/admin access mechanism transparently for Play Store reviewers.

## 1. Store Listing & Release Notes Checklist

- [ ] Do **not** mention the owner-only Website Control panel in the short description, full description, or public release notes.
- [ ] Do **not** include screenshots of the owner-only Website Control screens in promotional screenshots or feature graphics.
- [ ] Keep screenshots and descriptions focused strictly on customer shopping, product browsing, order tracking, and WhatsApp order support.
- [ ] Ensure `version.json` `releaseNotes` remain customer-facing only (updated in this project).

## 2. Play Console → Policy → App Content → App Access

Select **"All or some functionality is restricted"** and add a clear explanation covering both standard customer access and the gated store-owner management section.

### Suggested Reviewer Instructions (copy-paste ready)

> **Customer Experience (Default):**
> Most features of SUBHOM ( M R B ) MARKET (browsing products, viewing details, placing orders, and opening WhatsApp support) are available directly to all users without requiring elevated privileges. Standard customer sign-up/sign-in accounts always receive the default `customer` role.
>
> **Owner/Admin Management Module (Role-Gated & Feature-Flagged):**
> The app contains an internal store-management console used exclusively by the business owner to manage website content, product listings, maintenance mode, and infrastructure expiry monitoring.
> - **Default State:** The remote feature flag `show_website_control` defaults to `false` for all accounts and builds during review.
> - **Role Check:** The menu entry and navigation route are rendered only when the user is signed in, the server verifies `role === "owner"`, **and** `show_website_control` is explicitly enabled (`true`) via the backend API (`GET /api/config/flags`)—optionally restricted to an allowlisted owner email or device ID.
> - **Backend Authorization:** All admin API endpoints (`/api/admin/*`) independently verify the caller's Bearer JWT and `role === "owner"` claim on the server, returning HTTP `401`/`403` to any unauthorized or non-owner request.
> - **Reviewer Note:** If you need to inspect the owner-only management console during review, please contact the developer email listed on the store listing so we can provide temporary reviewer credentials with an isolated test scope.

## 3. Data Safety & Permissions Summary

- **No broad storage permissions** (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` are removed via manifest merger rules; media selection uses Android Photo Picker).
- **Secrets & Tokens:** Admin API Bearer tokens and 2FA secrets are stored encrypted via Android Keystore-backed `SecureTokenStore` and never committed to source control.
- **Fail-Closed Behavior:** When offline or when `GET /api/config/flags` cannot be verified over HTTPS, the app automatically treats the user as `customer` with `show_website_control = false` and locks any active owner session.

## 4. Rollout After Play Store Approval

1. Keep `show_website_control: false` on your backend throughout review.
2. After approval, configure `GET /api/config/flags` to return `show_website_control: true` **only** when the authenticated Bearer token resolves to `role === "owner"` (and optionally matches your `allowed_owner_emails` / `allowed_owner_device_ids` allowlist).
3. Monitor backend audit logs for any unexpected `401` or `403` responses on `/api/admin/*`.
