-- ============================================================
-- Jawharat Al-Arab — Idempotent Upgrade Migration (v1.1/v1.2 -> v1.5)
-- Safe to run on top of an existing 001_initial_schema.sql via Supabase CLI
-- as well as on fresh databases right after 001_initial_schema.sql.
-- ============================================================

-- 1. Schema upgrade guards & duplicate constraint cleanup
ALTER TABLE products ADD COLUMN IF NOT EXISTS slug TEXT;
ALTER TABLE products ALTER COLUMN main_image_url SET DEFAULT '';

DO $$ BEGIN
  ALTER TABLE products ADD CONSTRAINT products_slug_key UNIQUE (slug);
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

ALTER TABLE delivery_areas DROP CONSTRAINT IF EXISTS delivery_areas_branch_id_name_ar_key;
DO $$ BEGIN
  ALTER TABLE delivery_areas ADD CONSTRAINT delivery_areas_branch_name_key UNIQUE (branch_id, name_ar);
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;

-- 2. Restrict shared product-images storage writes to admins (matches admin_manage_products)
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

-- 3. Re-enforce strict function execute privileges (place_order MUST be service_role only)
REVOKE ALL ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION place_order(UUID, TEXT, TEXT, TEXT, fulfillment_type, UUID, TEXT, JSONB)
  TO service_role;

REVOKE ALL ON FUNCTION build_order_response(UUID)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION build_order_response(UUID)
  TO service_role;

REVOKE ALL ON FUNCTION get_order_by_token(TEXT, UUID)
  FROM PUBLIC;
GRANT EXECUTE ON FUNCTION get_order_by_token(TEXT, UUID)
  TO anon, authenticated, service_role;

-- 4. Ensure get_order_by_token has no pg_sleep (UUID v4 entropy; accepted risk without DB sleep DoS)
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
