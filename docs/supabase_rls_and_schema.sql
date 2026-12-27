-- ============================================================================
-- Supabase PostgreSQL Schema & Strict Row Level Security (RLS)
-- Implements separated Business/Student profiles, Admin-only financial tables,
-- and fail-closed role enforcement (role = 'user' vs role = 'admin').
-- ============================================================================

-- 1. User roles table (managed by backend/service role only)
CREATE TABLE IF NOT EXISTS public.user_roles (
    user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    role TEXT NOT NULL DEFAULT 'user' CHECK (role IN ('user', 'admin')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.user_roles ENABLE ROW LEVEL SECURITY;

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.user_roles
        WHERE user_id = auth.uid() AND role = 'admin'
    );
$$;

CREATE POLICY "users_read_own_role" ON public.user_roles
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

-- Prevent clients from escalating their own role to 'admin'
CREATE POLICY "users_insert_default_user_role" ON public.user_roles
    FOR INSERT WITH CHECK (user_id = auth.uid() AND role = 'user');

CREATE POLICY "admins_manage_roles" ON public.user_roles
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- 2. Separate table: business_profiles
CREATE TABLE IF NOT EXISTS public.business_profiles (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES auth.users(id) ON DELETE CASCADE,
    gst_holder_name TEXT NOT NULL CHECK (char_length(gst_holder_name) BETWEEN 2 AND 80),
    gst_number TEXT NOT NULL DEFAULT '' CHECK (
        gst_number = '' OR gst_number ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'
    ),
    profile_type TEXT NOT NULL DEFAULT 'business' CHECK (profile_type = 'business'),
    gst_status TEXT NOT NULL CHECK (
        (gst_number = '' AND gst_status = 'Pending / No GST') OR
        (gst_number <> '' AND gst_status = 'Active')
    ),
    config_version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.business_profiles ENABLE ROW LEVEL SECURITY;

CREATE POLICY "business_select_own_or_admin" ON public.business_profiles
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

CREATE POLICY "business_insert_own" ON public.business_profiles
    FOR INSERT WITH CHECK (user_id = auth.uid() AND profile_type = 'business');

CREATE POLICY "business_update_own" ON public.business_profiles
    FOR UPDATE USING (user_id = auth.uid() OR public.is_admin())
    WITH CHECK ((user_id = auth.uid() OR public.is_admin()) AND profile_type = 'business');

-- 3. Separate table: student_profiles (Enrolment ID is NEVER stored as GSTIN)
CREATE TABLE IF NOT EXISTS public.student_profiles (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES auth.users(id) ON DELETE CASCADE,
    student_name TEXT NOT NULL CHECK (char_length(student_name) BETWEEN 2 AND 80),
    enrolment_id TEXT NOT NULL CHECK (enrolment_id ~ '^[A-Za-z0-9][A-Za-z0-9/_-]{3,31}$'),
    profile_type TEXT NOT NULL DEFAULT 'student' CHECK (profile_type = 'student'),
    config_version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.student_profiles ENABLE ROW LEVEL SECURITY;

CREATE POLICY "student_select_own_or_admin" ON public.student_profiles
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

CREATE POLICY "student_insert_own" ON public.student_profiles
    FOR INSERT WITH CHECK (user_id = auth.uid() AND profile_type = 'student');

CREATE POLICY "student_update_own" ON public.student_profiles
    FOR UPDATE USING (user_id = auth.uid() OR public.is_admin())
    WITH CHECK ((user_id = auth.uid() OR public.is_admin()) AND profile_type = 'student');

-- 4. Separate table: sales_records (ADMIN ONLY)
CREATE TABLE IF NOT EXISTS public.sales_records (
    id BIGSERIAL PRIMARY KEY,
    record_key TEXT NOT NULL UNIQUE,
    user_id UUID NOT NULL,
    user_name TEXT NOT NULL,
    profile_type TEXT NOT NULL CHECK (profile_type IN ('business', 'student')),
    sale_category TEXT NOT NULL CHECK (sale_category IN ('OWN_PRODUCT', 'RESELLER_SALE', 'STUDENT_LEDGER')),
    buyer_type TEXT NOT NULL CHECK (buyer_type IN ('B2B', 'B2C')),
    buyer_gstin TEXT NOT NULL DEFAULT '',
    order_number TEXT NOT NULL,
    invoice_type TEXT NOT NULL CHECK (invoice_type IN ('GST_TAX_INVOICE', 'NORMAL_BILL_RECEIPT', 'STUDENT_PRACTICE')),
    invoice_number TEXT NOT NULL,
    taxable_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    gst_rate_percent INTEGER NOT NULL DEFAULT 0,
    gst_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    tcs_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    discount_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    total_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    business_gst_active BOOLEAN NOT NULL DEFAULT false,
    month_key TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.sales_records ENABLE ROW LEVEL SECURITY;

CREATE POLICY "sales_records_admin_only" ON public.sales_records
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- 5. Separate table: payout_commission_logs (ADMIN ONLY)
CREATE TABLE IF NOT EXISTS public.payout_commission_logs (
    id BIGSERIAL PRIMARY KEY,
    record_key TEXT NOT NULL UNIQUE,
    user_id UUID NOT NULL,
    user_name TEXT NOT NULL,
    profile_type TEXT NOT NULL CHECK (profile_type IN ('business', 'student')),
    log_category TEXT NOT NULL CHECK (log_category IN ('RESELLER_PAYOUT', 'COMMISSION_MARGIN', 'STUDENT_RESELLER_LEDGER')),
    order_number TEXT NOT NULL,
    gross_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    commission_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    margin_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    gst_on_commission_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    tcs_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    net_payout_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    status TEXT NOT NULL DEFAULT 'PENDING',
    month_key TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.payout_commission_logs ENABLE ROW LEVEL SECURITY;

CREATE POLICY "payout_logs_admin_only" ON public.payout_commission_logs
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- 6. Separate table: gst_bills (ADMIN ONLY)
-- Constraint prevents inserting GST_TAX_INVOICE unless seller_gstin is valid.
CREATE TABLE IF NOT EXISTS public.gst_bills (
    id BIGSERIAL PRIMARY KEY,
    bill_number TEXT NOT NULL UNIQUE,
    order_number TEXT NOT NULL,
    user_id UUID NOT NULL,
    user_name TEXT NOT NULL,
    profile_type TEXT NOT NULL CHECK (profile_type IN ('business', 'student')),
    bill_type TEXT NOT NULL CHECK (bill_type IN ('GST_TAX_INVOICE', 'NORMAL_BILL_RECEIPT', 'STUDENT_PRACTICE')),
    seller_gstin TEXT NOT NULL DEFAULT '',
    buyer_type TEXT NOT NULL CHECK (buyer_type IN ('B2B', 'B2C')),
    buyer_gstin TEXT NOT NULL DEFAULT '',
    taxable_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    gst_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    tcs_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    total_amount_inr NUMERIC(14,2) NOT NULL DEFAULT 0,
    month_key TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT require_active_gstin_for_tax_invoice CHECK (
        bill_type <> 'GST_TAX_INVOICE' OR (
            profile_type = 'business' AND
            seller_gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'
        )
    )
);

ALTER TABLE public.gst_bills ENABLE ROW LEVEL SECURITY;

CREATE POLICY "gst_bills_admin_only" ON public.gst_bills
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- ============================================================================
-- 7. Emergency Voice Lock System (Owner/Admin-Only Private State + Public Timer)
-- ============================================================================

-- Private lock table: stores BOTH Owner Verification Lock & Website Control Lock.
-- Regular users & public visitors have ZERO read or write access.
CREATE TABLE IF NOT EXISTS public.emergency_lock_private (
    singleton_id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (singleton_id = 1),
    owner_verification_locked BOOLEAN NOT NULL DEFAULT false,
    owner_verification_expires_at TIMESTAMPTZ,
    website_control_locked BOOLEAN NOT NULL DEFAULT false,
    website_control_expires_at TIMESTAMPTZ,
    duration_days SMALLINT NOT NULL DEFAULT 4 CHECK (duration_days IN (4, 6)),
    activated_at TIMESTAMPTZ,
    triggered_by_phrase_hash TEXT NOT NULL DEFAULT '',
    activated_by_owner_id UUID REFERENCES auth.users(id),
    voice_profile_enrolled BOOLEAN NOT NULL DEFAULT false,
    voice_profile_hash TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.emergency_lock_private ENABLE ROW LEVEL SECURITY;

CREATE POLICY "emergency_lock_private_admin_only" ON public.emergency_lock_private
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Public website maintenance status table: STRICTLY sanitized.
-- NEVER contains Owner Verification status, name, phrase hash, or owner identity.
CREATE TABLE IF NOT EXISTS public.public_website_status (
    singleton_id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (singleton_id = 1),
    restricted BOOLEAN NOT NULL DEFAULT false,
    expires_at TIMESTAMPTZ,
    label TEXT NOT NULL DEFAULT 'Website maintenance / restriction period active' CHECK (char_length(label) <= 80),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.public_website_status ENABLE ROW LEVEL SECURITY;

CREATE POLICY "public_website_status_read_all" ON public.public_website_status
    FOR SELECT USING (true);

CREATE POLICY "public_website_status_admin_write" ON public.public_website_status
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Server-timestamp RPC: activates BOTH Owner Verification & Website Control locks for 4 or 6 days.
-- Rejects unauthorized callers and invalid durations at the database layer.
CREATE OR REPLACE FUNCTION public.activate_emergency_voice_lock(
    p_duration_days SMALLINT,
    p_phrase_hash TEXT,
    p_voice_profile_hash TEXT DEFAULT ''
)
RETURNS public.emergency_lock_private
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_now TIMESTAMPTZ := now();
    v_expires TIMESTAMPTZ;
    v_allowed_hashes TEXT[] := ARRAY[
        encode(digest('I am Shubham and Mahadev not safe', 'sha256'), 'hex'),
        encode(digest('Shubham not safe', 'sha256'), 'hex'),
        encode(digest('I am not safe', 'sha256'), 'hex')
    ];
    v_result public.emergency_lock_private;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Unauthorized: verified owner/admin role required.' USING ERRCODE = '42501';
    END IF;
    IF p_duration_days NOT IN (4, 6) THEN
        RAISE EXCEPTION 'Invalid duration: only 4 or 6 days allowed.' USING ERRCODE = '22023';
    END IF;
    IF NOT (lower(p_phrase_hash) = ANY(v_allowed_hashes)) THEN
        RAISE EXCEPTION 'Unauthorized emergency phrase hash.' USING ERRCODE = '22023';
    END IF;

    v_expires := v_now + make_interval(days => p_duration_days);

    INSERT INTO public.emergency_lock_private (
        singleton_id, owner_verification_locked, owner_verification_expires_at,
        website_control_locked, website_control_expires_at,
        duration_days, activated_at, triggered_by_phrase_hash,
        activated_by_owner_id, voice_profile_enrolled, voice_profile_hash, updated_at
    ) VALUES (
        1, true, v_expires, true, v_expires,
        p_duration_days, v_now, lower(p_phrase_hash),
        auth.uid(), true, COALESCE(p_voice_profile_hash, ''), v_now
    )
    ON CONFLICT (singleton_id) DO UPDATE SET
        owner_verification_locked = true,
        owner_verification_expires_at = v_expires,
        website_control_locked = true,
        website_control_expires_at = v_expires,
        duration_days = p_duration_days,
        activated_at = v_now,
        triggered_by_phrase_hash = lower(p_phrase_hash),
        activated_by_owner_id = auth.uid(),
        voice_profile_enrolled = true,
        voice_profile_hash = COALESCE(NULLIF(p_voice_profile_hash, ''), public.emergency_lock_private.voice_profile_hash),
        updated_at = v_now
    RETURNING * INTO v_result;

    -- Update sanitized public maintenance timer ONLY (zero Owner Verification leakage)
    INSERT INTO public.public_website_status (singleton_id, restricted, expires_at, label, updated_at)
    VALUES (1, true, v_expires, 'Website maintenance / restriction period active', v_now)
    ON CONFLICT (singleton_id) DO UPDATE SET
        restricted = true,
        expires_at = v_expires,
        label = 'Website maintenance / restriction period active',
        updated_at = v_now;

    RETURN v_result;
END;
$$;

-- Server-timestamp RPC: verified owner can deactivate from any device.
CREATE OR REPLACE FUNCTION public.deactivate_emergency_voice_lock(p_confirm TEXT)
RETURNS public.emergency_lock_private
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_now TIMESTAMPTZ := now();
    v_result public.emergency_lock_private;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Unauthorized: verified owner/admin role required.' USING ERRCODE = '42501';
    END IF;
    IF upper(btrim(COALESCE(p_confirm, ''))) <> 'UNLOCK' THEN
        RAISE EXCEPTION 'Confirmation text UNLOCK required.' USING ERRCODE = '22023';
    END IF;

    UPDATE public.emergency_lock_private SET
        owner_verification_locked = false,
        owner_verification_expires_at = NULL,
        website_control_locked = false,
        website_control_expires_at = NULL,
        activated_at = NULL,
        triggered_by_phrase_hash = '',
        updated_at = v_now
    WHERE singleton_id = 1
    RETURNING * INTO v_result;

    UPDATE public.public_website_status SET
        restricted = false,
        expires_at = NULL,
        updated_at = v_now
    WHERE singleton_id = 1;

    RETURN v_result;
END;
$$;

-- Public-safe RPC returning ONLY generic website restriction timer & server timestamp.
CREATE OR REPLACE FUNCTION public.get_public_website_lock_status()
RETURNS JSONB
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT jsonb_build_object(
        'restricted', COALESCE(s.restricted AND s.expires_at > now(), false),
        'restrictionExpiresAtEpochMs', CASE WHEN s.restricted AND s.expires_at > now() THEN (EXTRACT(EPOCH FROM s.expires_at) * 1000)::BIGINT ELSE 0 END,
        'serverTimeEpochMs', (EXTRACT(EPOCH FROM now()) * 1000)::BIGINT,
        'label', 'Website maintenance / restriction period active'
    )
    FROM (SELECT 1 AS id) anchor
    LEFT JOIN public.public_website_status s ON s.singleton_id = anchor.id;
$$;

-- ============================================================================
-- 8. Product Refund ON/OFF Management & Backend Enforcement
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.store_refund_settings (
    singleton_id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (singleton_id = 1),
    product_refund_enabled BOOLEAN NOT NULL DEFAULT true,
    updated_by UUID REFERENCES auth.users(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.store_refund_settings ENABLE ROW LEVEL SECURITY;

CREATE POLICY "store_refund_settings_read_all" ON public.store_refund_settings
    FOR SELECT USING (true);

CREATE POLICY "store_refund_settings_admin_write" ON public.store_refund_settings
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE TABLE IF NOT EXISTS public.product_refund_settings (
    product_id BIGINT PRIMARY KEY,
    refund_enabled BOOLEAN NOT NULL DEFAULT true,
    updated_by UUID REFERENCES auth.users(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.product_refund_settings ENABLE ROW LEVEL SECURITY;

CREATE POLICY "product_refund_settings_read_all" ON public.product_refund_settings
    FOR SELECT USING (true);

CREATE POLICY "product_refund_settings_admin_write" ON public.product_refund_settings
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE TABLE IF NOT EXISTS public.refund_requests (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES auth.users(id),
    order_number TEXT NOT NULL,
    product_id BIGINT NOT NULL,
    reason TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'requested' CHECK (status IN ('requested', 'approved', 'rejected', 'refunded')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.refund_requests ENABLE ROW LEVEL SECURITY;

CREATE POLICY "refund_requests_read_own_or_admin" ON public.refund_requests
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

-- Strict backend check: deny refund requests if global toggle OR product toggle is OFF.
CREATE POLICY "refund_requests_insert_when_enabled" ON public.refund_requests
    FOR INSERT WITH CHECK (
        user_id = auth.uid() AND
        status = 'requested' AND
        COALESCE((SELECT product_refund_enabled FROM public.store_refund_settings WHERE singleton_id = 1), false) = true AND
        COALESCE((SELECT refund_enabled FROM public.product_refund_settings WHERE product_id = refund_requests.product_id), true) = true
    );

CREATE POLICY "refund_requests_admin_manage" ON public.refund_requests
    FOR UPDATE USING (public.is_admin()) WITH CHECK (public.is_admin());


