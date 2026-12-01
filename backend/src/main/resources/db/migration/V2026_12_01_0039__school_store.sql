-- M46 School store and point of sale.

CREATE TABLE store_product (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 100),
  category        text NOT NULL CHECK (category IN ('UNIFORM', 'BOOKS', 'STATIONERY', 'KIT', 'OTHER')),
  description     text CHECK (description IS NULL OR length(description) <= 300),
  preorder        boolean NOT NULL DEFAULT true,
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

-- A size or pack that is sold. It takes one or more stock items off the shelf.
CREATE TABLE store_variant (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  product_id      uuid NOT NULL REFERENCES store_product (id) ON DELETE CASCADE,
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 40),
  price_paise     bigint NOT NULL CHECK (price_paise BETWEEN 1 AND 100000000),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (product_id, label)
);

CREATE TABLE store_part (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  variant_id      uuid NOT NULL REFERENCES store_variant (id) ON DELETE CASCADE,
  item_id         uuid NOT NULL REFERENCES inv_item (id) ON DELETE RESTRICT,
  quantity        integer NOT NULL CHECK (quantity BETWEEN 1 AND 100),
  PRIMARY KEY (variant_id, item_id)
);

CREATE TABLE store_order (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  guardian_id     uuid REFERENCES guardian (id) ON DELETE SET NULL,
  status          text NOT NULL DEFAULT 'PLACED' CHECK (status IN ('PLACED', 'READY', 'COLLECTED', 'CANCELLED')),
  placed_at       timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (organization_id, number)
);

CREATE TABLE store_order_line (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  order_id        uuid NOT NULL REFERENCES store_order (id) ON DELETE CASCADE,
  variant_id      uuid NOT NULL REFERENCES store_variant (id) ON DELETE RESTRICT,
  quantity        integer NOT NULL CHECK (quantity BETWEEN 1 AND 20),
  price_paise     bigint NOT NULL,
  PRIMARY KEY (order_id, variant_id)
);

-- Receipts are never edited or removed; a return is recorded against the line.
CREATE TABLE store_sale (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  student_id      uuid REFERENCES student (id) ON DELETE SET NULL,
  customer        text NOT NULL CHECK (length(customer) BETWEEN 1 AND 120),
  payment         text NOT NULL CHECK (payment IN ('CASH', 'UPI', 'CARD', 'FEES')),
  reference       text CHECK (reference IS NULL OR length(reference) <= 80),
  total_paise     bigint NOT NULL CHECK (total_paise > 0),
  order_id        uuid UNIQUE REFERENCES store_order (id) ON DELETE SET NULL,
  request_id      uuid NOT NULL,
  sold_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  sold_at         timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (organization_id, number),
  UNIQUE (organization_id, request_id)
);

CREATE TABLE store_sale_line (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  sale_id         uuid NOT NULL REFERENCES store_sale (id) ON DELETE RESTRICT,
  variant_id      uuid NOT NULL REFERENCES store_variant (id) ON DELETE RESTRICT,
  label           text NOT NULL,
  quantity        integer NOT NULL CHECK (quantity BETWEEN 1 AND 100),
  price_paise     bigint NOT NULL,
  returned        integer NOT NULL DEFAULT 0 CHECK (returned >= 0 AND returned <= quantity)
);

CREATE TABLE store_return (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  sale_line_id    uuid NOT NULL REFERENCES store_sale_line (id) ON DELETE RESTRICT,
  quantity        integer NOT NULL CHECK (quantity > 0),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  refund          text NOT NULL CHECK (refund IN ('CASH', 'UPI', 'CARD', 'FEES')),
  restocked       boolean NOT NULL,
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE DELETE ON store_sale, store_sale_line FROM sb_app;
REVOKE UPDATE, DELETE ON store_return FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['store_product', 'store_variant', 'store_part', 'store_order', 'store_order_line', 'store_sale', 'store_sale_line', 'store_return'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('SCHOOL_STORE', 'School store', 'Uniforms, books and kits, counter sales, returns, parent pre-orders and daily takings',
   ARRAY['store_catalogue', 'store_pos', 'store_returns', 'store_preorders']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'SCHOOL_STORE', 'depth', 'ADVANCED',
         'features', '["store_catalogue", "store_pos", "store_returns", "store_preorders"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'SCHOOL_STORE', en.plan_code, 'ADVANCED',
       ARRAY['store_catalogue', 'store_pos', 'store_returns', 'store_preorders'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
