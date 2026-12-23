# Direct Fund Transfer Payout API Specification

This backend contract enables secure wallet-to-Bank and wallet-to-UPI direct payouts for **Public Users** and **Resellers** only, without a separate withdrawal interface.

## 1. Role-Based Access Control (Mandatory Server-Side Enforcement)

| Role | Allowed? | HTTP Status |
|---|---|---|
| `public_user` / `customer` | **Yes** | `200` / `201` / `202` |
| `reseller` | **Yes** | `200` / `201` / `202` |
| `owner` / `admin` / `super_admin` | **No** | `403 Forbidden` |
| `content_editor` / `order_manager` / `viewer` / other | **No** | `403 Forbidden` |
| Unauthenticated / expired JWT | **No** | `401 Unauthorized` |

> Never trust `userRole` from the request body alone. Always verify the Bearer JWT signature and look up the authoritative user role from the backend database.

## 2. Endpoints

### `POST /api/payouts/direct`

- **Headers:**
  - `Authorization: Bearer <verified_user_jwt>`
  - `Idempotency-Key: <uuid>` (enforced uniquely in DB to prevent duplicate payouts on retries)
  - `Content-Type: application/json`
- **Request Body:**

```json
{
  "transactionId": "DFT-20261221-A1B2C3",
  "userRole": "reseller",
  "amountInr": 500.0,
  "currency": "INR",
  "paymentMethod": "UPI",
  "accountHolderName": "Full Name",
  "ifscCode": "SBIN0001234",
  "accountNumber": "",
  "upiId": "user@okaxis"
}
```

- **Server-Side Processing Steps:**
  1. Authenticate JWT and confirm role is strictly `public_user` (`customer`) or `reseller`; reject all other roles with `403`.
  2. Check `Idempotency-Key`; if already processed, return the existing transaction record immediately.
  3. Validate `amountInr >= 1.0`, valid IFSC/account number (for `BANK_TRANSFER`) or valid UPI VPA (for `UPI`).
  4. Inside a database transaction (`SELECT ... FOR UPDATE`), verify `user.walletBalance >= amountInr` and reserve/debit `amountInr` atomically before calling the payout provider (e.g., RazorpayX, Cashfree Payouts, or bank IMPS/UPI API).
  5. Record transaction row (`transactionId`, `providerReferenceId`, `amountInr`, `paymentMethod`, `destinationMasked`, `status`, `failureReason`, `createdAt`).
  6. If provider returns `FAILED` synchronously, immediately roll back/credit the wallet inside the DB transaction and return `status: "FAILED"`.
  7. Never log full bank account numbers or provider API keys (keep provider secrets strictly in server-side environment variables).

- **Response (`200` / `202`):**

```json
{
  "transactionId": "DFT-20261221-A1B2C3",
  "providerReferenceId": "pout_Qx91k2M8",
  "status": "PENDING",
  "message": "Payout accepted and processing."
}
```

Supported `status` values: `"SUCCESS"`, `"PENDING"`, `"FAILED"`.

### `GET /api/payouts/:transactionId`

- **Headers:** `Authorization: Bearer <verified_user_jwt>`
- Verifies that the requested `transactionId` belongs to the authenticated user (or rejects with `403`).
- Returns `{ "transactionId": "...", "providerReferenceId": "...", "status": "SUCCESS" | "PENDING" | "FAILED", "message": "..." }`.

### `POST /api/webhooks/payout-provider`

- Verify HMAC webhook signature using your provider webhook secret before trusting payload.
- On `payout.processed` / `payout.reversed` / `payout.failed`:
  - Update transaction status idempotently.
  - On `PENDING -> FAILED`/`REVERSED`, credit `amountInr` back to the user's wallet exactly once.

## 3. Environment Secrets (Server Only)

Keep payout provider credentials strictly in your backend server environment — never embed them in the Android app:

```env
PAYOUT_PROVIDER=razorpayx   # or cashfree
PAYOUT_API_KEY=<server-secret>
PAYOUT_API_SECRET=<server-secret>
PAYOUT_WEBHOOK_SECRET=<server-secret>
PAYOUT_SOURCE_ACCOUNT=<server-secret>
```
