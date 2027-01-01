-- Order Integrity Regression Suite (PG16)
\set ON_ERROR_STOP on

BEGIN;

DO $$
DECLARE
  v_branch_id UUID;
  v_area1 UUID;
  v_area2 UUID;
  v_var UUID;
  v_unit_price INT;
  v_stock0 INT;
  v_stock_after INT;
  v_orders_before INT;
  v_orders_after INT;
  v_req1 UUID := gen_random_uuid();
  v_req2 UUID := gen_random_uuid();
  v_res1 JSONB;
  v_res2 JSONB;
  v_res3 JSONB;
  v_err TEXT;
BEGIN
  SELECT id INTO v_branch_id FROM branches WHERE slug = 'hay-al-wafaa' LIMIT 1;
  SELECT id INTO v_area1 FROM delivery_areas WHERE branch_id = v_branch_id AND is_active ORDER BY sort_order LIMIT 1;
  SELECT id INTO v_area2 FROM delivery_areas WHERE branch_id = v_branch_id AND is_active ORDER BY sort_order OFFSET 1 LIMIT 1;
  SELECT pv.id, COALESCE(pv.price_override_iqd, p.base_price_iqd), pv.stock_qty
  INTO v_var, v_unit_price, v_stock0
  FROM product_variants pv
  JOIN products p ON p.id = pv.product_id
  WHERE pv.branch_id = v_branch_id AND pv.stock_qty >= 3 AND pv.is_active AND p.is_active
  ORDER BY pv.id LIMIT 1;

  -- 1. Place initial delivery order
  v_res1 := place_order(
    v_req1, 'hay-al-wafaa', 'أحمد علي', '07801234567',
    'delivery', v_area1, 'قرب جامع حي الوفاء',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    NULL
  );
  IF v_res1->>'notification_text' IS NULL THEN
    RAISE EXCEPTION 'TEST_FAIL: initial order must include notification_text';
  END IF;

  -- 2. Replay while notified_at IS NULL -> notification_text must still be present (retryable alert)
  v_res2 := place_order(
    v_req1, 'hay-al-wafaa', 'أحمد علي', '07801234567',
    'delivery', v_area1, 'قرب جامع حي الوفاء',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    NULL
  );
  IF v_res2->>'notification_text' IS NULL THEN
    RAISE EXCEPTION 'TEST_FAIL: replay before notified_at must still allow Telegram alert';
  END IF;

  -- 3. Mark notified_at, then replay -> notification_text MUST be omitted (NULL) and already_notified = true
  UPDATE orders SET notified_at = now() WHERE id = (v_res1->>'order_id')::UUID;
  v_res2 := place_order(
    v_req1, 'hay-al-wafaa', 'أحمد علي', '07801234567',
    'delivery', v_area1, 'قرب جامع حي الوفاء',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    NULL
  );
  IF v_res2->>'notification_text' IS NOT NULL OR COALESCE((v_res2->>'already_notified')::BOOLEAN, FALSE) <> TRUE THEN
    RAISE EXCEPTION 'TEST_FAIL: replay after notified_at must suppress notification_text (got notif=%, already=%)',
      v_res2->>'notification_text', v_res2->>'already_notified';
  END IF;

  -- 4. Same request_id with DIFFERENT payload -> MUST raise REQUEST_ID_CONFLICT:<order_code>
  SELECT COUNT(*) INTO v_orders_before FROM orders;
  BEGIN
    PERFORM place_order(
      v_req1, 'hay-al-wafaa', 'أحمد علي', '07801234567',
      'delivery', v_area2, 'عنوان مختلف',
      jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
      NULL
    );
    RAISE EXCEPTION 'TEST_FAIL: different payload with same request_id did not fail';
  EXCEPTION WHEN OTHERS THEN
    v_err := SQLERRM;
    IF v_err <> ('REQUEST_ID_CONFLICT:' || (v_res1->>'order_code')) THEN
      RAISE EXCEPTION 'TEST_FAIL: expected REQUEST_ID_CONFLICT:%, got %', (v_res1->>'order_code'), v_err;
    END IF;
  END;
  SELECT COUNT(*) INTO v_orders_after FROM orders;
  IF v_orders_after <> v_orders_before THEN
    RAISE EXCEPTION 'TEST_FAIL: conflict created a duplicate order';
  END IF;

  -- 5. Pickup order ignores delivery_area_id & address_note in request_hash
  v_res3 := place_order(
    v_req2, 'hay-al-wafaa', 'سارة حسن', '07701234567',
    'pickup', v_area1, 'نص مهمل',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    v_unit_price
  );
  v_res3 := place_order(
    v_req2, 'hay-al-wafaa', 'سارة حسن', '07701234567',
    'pickup', NULL, '',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    v_unit_price
  );
  IF v_res3->>'order_id' IS NULL THEN
    RAISE EXCEPTION 'TEST_FAIL: pickup normalization replay failed';
  END IF;

  -- 6. Cancellation restores stock once and cannot reopen
  UPDATE orders SET status = 'cancelled' WHERE id = (v_res1->>'order_id')::UUID;
  UPDATE orders SET status = 'cancelled' WHERE id = (v_res3->>'order_id')::UUID;
  SELECT stock_qty INTO v_stock_after FROM product_variants WHERE id = v_var;
  IF v_stock_after <> v_stock0 THEN
    RAISE EXCEPTION 'TEST_FAIL: stock after cancelling both orders expected %, got %', v_stock0, v_stock_after;
  END IF;

  BEGIN
    UPDATE orders SET status = 'pending' WHERE id = (v_res1->>'order_id')::UUID;
    RAISE EXCEPTION 'TEST_FAIL: cancelled order reopened';
  EXCEPTION WHEN OTHERS THEN
    IF SQLERRM <> 'CANNOT_REOPEN_CANCELLED_ORDER' THEN
      RAISE EXCEPTION 'TEST_FAIL: unexpected error reopening cancelled order: %', SQLERRM;
    END IF;
  END;

  -- 7. Retrying an already-committed request_id after a price change returns the original order (no duplicate, no PRICE_CHANGED)
  UPDATE products
  SET base_price_iqd = base_price_iqd + 10000,
      compare_at_price_iqd = NULL
  WHERE id = (SELECT product_id FROM product_variants WHERE id = v_var);

  v_res2 := place_order(
    v_req1, 'hay-al-wafaa', 'أحمد علي', '07801234567',
    'delivery', v_area1, 'قرب جامع حي الوفاء',
    jsonb_build_array(jsonb_build_object('variant_id', v_var, 'qty', 1)),
    (v_res1->>'total_iqd')::INT
  );
  IF v_res2->>'order_id' <> v_res1->>'order_id' OR (v_res2->>'total_iqd')::INT <> (v_res1->>'total_iqd')::INT THEN
    RAISE EXCEPTION 'TEST_FAIL: retry after price change must return original order';
  END IF;

  RAISE NOTICE 'ALL_ORDER_INTEGRITY_SQL_TESTS_PASSED';
END $$;

ROLLBACK;
