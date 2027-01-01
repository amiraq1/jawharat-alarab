-- ============================================================
-- Jawharat Al-Arab — Migration 004: Idempotency Payload Guard & Alert Dedup
-- Prevents duplicate/stale orders when request_id is reused with edited content,
-- and suppresses duplicate Telegram notifications once notified_at is set.
-- ============================================================

ALTER TABLE orders ADD COLUMN IF NOT EXISTS request_hash TEXT;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS notification_claimed_at TIMESTAMPTZ;

CREATE OR REPLACE FUNCTION build_order_response(p_order_id UUID)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_order orders%ROWTYPE;
  v_branch branches%ROWTYPE;
  v_area_name TEXT;
  v_lines TEXT;
  v_already_notified BOOLEAN;
  v_notif_text TEXT := NULL;
BEGIN
  SELECT * INTO v_order FROM orders WHERE id = p_order_id;
  SELECT * INTO v_branch FROM branches WHERE id = v_order.branch_id;
  SELECT name_ar INTO v_area_name FROM delivery_areas WHERE id = v_order.delivery_area_id;

  v_already_notified := (v_order.notified_at IS NOT NULL);

  IF NOT v_already_notified THEN
    SELECT string_agg(
      format(
        '%s) %s — %s | مقاس %s ×%s (%s د.ع)',
        rn, product_name_ar, color_name_ar, size_label, qty, line_total_iqd::TEXT
      ),
      E'\n'
    ) INTO v_lines
    FROM (
      SELECT row_number() OVER (ORDER BY id) AS rn,
             product_name_ar, color_name_ar, size_label, qty, line_total_iqd
      FROM order_items
      WHERE order_id = v_order.id
    ) t;

    v_notif_text := format(
      E'🛍️ طلب جديد — مول جوهرة العرب (%s)\nرقم الطلب: #%s\nالزبون: %s\nالهاتف: %s\nالاستلام: %s\n──────────\n%s\n──────────\nالإجمالي: %s د.ع (نقداً عند الاستلام)',
      v_branch.name_ar,
      v_order.order_code,
      v_order.customer_name,
      v_order.customer_phone,
      CASE WHEN v_order.fulfillment = 'pickup'
           THEN format('استلام من %s (مجاني)', v_branch.name_ar)
           ELSE COALESCE(v_area_name, '') || ' — ' || v_order.address_note
      END,
      COALESCE(v_lines, ''),
      v_order.total_iqd::TEXT
    );
  END IF;

  RETURN jsonb_build_object(
    'order_id', v_order.id,
    'request_id', v_order.request_id,
    'order_code', v_order.order_code,
    'tracking_token', v_order.tracking_token,
    'status', v_order.status,
    'subtotal_iqd', v_order.subtotal_iqd,
    'delivery_fee_iqd', v_order.delivery_fee_iqd,
    'total_iqd', v_order.total_iqd,
    'branch_whatsapp', v_branch.whatsapp_phone,
    'already_notified', v_already_notified,
    'notification_text', v_notif_text
  );
END;
$$;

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
  v_existing_code TEXT;
  v_existing_hash TEXT;
  v_request_hash TEXT;
  v_canonical_items JSONB;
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

  IF p_customer_name IS NULL OR char_length(trim(p_customer_name)) < 2 THEN
    RAISE EXCEPTION 'INVALID_CUSTOMER_NAME';
  END IF;

  v_phone := normalize_iq_phone(p_customer_phone);
  IF v_phone !~ '^07[0-9]{9}$' THEN
    RAISE EXCEPTION 'INVALID_IRAQI_PHONE';
  END IF;

  v_address := CASE
    WHEN p_fulfillment = 'pickup' THEN ''
    ELSE COALESCE(trim(p_address_note), '')
  END;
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

  SELECT COALESCE(
    jsonb_agg(jsonb_build_object('v', variant_id::TEXT, 'q', qty) ORDER BY variant_id),
    '[]'::JSONB
  )
  INTO v_canonical_items
  FROM (
    SELECT (elem->>'variant_id')::UUID AS variant_id,
           SUM((elem->>'qty')::INTEGER)::INTEGER AS qty
    FROM jsonb_array_elements(p_items) AS elem
    GROUP BY (elem->>'variant_id')::UUID
  ) t;

  v_request_hash := encode(
    sha256(
      convert_to(
        jsonb_build_object(
          'branch_slug', COALESCE(p_branch_slug, ''),
          'customer_name', trim(p_customer_name),
          'customer_phone', v_phone,
          'fulfillment', p_fulfillment::TEXT,
          'delivery_area_id', CASE WHEN p_fulfillment = 'pickup' THEN '' ELSE COALESCE(p_delivery_area_id::TEXT, '') END,
          'address_note', CASE WHEN p_fulfillment = 'pickup' THEN '' ELSE v_address END,
          'items', v_canonical_items
        )::TEXT,
        'UTF8'
      )
    ),
    'hex'
  );

  PERFORM pg_advisory_xact_lock(hashtext(p_request_id::TEXT));
  SELECT id, order_code, request_hash
  INTO v_existing_id, v_existing_code, v_existing_hash
  FROM orders
  WHERE request_id = p_request_id;

  IF FOUND THEN
    IF v_existing_hash IS NOT NULL AND v_existing_hash IS DISTINCT FROM v_request_hash THEN
      RAISE EXCEPTION 'REQUEST_ID_CONFLICT:%', v_existing_code;
    END IF;
    RETURN build_order_response(v_existing_id);
  END IF;

  IF p_expected_total_iqd IS NOT NULL AND p_expected_total_iqd < 0 THEN
    RAISE EXCEPTION 'INVALID_EXPECTED_TOTAL';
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

  IF p_expected_total_iqd IS NOT NULL AND v_total <> p_expected_total_iqd THEN
    RAISE EXCEPTION 'PRICE_CHANGED:%', v_total;
  END IF;

  INSERT INTO orders (
    request_id, request_hash, branch_id, customer_name, customer_phone, fulfillment,
    delivery_area_id, address_note, payment,
    subtotal_iqd, delivery_fee_iqd, total_iqd
  ) VALUES (
    p_request_id, v_request_hash, v_branch.id, trim(p_customer_name), v_phone, p_fulfillment,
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

REVOKE ALL ON FUNCTION build_order_response(UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION build_order_response(UUID) TO service_role;

REVOKE ALL ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB, INTEGER)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB, INTEGER)
  TO service_role;

CREATE OR REPLACE FUNCTION claim_order_notification(
  p_order_id UUID,
  p_lease_seconds INTEGER DEFAULT 30
)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  UPDATE orders
  SET notification_claimed_at = now()
  WHERE id = p_order_id
    AND notified_at IS NULL
    AND (
      notification_claimed_at IS NULL
      OR notification_claimed_at < now() - make_interval(secs => p_lease_seconds)
    );
  RETURN FOUND;
END;
$$;

CREATE OR REPLACE FUNCTION release_order_notification_claim(p_order_id UUID)
RETURNS VOID
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
  UPDATE orders
  SET notification_claimed_at = NULL
  WHERE id = p_order_id AND notified_at IS NULL;
$$;

REVOKE ALL ON FUNCTION claim_order_notification(UUID, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION claim_order_notification(UUID, INTEGER) TO service_role;

REVOKE ALL ON FUNCTION release_order_notification_claim(UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION release_order_notification_claim(UUID) TO service_role;
