# Split Profile, GST Privacy & Admin Reporting Configuration

## 1. Separate Configuration Flags
Stored in an isolated DataStore (`split_tax_config_prefs`) so existing app preferences and workflows remain untouched:

| Flag | Default | Effect |
| --- | --- | --- |
| `splitSaveEnabled` | `true` | Validates and saves Business and Student registrations into separate tables (`business_profiles`, `student_profiles`), records orders into `sales_records`, `payout_commission_logs`, and `gst_bills`, and displays only `"Information Saved Successfully."` after saving. |
| `hideUserBills` | `true` | Hides GST invoices, bills, tax breakdowns, and bill download/share options from regular users (`role = user`). |
| `adminOnlyReports` | `true` | Locks all GST/financial ledgers, CSV exports, and monthly reports behind `role = admin` both in `SplitAccessGuard` and inside the Admin Dashboard. |
| `configVersion` | `1` (auto-bumped) | Increments on every profile save or flag toggle to trigger reactive refreshes of profile and GST status. |

**Rollback to legacy behavior:** Turn off `splitSaveEnabled`, `hideUserBills`, and `adminOnlyReports` inside **Admin Console → GST Reports → Configuration Controls**. No existing records are deleted.

## 2. Database Separation & Automatic Rules
- `business_profiles`: `user_id`, `gst_holder_name`, `gst_number`, `profile_type = "business"`, `gst_status` (`"Active"` if valid 15-char GSTIN, else `"Pending / No GST"`).
- `student_profiles`: `user_id`, `student_name`, `enrolment_id`, `profile_type = "student"`. Enrolment ID is never accepted or treated as a GSTIN.
- `sales_records`: Separates `OWN_PRODUCT`, `RESELLER_SALE`, and `STUDENT_LEDGER` records with `user_id`, `user_name`, `profile_type`, and automatic `buyer_type` (`B2B` if valid buyer GSTIN, else `B2C`).
- `payout_commission_logs`: Separates Business `RESELLER_PAYOUT` / `COMMISSION_MARGIN` logs from `STUDENT_RESELLER_LEDGER`.
- `gst_bills`: Blocks `GST_TAX_INVOICE` unless `profile_type = business` and GSTIN is valid and `Active`; otherwise stores `NORMAL_BILL_RECEIPT` or `STUDENT_PRACTICE`.

## 3. Backend Security Deployment
- **Firebase:** Deploy `/firestore.rules` to enforce `role = user` vs `role = admin`, owner-only profile writes, and Admin-only reads/writes on `gst_bills`, `sales_records`, and `payout_commission_logs`.
- **Supabase:** Run `/docs/supabase_rls_and_schema.sql` to create the separated tables, CHECK constraints (blocking student/pending GST tax invoices at the SQL level), and Row Level Security policies.
