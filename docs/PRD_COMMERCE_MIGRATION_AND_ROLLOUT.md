# Commerce Engine Migration, Compatibility & Staged Rollout Runbook

## 1. Backward-Compatible Database Strategy (Room v13 -> v14)
- **Zero destructive changes**: No existing table or column is deleted or renamed.
- **New columns added with safe defaults**:
  - `products`: `source_type` (`DROPSHIP`), `base_price`, `reseller_margin`, `delivery_charge`, `delivery_markup`, `emergency_charge`, `fulfillment_mode` (`PARTNER`), `is_active` (`1`), `owner_commission_rate_percent` (`10.0`).
  - `orders`: `source_type`, `fulfillment_mode`, `base_price_snapshot`, `reseller_margin_snapshot`, `delivery_charge_snapshot`, `delivery_markup_snapshot`, `emergency_charge_snapshot`, `supplier_amount`, `owner_earning`, `reseller_earning`, `delivery_partner_earning`, `payment_release_status`, `delivery_verification_status`, `return_window_end_at`, `delivery_otp_hash`, `proof_of_delivery_ref`, `delivered_at_millis`, `cash_collected_inr`, `cash_reconciled`.
  - `wallet_ledger`: `transaction_id`, `beneficiary_id`, `beneficiary_type`, `transaction_type`, `status`, `reference_id`, `related_party_info`.
- **New immutable audit table**: `pricing_audit_logs` records all owner price/source/fulfillment changes and any blocked reseller base-price edit attempts.
- **Historical safety**: Switching a product from `DROPSHIP` to `OWN_STOCK` updates future orders only; existing orders retain their snapshotted `source_type`, `fulfillment_mode`, and pricing breakdown.

## 2. Cache Versioning (`cache_v2`)
- Outdated `cache_v1` SharedPreferences data is automatically cleared upon startup migration.
- Pricing/catalog epoch counters increment whenever app `versionCode` changes or an owner updates pricing, preventing stale prices during checkout.
- Permanent Room financial tables, ledger history, and encrypted secrets are never cleared by cache invalidation.

## 3. Source Code, Signing & API Compatibility Safeguards
- **Git workflow**: Develop changes on a feature branch (e.g., `feature/prd-commerce-engine`), keep `main` stable, and tag every release (`v1.0.x`).
- **Play App Signing**: Never alter `signingConfigs`, `debug.keystore`, or upload keystore credentials.
- **API compatibility**: Keep legacy v1 fields (`sellingPriceInr`, `subtotalInr`, `totalAmountInr`, `orderStatus`) intact while introducing v2 fields (`source_type`, `fulfillment_mode`, pricing snapshots, `payment_release_status`).
- **Backup & rollback**: Export verified database snapshots before production migrations; keep `MIGRATION_13_14` strictly additive so prior binaries remain recoverable.

## 4. Staged Rollout Checklist
1. Verify unit tests (`CommerceEngineUnitTest`, `DirectFundTransferUnitTest`, `ResellerBankDetailsUnitTest`, `WebsiteControlUnitTest`, `UpdateAndLedgerUnitTest`).
2. Deploy to internal/staging track and confirm Room migration v13 -> v14 preserves all existing products, orders, and ledger records.
3. Validate all 4 core scenarios (`OWN_STOCK + SELF_OWNER`, `DROPSHIP + PARTNER`, `DROPSHIP + SELF_RESELLER`, `OWN_STOCK + PARTNER`), OTP delivery verification, return-window lock, partial refund reversal, and COD reconciliation.
4. Roll out gradually: 5% -> 20% -> 50% -> 100%, monitoring crash-free rate, payment release errors, and API compatibility.
5. Roll back immediately (halt rollout + revert branch tag) if any ledger imbalance, duplicate credit, or checkout mismatch appears.
