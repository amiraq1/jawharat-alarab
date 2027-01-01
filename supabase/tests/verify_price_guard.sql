-- Automated PostgreSQL 16 Verification Suite for 001 + 002 + 003_price_guard.sql
\set ON_ERROR_STOP on

-- كل ما ينشئه الاختبار يُلغى في النهاية (لا طلبات وهمية ولا خصم مخزون)
BEGIN;

DO $$
DECLARE
  v_overload_count INT;
  v_anon_exec BOOLEAN;
  v_auth_exec BOOLEAN;
  v_svc_exec BOOLEAN;
  v_branch_id UUID;
  v_area_id UUID;
  v_area_fee INT;
  v_variant_id UUID;
  v_unit_price INT;
  v_stock_before INT;
  v_stock_after INT;
  v_orders_before INT;
  v_orders_after INT;
  v_res JSONB;
  v_err TEXT;
BEGIN
  -- 1. Single overload check (prevents PostgREST PGRST203)
  SELECT COUNT(*) INTO v_overload_count
  FROM pg_proc p
  JOIN pg_namespace n ON n.oid = p.pronamespace
  WHERE n.nspname = 'public' AND p.proname = 'place_order';

  IF v_overload_count <> 1 THEN
    RAISE EXCEPTION 'TEST_FAIL: expected exactly 1 place_order overload, found %', v_overload_count;
  END IF;

  -- 2. Strict service_role-only execution privileges
  SELECT
    has_function_privilege('anon', 'public.place_order(uuid,text,text,text,fulfillment_type,uuid,text,jsonb,integer)', 'EXECUTE'),
    has_function_privilege('authenticated', 'public.place_order(uuid,text,text,text,fulfillment_type,uuid,text,jsonb,integer)', 'EXECUTE'),
    has_function_privilege('service_role', 'public.place_order(uuid,text,text,text,fulfillment_type,uuid,text,jsonb,integer)', 'EXECUTE')
  INTO v_anon_exec, v_auth_exec, v_svc_exec;

  IF v_anon_exec OR v_auth_exec OR NOT v_svc_exec THEN
    RAISE EXCEPTION 'TEST_FAIL: invalid privileges anon=% auth=% svc=%', v_anon_exec, v_auth_exec, v_svc_exec;
  END IF;

  -- Pick seeded branch, area, and in-stock variant
  SELECT id INTO v_branch_id FROM branches WHERE slug = 'hay-al-wafaa' LIMIT 1;
  SELECT id, fee_iqd INTO v_area_id, v_area_fee FROM delivery_areas WHERE branch_id = v_branch_id AND is_active LIMIT 1;
  SELECT pv.id, COALESCE(pv.price_override_iqd, p.base_price_iqd), pv.stock_qty
  INTO v_variant_id, v_unit_price, v_stock_before
  FROM product_variants pv
  JOIN products p ON p.id = pv.product_id
  WHERE pv.branch_id = v_branch_id AND pv.stock_qty >= 2
    AND pv.is_active AND p.is_active
  ORDER BY pv.id
  LIMIT 1;

  IF v_area_id IS NULL OR v_variant_id IS NULL THEN
    RAISE EXCEPTION 'TEST_SETUP: no active delivery area or variant with stock >= 2';
  END IF;

  -- 3. Stale expected_total_iqd MUST fail with PRICE_CHANGED:<actual> and roll back
  SELECT COUNT(*) INTO v_orders_before FROM orders;
  BEGIN
    PERFORM place_order(
      gen_random_uuid(), 'hay-al-wafaa', 'اختبار سباق', '07801234567',
      'delivery', v_area_id, 'قرب جامع حي الوفاء',
      jsonb_build_array(jsonb_build_object('variant_id', v_variant_id, 'qty', 1)),
      (v_unit_price + v_area_fee) - 1000
    );
    RAISE EXCEPTION 'TEST_FAIL: stale expected_total_iqd did not fail';
  EXCEPTION WHEN OTHERS THEN
    v_err := SQLERRM;
    IF v_err <> ('PRICE_CHANGED:' || (v_unit_price + v_area_fee)::TEXT) THEN
      RAISE EXCEPTION 'TEST_FAIL: expected PRICE_CHANGED:%, got %', (v_unit_price + v_area_fee), v_err;
    END IF;
  END;

  SELECT COUNT(*) INTO v_orders_after FROM orders;
  SELECT stock_qty INTO v_stock_after FROM product_variants WHERE id = v_variant_id;
  IF v_orders_after <> v_orders_before OR v_stock_after <> v_stock_before THEN
    RAISE EXCEPTION 'TEST_FAIL: rollback violated on PRICE_CHANGED';
  END IF;

  -- 4. Matching expected_total_iqd MUST succeed and match order_items sum
  v_res := place_order(
    gen_random_uuid(), 'hay-al-wafaa', 'اختبار مطابق', '07801234567',
    'delivery', v_area_id, 'قرب جامع حي الوفاء',
    jsonb_build_array(jsonb_build_object('variant_id', v_variant_id, 'qty', 1)),
    v_unit_price + v_area_fee
  );
  IF (v_res->>'total_iqd')::INT <> (v_unit_price + v_area_fee) THEN
    RAISE EXCEPTION 'TEST_FAIL: unexpected total %', v_res->>'total_iqd';
  END IF;

  -- 5. NULL expected_total_iqd (backward-compatible Android client) MUST succeed
  v_res := place_order(
    gen_random_uuid(), 'hay-al-wafaa', 'اختبار قديم', '07801234568',
    'pickup', NULL, '',
    jsonb_build_array(jsonb_build_object('variant_id', v_variant_id, 'qty', 1)),
    NULL
  );
  IF (v_res->>'total_iqd')::INT <> v_unit_price THEN
    RAISE EXCEPTION 'TEST_FAIL: NULL expected_total failed';
  END IF;

  RAISE NOTICE 'ALL_PRICE_GUARD_SQL_TESTS_PASSED';
END $$;

ROLLBACK;
