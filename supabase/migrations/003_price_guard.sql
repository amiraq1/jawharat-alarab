-- ============================================================
-- Jawharat Al-Arab — Server-Side Price & Delivery Fee Guard (v2.3 / PR #7)
-- Closes the TOCTOU race between client checkout preview and DB order insert.
-- Backward-compatible: p_expected_total_iqd defaults to NULL for older clients;
-- when provided, rejects the transaction with PRICE_CHANGED:<actual_total>
-- before inserting orders or decrementing stock.
-- ============================================================

-- Drop the 8-argument overload first to prevent PostgREST PGRST203 overload ambiguity
DROP FUNCTION IF EXISTS place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB);

CREATE OR REPLACE FUNCTION place_order(
  p_request_id UUID,
  p_branch_slug TEXT,
  p_customer_name TEXT,
  p_customer_phone TEXT,
  p_fulfillment fulfillment_type,
  p_delivery_area_id UUID,
  p_address_note TEXT,
  p_items JSONB,
  p_expected_total_iqd INTEGER DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_existing_id UUID;
  v_branch branches%ROWTYPE;
  v_area delivery_areas%ROWTYPE;
  v_phone TEXT;
  v_address TEXT;
  v_bad_item BOOLEAN;
  v_requested_count INTEGER := 0;
  v_matched_count INTEGER := 0;
  v_total_qty INTEGER := 0;
  v_rec RECORD;
  v_unit_price INTEGER;
  v_subtotal INTEGER := 0;
  v_delivery_fee INTEGER := 0;
  v_total INTEGER := 0;
  v_order orders%ROWTYPE;
BEGIN
  IF p_request_id IS NULL THEN
    RAISE EXCEPTION 'REQUEST_ID_REQUIRED';
  END IF;

  IF p_expected_total_iqd IS NOT NULL AND p_expected_total_iqd < 0 THEN
    RAISE EXCEPTION 'INVALID_EXPECTED_TOTAL';
  END IF;

  PERFORM pg_advisory_xact_lock(hashtext(p_request_id::TEXT));
  SELECT id INTO v_existing_id FROM orders WHERE request_id = p_request_id;
  IF FOUND THEN
    RETURN build_order_response(v_existing_id);
  END IF;

  IF p_customer_name IS NULL OR char_length(trim(p_customer_name)) < 2 THEN
    RAISE EXCEPTION 'INVALID_CUSTOMER_NAME';
  END IF;

  v_phone := normalize_iq_phone(p_customer_phone);
  IF v_phone !~ '^07[0-9]{9}$' THEN
    RAISE EXCEPTION 'INVALID_IRAQI_PHONE';
  END IF;

  v_address := COALESCE(trim(p_address_note), '');
  IF p_fulfillment = 'delivery' AND char_length(v_address) < 5 THEN
    RAISE EXCEPTION 'DELIVERY_ADDRESS_REQUIRED';
  END IF;

  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
    RAISE EXCEPTION 'CART_EMPTY';
  END IF;

  SELECT EXISTS (
    SELECT 1
    FROM jsonb_array_elements(p_items) AS elem
    WHERE jsonb_typeof(elem) <> 'object'
       OR COALESCE(elem->>'variant_id', '') !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
       OR COALESCE(elem->>'qty', '') !~ '^[1-9][0-9]*$'
  ) INTO v_bad_item;

  IF v_bad_item THEN
    RAISE EXCEPTION 'INVALID_ITEM_PAYLOAD';
  END IF;

  SELECT * INTO v_branch FROM branches WHERE slug = p_branch_slug AND is_active = TRUE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'BRANCH_NOT_FOUND';
  END IF;

  IF p_fulfillment = 'delivery' THEN
    SELECT * INTO v_area FROM delivery_areas
    WHERE id = p_delivery_area_id AND branch_id = v_branch.id AND is_active = TRUE
    FOR SHARE;
    IF NOT FOUND THEN
      RAISE EXCEPTION 'DELIVERY_AREA_NOT_FOUND';
    END IF;
    v_delivery_fee := v_area.fee_iqd;
  ELSE
    v_delivery_fee := 0;
  END IF;

  SELECT COUNT(DISTINCT (elem->>'variant_id')::UUID)
  INTO v_requested_count
  FROM jsonb_array_elements(p_items) AS elem;

  FOR v_rec IN
    WITH agg AS (
      SELECT (elem->>'variant_id')::UUID AS variant_id,
             SUM((elem->>'qty')::INTEGER)::INTEGER AS qty
      FROM jsonb_array_elements(p_items) AS elem
      GROUP BY (elem->>'variant_id')::UUID
    )
    SELECT pv.id AS variant_id,
           a.qty,
           pv.stock_qty,
           pv.price_override_iqd,
           p.name_ar,
           p.base_price_iqd
    FROM product_variants pv
    JOIN products p ON p.id = pv.product_id
    JOIN agg a ON a.variant_id = pv.id
    WHERE pv.branch_id = v_branch.id
      AND pv.is_active = TRUE
      AND p.is_active = TRUE
    ORDER BY pv.id
    FOR UPDATE OF pv
    FOR SHARE OF p
  LOOP
    v_matched_count := v_matched_count + 1;

    IF v_rec.qty > 20 THEN
      RAISE EXCEPTION 'MAX_QTY_PER_VARIANT_EXCEEDED';
    END IF;

    v_total_qty := v_total_qty + v_rec.qty;
    IF v_total_qty > 50 THEN
      RAISE EXCEPTION 'MAX_ORDER_ITEMS_EXCEEDED';
    END IF;

    IF v_rec.stock_qty < v_rec.qty THEN
      RAISE EXCEPTION 'INSUFFICIENT_STOCK:%', v_rec.name_ar;
    END IF;

    v_unit_price := COALESCE(v_rec.price_override_iqd, v_rec.base_price_iqd);
    v_subtotal := v_subtotal + (v_unit_price * v_rec.qty);
  END LOOP;

  IF v_matched_count <> v_requested_count THEN
    RAISE EXCEPTION 'VARIANT_NOT_FOUND';
  END IF;

  v_total := v_subtotal + v_delivery_fee;

  -- Server-side Price & Delivery Fee Guard (transactional, before INSERT/stock update)
  IF p_expected_total_iqd IS NOT NULL AND v_total <> p_expected_total_iqd THEN
    RAISE EXCEPTION 'PRICE_CHANGED:%', v_total;
  END IF;

  INSERT INTO orders (
    request_id, branch_id, customer_name, customer_phone, fulfillment,
    delivery_area_id, address_note, payment,
    subtotal_iqd, delivery_fee_iqd, total_iqd
  ) VALUES (
    p_request_id, v_branch.id, trim(p_customer_name), v_phone, p_fulfillment,
    CASE WHEN p_fulfillment = 'delivery' THEN v_area.id ELSE NULL END,
    v_address, 'cod',
    v_subtotal, v_delivery_fee, v_total
  ) RETURNING * INTO v_order;

  FOR v_rec IN
    WITH agg AS (
      SELECT (elem->>'variant_id')::UUID AS variant_id,
             SUM((elem->>'qty')::INTEGER)::INTEGER AS qty
      FROM jsonb_array_elements(p_items) AS elem
      GROUP BY (elem->>'variant_id')::UUID
    )
    SELECT pv.id AS variant_id,
           a.qty,
           pv.color_name_ar,
           pv.size_label,
           pv.price_override_iqd,
           p.name_ar,
           p.base_price_iqd
    FROM product_variants pv
    JOIN products p ON p.id = pv.product_id
    JOIN agg a ON a.variant_id = pv.id
    ORDER BY pv.id
  LOOP
    v_unit_price := COALESCE(v_rec.price_override_iqd, v_rec.base_price_iqd);

    INSERT INTO order_items (
      order_id, variant_id, product_name_ar, color_name_ar, size_label,
      unit_price_iqd, qty, line_total_iqd
    ) VALUES (
      v_order.id, v_rec.variant_id, v_rec.name_ar, v_rec.color_name_ar, v_rec.size_label,
      v_unit_price, v_rec.qty, v_unit_price * v_rec.qty
    );

    UPDATE product_variants
    SET stock_qty = stock_qty - v_rec.qty,
        updated_at = now()
    WHERE id = v_rec.variant_id;
  END LOOP;

  RETURN build_order_response(v_order.id);
END;
$$;

-- Enforce strict service_role-only execution on the updated 9-arg signature
REVOKE ALL ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB, INTEGER)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB, INTEGER)
  TO service_role;
