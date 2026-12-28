# Backend API Security & Feature Flag Specification

Hiding UI elements on Android is **not** a security boundary. The backend serving SUBHOM ( M R B ) MARKET **must** authenticate every request, enforce `role === "owner"` on every Website Control endpoint, and control the `show_website_control` feature flag remotely.

## 1. Remote Feature Flag Endpoint

### `GET /api/config/flags`

- **Transport:** HTTPS only (TLS 1.2+).
- **Auth:** Optional `Authorization: Bearer <jwt>` header.
  - When unauthenticated, invalid, expired, or belonging to a non-owner account, **always fail closed**.
- **Default / Non-Owner / Review-Mode Response (`200 OK`):**

```json
{
  "show_website_control": false,
  "role": "customer",
  "allowed_owner_emails": [],
  "allowed_owner_device_ids": []
}
```

- **Verified Owner Response (`200 OK`, only when enabled post-review):**

```json
{
  "show_website_control": true,
  "role": "owner",
  "allowed_owner_emails": ["owner@example.com"],
  "allowed_owner_device_ids": ["<android-id-if-restricted>"]
}
```

> **Note:** On Android, `WebsiteControlAccessGate.canShowWebsiteControl(...)` requires **all** of:
> 1. `isLoggedIn == true`
> 2. `role == "owner"`
> 3. `showWebsiteControlFlag == true`
> 4. If `allowed_owner_emails` is non-empty, the signed-in email must match.
> 5. If `allowed_owner_device_ids` is non-empty, the device ID must match.

## 2. Website Control Admin Endpoints (`/api/admin/*`)

Every mutation and sensitive read endpoint under `/api/admin/*` (content, products, banners, forms, features, maintenance mode, cache clear, backups, infrastructure, deployments) **must**:

1. Require `Authorization: Bearer <jwt>` header; return **`401 Unauthorized`** if missing, malformed, or expired.
2. Verify the JWT signature using the server's signing key/JWKS and validate `iss`, `aud`, and `exp`.
3. Never trust client-supplied headers such as `X-Client-Role: owner` for authorization (treat them strictly as telemetry/logging hints).
4. Load the authoritative user record from your database or verified JWT custom claims and confirm **`user.role === "owner"`** (and that `show_website_control` is enabled for the account/environment); otherwise return **`403 Forbidden`**.
5. Validate and sanitize all request bodies server-side (URL allowlists, plain-text sanitization, schema validation) and append an immutable server-side audit log entry (`actorId`, `action`, `ip`, `timestamp`, `statusCode`).

## 3. Reference Express/Node.js Middleware

```ts
import type { Request, Response, NextFunction } from "express";

interface AuthenticatedUser {
  id: string;
  email: string;
  role: "owner" | "customer";
}

declare global {
  namespace Express {
    interface Request {
      user?: AuthenticatedUser;
    }
  }
}

export async function requireOwnerAuth(
  req: Request,
  res: Response,
  next: NextFunction
) {
  const authHeader = req.headers.authorization || "";
  if (!authHeader.startsWith("Bearer ")) {
    return res.status(401).json({ error: "Missing Bearer token" });
  }

  const token = authHeader.slice("Bearer ".length).trim();
  try {
    // Replace verifyJwtAndLoadUser with your IdP / JWT verifier + DB role lookup.
    const user = await verifyJwtAndLoadUser(token);
    if (!user) {
      return res.status(401).json({ error: "Invalid or expired token" });
    }
    if (user.role !== "owner") {
      return res.status(403).json({ error: "Owner role required" });
    }
    const flagEnabled = await isWebsiteControlFlagEnabledFor(user.id);
    if (!flagEnabled) {
      return res.status(403).json({ error: "Website control disabled" });
    }
    req.user = user;
    return next();
  } catch {
    return res.status(401).json({ error: "Token verification failed" });
  }
}

// Usage:
// app.use("/api/admin", requireOwnerAuth);
```

## 4. Expected Status Codes

| Scenario | HTTP Status | App Behavior |
|---|---|---|
| Missing / empty / expired Bearer token | `401 Unauthorized` | Rejects call; prompts owner sign-in |
| Valid token, `role !== "owner"` | `403 Forbidden` | Hides UI on flag refresh; locks active session |
| Valid owner token, feature flag `false` | `403 Forbidden` | Hides UI; blocks mutations |
| Network / TLS failure on `/api/config/flags` | Client error | Fails closed (`role = "customer"`, `show_website_control = false`) |
