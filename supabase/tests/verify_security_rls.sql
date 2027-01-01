-- Security, RLS, Grants, and SECURITY DEFINER search_path Verification (PG16)
\set ON_ERROR_STOP on

BEGIN;

-- 1. Every SECURITY DEFINER function in public schema MUST pin search_path = public
DO $$
DECLARE
  v_missing TEXT;
BEGIN
  SELECT string_agg(p.proname, ', ')
  INTO v_missing
  FROM pg_proc p
  JOIN pg_namespace n ON n.oid = p.pronamespace
  WHERE n.nspname = 'public'
    AND p.prosecdef = TRUE
    AND (p.proconfig IS NULL OR NOT ('search_path=public' = ANY(p.proconfig)));

  IF v_missing IS NOT NULL THEN
    RAISE EXCEPTION 'SECURITY_FAIL: SECURITY DEFINER functions missing search_path=public: %', v_missing;
  END IF;
END $$;

-- 2. Seed one order as service_role/postgres to verify tracking & RLS isolation
DO $$
DECLARE
  v_var UUID;
  v_res JSONB;
  v_track JSONB;
  v_cnt INT;
BEGIN
  SELECT pv.id INTO v_var
  FROM product_variants pv
  JOIN branches b ON b.id = pv.branch_id
  WHERE b.slug = 'hay-al-wafaa' AND pv.stock_qty >= 1 AND pv.is_active
  ORDER BY pv.id LIMIT 1;

  v_res := place_order(
    gen_random_uuid(), 'hay-al-wafaa', 'زبون سري', '07801234567',
    'pickup', NULL, '',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    NULL
  );

  -- Verify get_order_by_token leaks NO PII
  v_track := get_order_by_token(v_res->>'order_code', (v_res->>'tracking_token')::UUID);
  IF v_track ? 'customer_name' OR v_track ? 'customer_phone' OR v_track ? 'address_note' OR v_track ? 'tracking_token' THEN
    RAISE EXCEPTION 'SECURITY_FAIL: get_order_by_token leaked PII: %', v_track;
  END IF;

  -- Verify anon/authenticated privileges on sensitive functions
  IF has_function_privilege('anon', 'public.claim_order_notification(uuid,integer)', 'EXECUTE')
     OR has_function_privilege('authenticated', 'public.claim_order_notification(uuid,integer)', 'EXECUTE')
     OR has_function_privilege('anon', 'public.release_order_notification_claim(uuid)', 'EXECUTE')
     OR has_function_privilege('authenticated', 'public.release_order_notification_claim(uuid)', 'EXECUTE') THEN
    RAISE EXCEPTION 'SECURITY_FAIL: notification lease functions executable by anon/authenticated';
  END IF;

  -- Verify anon cannot SELECT orders, order_items, or staff_profiles
  IF has_table_privilege('anon', 'public.orders', 'SELECT')
     OR has_table_privilege('anon', 'public.order_items', 'SELECT')
     OR has_table_privilege('anon', 'public.staff_profiles', 'SELECT') THEN
    RAISE EXCEPTION 'SECURITY_FAIL: anon has SELECT on sensitive table';
  END IF;

  -- Verify authenticated (non-staff) sees 0 rows in orders & order_items under RLS
  SET LOCAL ROLE authenticated;
  SELECT COUNT(*) INTO v_cnt FROM orders;
  IF v_cnt <> 0 THEN
    RAISE EXCEPTION 'SECURITY_FAIL: non-staff authenticated read % orders', v_cnt;
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM order_items;
  IF v_cnt <> 0 THEN
    RAISE EXCEPTION 'SECURITY_FAIL: non-staff authenticated read % order_items', v_cnt;
  END IF;
  RESET ROLE;

  RAISE NOTICE 'ALL_SECURITY_RLS_TESTS_PASSED';
END $$;

ROLLBACK;
