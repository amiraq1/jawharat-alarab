-- ============================================================
-- Jawharat Al-Arab (Hay Al-Wafaa Branch) — Production Schema v1.5
-- Safe for both fresh installs and SQL Editor re-runs
-- ============================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Enums (Idempotent)
DO $$ BEGIN
  CREATE TYPE fulfillment_type AS ENUM ('delivery', 'pickup');
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

DO $$ BEGIN
  CREATE TYPE payment_method AS ENUM ('cod', 'zaincash', 'qicard');
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

DO $$ BEGIN
  CREATE TYPE order_status AS ENUM (
    'pending',
    'confirmed',
    'preparing',
    'out_for_delivery',
    'ready_for_pickup',
    'delivered',
    'cancelled'
  );
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

DO $$ BEGIN
  CREATE TYPE staff_role AS ENUM ('admin', 'staff');
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

-- 2. Helper Functions (Timestamp & Phone Normalization)
CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
  NEW.updated_at := now();
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION normalize_iq_phone(raw_phone TEXT)
RETURNS TEXT
LANGUAGE plpgsql
IMMUTABLE
SET search_path = public
AS $$
DECLARE
  cleaned TEXT;
BEGIN
  IF raw_phone IS NULL THEN
    RETURN '';
  END IF;

  cleaned := translate(
    raw_phone,
    '٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹',
    '01234567890123456789'
  );
  cleaned := regexp_replace(cleaned, '[^0-9]', '', 'g');

  IF cleaned ~ '^009647[0-9]{9}$' THEN
    cleaned := '0' || substring(cleaned FROM 6);
  ELSIF cleaned ~ '^9647[0-9]{9}$' THEN
    cleaned := '0' || substring(cleaned FROM 4);
  END IF;

  RETURN cleaned;
END;
$$;

-- 3. Branches
CREATE TABLE IF NOT EXISTS branches (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  slug TEXT NOT NULL UNIQUE,
  name_ar TEXT NOT NULL,
  city_ar TEXT NOT NULL DEFAULT 'النجف الأشرف',
  address_ar TEXT NOT NULL,
  whatsapp_phone TEXT NOT NULL CHECK (whatsapp_phone ~ '^9647[0-9]{9}$'),
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 4. Staff Profiles (linked to Supabase Auth — Public Sign Ups MUST be disabled)
CREATE TABLE IF NOT EXISTS staff_profiles (
  user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  branch_id UUID NOT NULL REFERENCES branches(id),
  role staff_role NOT NULL DEFAULT 'staff',
  full_name TEXT NOT NULL,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 5. Categories (Global — Admin Managed)
CREATE TABLE IF NOT EXISTS categories (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  slug TEXT NOT NULL UNIQUE,
  name_ar TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 6. Products (Global Catalog — Admin Managed; Branch Stock in product_variants)
CREATE TABLE IF NOT EXISTS products (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  slug TEXT UNIQUE,
  category_id UUID NOT NULL REFERENCES categories(id),
  name_ar TEXT NOT NULL,
  description_ar TEXT NOT NULL DEFAULT '',
  base_price_iqd INTEGER NOT NULL CHECK (base_price_iqd > 0),
  compare_at_price_iqd INTEGER CHECK (compare_at_price_iqd IS NULL OR compare_at_price_iqd > base_price_iqd),
  badge_ar TEXT,
  main_image_url TEXT NOT NULL DEFAULT '',
  is_featured BOOLEAN NOT NULL DEFAULT FALSE,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Upgrade guards for v1.1 -> v1.3 databases
ALTER TABLE products ADD COLUMN IF NOT EXISTS slug TEXT;
ALTER TABLE products ALTER COLUMN main_image_url SET DEFAULT '';
DO $$ BEGIN
  ALTER TABLE products ADD CONSTRAINT products_slug_key UNIQUE (slug);
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

CREATE INDEX IF NOT EXISTS idx_products_category_active ON products(category_id, is_active);

DROP TRIGGER IF EXISTS trg_products_updated_at ON products;
CREATE TRIGGER trg_products_updated_at
  BEFORE UPDATE ON products
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 7. Product Variants (Color + Size + Branch Stock)
CREATE TABLE IF NOT EXISTS product_variants (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  product_id UUID NOT NULL REFERENCES products(id) ON DELETE CASCADE,
  branch_id UUID NOT NULL REFERENCES branches(id),
  sku TEXT UNIQUE,
  color_name_ar TEXT NOT NULL,
  color_hex TEXT NOT NULL CHECK (color_hex ~ '^#[0-9A-Fa-f]{6}$'),
  size_label TEXT NOT NULL,
  price_override_iqd INTEGER CHECK (price_override_iqd IS NULL OR price_override_iqd > 0),
  stock_qty INTEGER NOT NULL DEFAULT 0 CHECK (stock_qty >= 0),
  image_url TEXT,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (product_id, branch_id, color_name_ar, size_label)
);

CREATE INDEX IF NOT EXISTS idx_variants_product_branch ON product_variants(product_id, branch_id, is_active);

DROP TRIGGER IF EXISTS trg_variants_updated_at ON product_variants;
CREATE TRIGGER trg_variants_updated_at
  BEFORE UPDATE ON product_variants
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 8. Delivery Areas
CREATE TABLE IF NOT EXISTS delivery_areas (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  branch_id UUID NOT NULL REFERENCES branches(id),
  name_ar TEXT NOT NULL,
  fee_iqd INTEGER NOT NULL CHECK (fee_iqd >= 0),
  sort_order INTEGER NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE
);

ALTER TABLE delivery_areas DROP CONSTRAINT IF EXISTS delivery_areas_branch_id_name_ar_key;
DO $$ BEGIN
  ALTER TABLE delivery_areas ADD CONSTRAINT delivery_areas_branch_name_key UNIQUE (branch_id, name_ar);
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

-- 9. Order Sequence & Orders
CREATE SEQUENCE IF NOT EXISTS order_code_seq START 1001;

CREATE TABLE IF NOT EXISTS orders (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  request_id UUID NOT NULL UNIQUE,
  order_code TEXT NOT NULL UNIQUE DEFAULT ('JA-' || nextval('order_code_seq')::TEXT),
  tracking_token UUID NOT NULL DEFAULT gen_random_uuid(),
  branch_id UUID NOT NULL REFERENCES branches(id),
  customer_name TEXT NOT NULL CHECK (char_length(trim(customer_name)) >= 2),
  customer_phone TEXT NOT NULL CHECK (customer_phone ~ '^07[0-9]{9}$'),
  fulfillment fulfillment_type NOT NULL DEFAULT 'delivery',
  delivery_area_id UUID REFERENCES delivery_areas(id),
  address_note TEXT NOT NULL DEFAULT '',
  payment payment_method NOT NULL DEFAULT 'cod',
  subtotal_iqd INTEGER NOT NULL CHECK (subtotal_iqd > 0),
  delivery_fee_iqd INTEGER NOT NULL DEFAULT 0 CHECK (delivery_fee_iqd >= 0),
  total_iqd INTEGER NOT NULL CHECK (total_iqd > 0),
  status order_status NOT NULL DEFAULT 'pending',
  notified_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT chk_delivery_address_required CHECK (
    fulfillment = 'pickup'
    OR (delivery_area_id IS NOT NULL AND char_length(trim(address_note)) >= 5)
  )
);

CREATE INDEX IF NOT EXISTS idx_orders_branch_status ON orders(branch_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_code_token ON orders(order_code, tracking_token);

DROP TRIGGER IF EXISTS trg_orders_updated_at ON orders;
CREATE TRIGGER trg_orders_updated_at
  BEFORE UPDATE ON orders
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 10. Order Items (Immutable Snapshot)
CREATE TABLE IF NOT EXISTS order_items (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
  variant_id UUID NOT NULL REFERENCES product_variants(id),
  product_name_ar TEXT NOT NULL,
  color_name_ar TEXT NOT NULL,
  size_label TEXT NOT NULL,
  unit_price_iqd INTEGER NOT NULL CHECK (unit_price_iqd > 0),
  qty INTEGER NOT NULL CHECK (qty > 0 AND qty <= 20),
  line_total_iqd INTEGER NOT NULL CHECK (line_total_iqd > 0)
);

CREATE INDEX IF NOT EXISTS idx_order_items_order ON order_items(order_id);

-- 11. Trigger: Strict Status Transitions + Restock on Cancellation
CREATE OR REPLACE FUNCTION handle_order_status_change()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_allowed BOOLEAN := FALSE;
BEGIN
  IF OLD.status = NEW.status THEN
    RETURN NEW;
  END IF;

  IF OLD.status = 'cancelled' THEN
    RAISE EXCEPTION 'CANNOT_REOPEN_CANCELLED_ORDER';
  END IF;

  IF OLD.status = 'delivered' THEN
    RAISE EXCEPTION 'CANNOT_MODIFY_DELIVERED_ORDER';
  END IF;

  v_allowed := CASE OLD.status
    WHEN 'pending' THEN NEW.status IN ('confirmed', 'preparing', 'cancelled')
    WHEN 'confirmed' THEN NEW.status IN ('preparing', 'cancelled')
    WHEN 'preparing' THEN NEW.status IN ('out_for_delivery', 'ready_for_pickup', 'cancelled')
    WHEN 'out_for_delivery' THEN NEW.status IN ('delivered', 'cancelled')
    WHEN 'ready_for_pickup' THEN NEW.status IN ('delivered', 'cancelled')
    ELSE FALSE
  END;

  IF NOT v_allowed THEN
    RAISE EXCEPTION 'INVALID_STATUS_TRANSITION';
  END IF;

  IF NEW.status = 'cancelled' THEN
    PERFORM 1
    FROM product_variants pv
    JOIN order_items oi ON oi.variant_id = pv.id
    WHERE oi.order_id = OLD.id
    ORDER BY pv.id
    FOR UPDATE OF pv;

    UPDATE product_variants pv
    SET stock_qty = pv.stock_qty + oi.qty,
        updated_at = now()
    FROM order_items oi
    WHERE oi.order_id = OLD.id
      AND pv.id = oi.variant_id;
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_orders_status_guard ON orders;
CREATE TRIGGER trg_orders_status_guard
  BEFORE UPDATE OF status ON orders
  FOR EACH ROW EXECUTE FUNCTION handle_order_status_change();

-- ============================================================
-- Staff Authorization Helpers & Row Level Security (RLS)
-- ============================================================

CREATE OR REPLACE FUNCTION is_branch_staff(target_branch_id UUID DEFAULT NULL)
RETURNS BOOLEAN
LANGUAGE SQL
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM staff_profiles sp
    WHERE sp.user_id = auth.uid()
      AND sp.is_active = TRUE
      AND (target_branch_id IS NULL OR sp.branch_id = target_branch_id OR sp.role = 'admin')
  );
$$;

CREATE OR REPLACE FUNCTION is_admin()
RETURNS BOOLEAN
LANGUAGE SQL
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM staff_profiles sp
    WHERE sp.user_id = auth.uid()
      AND sp.is_active = TRUE
      AND sp.role = 'admin'
  );
$$;

ALTER TABLE branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE staff_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE products ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_variants ENABLE ROW LEVEL SECURITY;
ALTER TABLE delivery_areas ENABLE ROW LEVEL SECURITY;
ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_items ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "public_read_branches" ON branches;
CREATE POLICY "public_read_branches" ON branches FOR SELECT USING (is_active = TRUE);

DROP POLICY IF EXISTS "public_read_categories" ON categories;
CREATE POLICY "public_read_categories" ON categories FOR SELECT USING (is_active = TRUE);

DROP POLICY IF EXISTS "public_read_products" ON products;
CREATE POLICY "public_read_products" ON products FOR SELECT USING (is_active = TRUE);

DROP POLICY IF EXISTS "public_read_variants" ON product_variants;
CREATE POLICY "public_read_variants" ON product_variants FOR SELECT USING (is_active = TRUE);

DROP POLICY IF EXISTS "public_read_delivery_areas" ON delivery_areas;
CREATE POLICY "public_read_delivery_areas" ON delivery_areas FOR SELECT USING (is_active = TRUE);

DROP POLICY IF EXISTS "admin_manage_branches" ON branches;
CREATE POLICY "admin_manage_branches" ON branches FOR ALL USING (is_admin()) WITH CHECK (is_admin());

DROP POLICY IF EXISTS "staff_read_own_profile" ON staff_profiles;
CREATE POLICY "staff_read_own_profile" ON staff_profiles FOR SELECT USING (user_id = auth.uid() OR is_admin());

DROP POLICY IF EXISTS "admin_manage_staff_profiles" ON staff_profiles;
CREATE POLICY "admin_manage_staff_profiles" ON staff_profiles FOR ALL USING (is_admin()) WITH CHECK (is_admin());

DROP POLICY IF EXISTS "admin_manage_categories" ON categories;
CREATE POLICY "admin_manage_categories" ON categories FOR ALL USING (is_admin()) WITH CHECK (is_admin());

DROP POLICY IF EXISTS "admin_manage_products" ON products;
CREATE POLICY "admin_manage_products" ON products FOR ALL USING (is_admin()) WITH CHECK (is_admin());

DROP POLICY IF EXISTS "staff_manage_variants" ON product_variants;
CREATE POLICY "staff_manage_variants" ON product_variants FOR ALL USING (is_branch_staff(branch_id)) WITH CHECK (is_branch_staff(branch_id));

DROP POLICY IF EXISTS "staff_manage_delivery_areas" ON delivery_areas;
CREATE POLICY "staff_manage_delivery_areas" ON delivery_areas FOR ALL USING (is_branch_staff(branch_id)) WITH CHECK (is_branch_staff(branch_id));

DROP POLICY IF EXISTS "staff_read_orders" ON orders;
CREATE POLICY "staff_read_orders" ON orders FOR SELECT USING (is_branch_staff(branch_id));

DROP POLICY IF EXISTS "staff_update_order_status" ON orders;
CREATE POLICY "staff_update_order_status" ON orders FOR UPDATE USING (is_branch_staff(branch_id)) WITH CHECK (is_branch_staff(branch_id));

DROP POLICY IF EXISTS "staff_read_order_items" ON order_items;
CREATE POLICY "staff_read_order_items" ON order_items FOR SELECT USING (
  EXISTS (SELECT 1 FROM orders o WHERE o.id = order_items.order_id AND is_branch_staff(o.branch_id))
);

-- ============================================================
-- Explicit Table Grants (Required by Supabase PostgREST)
-- ============================================================

REVOKE ALL ON branches, staff_profiles, categories, products,
  product_variants, delivery_areas, orders, order_items
  FROM PUBLIC, anon, authenticated;

GRANT SELECT ON branches, categories, products, product_variants, delivery_areas
  TO anon, authenticated;

GRANT INSERT, UPDATE, DELETE ON branches, staff_profiles, categories, products, product_variants, delivery_areas
  TO authenticated;

GRANT SELECT ON staff_profiles, orders, order_items
  TO authenticated;

GRANT UPDATE (status) ON orders
  TO authenticated;

GRANT ALL ON ALL TABLES IN SCHEMA public TO service_role;
GRANT USAGE, SELECT ON SEQUENCE order_code_seq TO service_role;

-- ============================================================
-- Helper: Format Order Response Payload
-- ============================================================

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
BEGIN
  SELECT * INTO v_order FROM orders WHERE id = p_order_id;
  SELECT * INTO v_branch FROM branches WHERE id = v_order.branch_id;
  SELECT name_ar INTO v_area_name FROM delivery_areas WHERE id = v_order.delivery_area_id;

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
    'notification_text', format(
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
    )
  );
END;
$$;

-- ============================================================
-- Atomic Idempotent RPC: place_order (service_role ONLY)
-- ============================================================

CREATE OR REPLACE FUNCTION place_order(
  p_request_id UUID,
  p_branch_slug TEXT,
  p_customer_name TEXT,
  p_customer_phone TEXT,
  p_fulfillment fulfillment_type,
  p_delivery_area_id UUID,
  p_address_note TEXT,
  p_items JSONB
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
    WHERE id = p_delivery_area_id AND branch_id = v_branch.id AND is_active = TRUE;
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

-- ============================================================
-- Safe Guest Tracking RPC: get_order_by_token
-- ============================================================

CREATE OR REPLACE FUNCTION get_order_by_token(
  p_order_code TEXT,
  p_tracking_token UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_result JSONB;
BEGIN
  SELECT jsonb_build_object(
    'order_code', o.order_code,
    'status', o.status,
    'fulfillment', o.fulfillment,
    'subtotal_iqd', o.subtotal_iqd,
    'delivery_fee_iqd', o.delivery_fee_iqd,
    'total_iqd', o.total_iqd,
    'created_at', o.created_at,
    'items', COALESCE((
      SELECT jsonb_agg(jsonb_build_object(
        'product_name_ar', oi.product_name_ar,
        'color_name_ar', oi.color_name_ar,
        'size_label', oi.size_label,
        'qty', oi.qty,
        'line_total_iqd', oi.line_total_iqd
      ))
      FROM order_items oi WHERE oi.order_id = o.id
    ), '[]'::JSONB)
  ) INTO v_result
  FROM orders o
  WHERE o.order_code = p_order_code
    AND o.tracking_token = p_tracking_token;

  RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB)
  TO service_role;

REVOKE ALL ON FUNCTION build_order_response(UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION build_order_response(UUID) TO service_role;

REVOKE ALL ON FUNCTION get_order_by_token(TEXT, UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION get_order_by_token(TEXT, UUID) TO anon, authenticated, service_role;

-- ============================================================
-- Storage Bucket & RLS Policies (product-images)
-- ============================================================

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
  'product-images',
  'product-images',
  TRUE,
  2097152,
  ARRAY['image/webp', 'image/jpeg', 'image/png']
)
ON CONFLICT (id) DO NOTHING;

DROP POLICY IF EXISTS "public_read_product_images" ON storage.objects;
CREATE POLICY "public_read_product_images"
  ON storage.objects FOR SELECT
  USING (bucket_id = 'product-images');

DROP POLICY IF EXISTS "staff_upload_product_images" ON storage.objects;
CREATE POLICY "staff_upload_product_images"
  ON storage.objects FOR INSERT
  WITH CHECK (bucket_id = 'product-images' AND public.is_admin());

DROP POLICY IF EXISTS "staff_update_product_images" ON storage.objects;
CREATE POLICY "staff_update_product_images"
  ON storage.objects FOR UPDATE
  USING (bucket_id = 'product-images' AND public.is_admin())
  WITH CHECK (bucket_id = 'product-images' AND public.is_admin());

DROP POLICY IF EXISTS "staff_delete_product_images" ON storage.objects;
CREATE POLICY "staff_delete_product_images"
  ON storage.objects FOR DELETE
  USING (bucket_id = 'product-images' AND public.is_admin());

-- ============================================================
-- Seed Data: Hay Al-Wafaa Branch, Delivery Areas & Starter Catalog
-- ⚠️ IMPORTANT: Replace 9647800000000 with the real Hay Al-Wafaa WhatsApp number!
-- ============================================================

INSERT INTO branches (slug, name_ar, address_ar, whatsapp_phone)
VALUES ('hay-al-wafaa', 'فرع حي الوفاء', 'النجف الأشرف - حي الوفاء - شارع المطار', '9647800000000')
ON CONFLICT (slug) DO NOTHING;

INSERT INTO categories (slug, name_ar, sort_order) VALUES
  ('men', 'رجالي', 1),
  ('women', 'نسائي', 2),
  ('youth-kids', 'شبابي وأطفال', 3)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO delivery_areas (branch_id, name_ar, fee_iqd, sort_order)
SELECT id, area_name, fee, ord
FROM branches,
(VALUES
  ('حي الوفاء (توصيل سريع)', 2000, 1),
  ('حي الميلاد / حي السلام / الجمعية', 3000, 2),
  ('مركز النجف / حي الأمير / الغدير', 3000, 3),
  ('الكوفة وضواحيها', 4000, 4)
) AS t(area_name, fee, ord)
WHERE slug = 'hay-al-wafaa'
ON CONFLICT (branch_id, name_ar) DO NOTHING;

INSERT INTO products (slug, category_id, name_ar, description_ar, base_price_iqd, compare_at_price_iqd, badge_ar, is_featured)
SELECT v.slug, c.id, v.name_ar, v.desc_ar, v.price, v.old_price, v.badge, TRUE
FROM (VALUES
  ('classic-navy-blazer', 'men', 'جاكيت بليزر كاجوال كلاسيك', 'بليزر رجالي بخامة كتان مريحة متوفر في فرع حي الوفاء.', 65000, 78000, 'خصم 17%'),
  ('sage-pleated-dress', 'women', 'فستان بليسيه محتشم بحزام ذهبي', 'فستان طويل بكسرات ناعمة وحزام خصر ذهبي رفيع.', 54000, 65000, 'الأكثر طلباً'),
  ('beige-hoodie-jeans-set', 'youth-kids', 'طقم هودي محبوك مع جينز كاجوال', 'طقم عملي دافئ للاستخدام اليومي.', 49000, 58000, 'طقم متكامل')
) AS v(slug, cat_slug, name_ar, desc_ar, price, old_price, badge)
JOIN categories c ON c.slug = v.cat_slug
ON CONFLICT (slug) DO NOTHING;

INSERT INTO product_variants (product_id, branch_id, sku, color_name_ar, color_hex, size_label, stock_qty)
SELECT p.id, b.id, v.sku, v.color_ar, v.hex, v.sz, v.qty
FROM (VALUES
  ('classic-navy-blazer', 'JA-BLZ-NVY-L', 'كحلي داكن', '#1E293B', 'L', 8),
  ('classic-navy-blazer', 'JA-BLZ-NVY-XL', 'كحلي داكن', '#1E293B', 'XL', 3),
  ('classic-navy-blazer', 'JA-BLZ-NVY-XXL', 'كحلي داكن', '#1E293B', 'XXL', 0),
  ('sage-pleated-dress', 'JA-DRS-SGE-M', 'أخضر مريمي', '#8FA392', 'M', 6),
  ('sage-pleated-dress', 'JA-DRS-SGE-L', 'أخضر مريمي', '#8FA392', 'L', 4),
  ('beige-hoodie-jeans-set', 'JA-SET-BGE-10', 'بيج / جينز', '#CFC1AD', '10-12 سنة', 5),
  ('beige-hoodie-jeans-set', 'JA-SET-BGE-S', 'بيج / جينز', '#CFC1AD', 'S', 3)
) AS v(prod_slug, sku, color_ar, hex, sz, qty)
JOIN products p ON p.slug = v.prod_slug
JOIN branches b ON b.slug = 'hay-al-wafaa'
ON CONFLICT (product_id, branch_id, color_name_ar, size_label) DO NOTHING;
