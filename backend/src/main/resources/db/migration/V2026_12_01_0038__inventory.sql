-- M21 Procurement and inventory.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER'));

CREATE TABLE inv_vendor (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  contact         text CHECK (contact IS NULL OR length(contact) <= 120),
  phone           text CHECK (phone IS NULL OR length(phone) <= 20),
  email           text CHECK (email IS NULL OR length(email) <= 200),
  gstin           text CHECK (gstin IS NULL OR gstin ~ '^[0-9A-Z]{15}$'),
  address         text CHECK (address IS NULL OR length(address) <= 500),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

CREATE TABLE inv_item (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  code            text NOT NULL CHECK (length(code) BETWEEN 1 AND 30),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  category        text CHECK (category IS NULL OR length(category) <= 60),
  unit            text NOT NULL CHECK (length(unit) BETWEEN 1 AND 20),
  reorder_level   integer NOT NULL DEFAULT 0 CHECK (reorder_level >= 0),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, code)
);

CREATE TABLE inv_requisition (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 500),
  needed_by       date,
  status          text NOT NULL DEFAULT 'SUBMITTED' CHECK (status IN ('SUBMITTED', 'APPROVED', 'REJECTED', 'DONE')),
  decision_note   text CHECK (decision_note IS NULL OR length(decision_note) <= 300),
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  requested_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
  decided_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_at      timestamptz,
  UNIQUE (organization_id, number)
);

CREATE TABLE inv_requisition_line (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  requisition_id  uuid NOT NULL REFERENCES inv_requisition (id) ON DELETE CASCADE,
  item_id         uuid REFERENCES inv_item (id) ON DELETE RESTRICT,
  description     text NOT NULL CHECK (length(description) BETWEEN 1 AND 200),
  quantity        integer NOT NULL CHECK (quantity BETWEEN 1 AND 100000),
  issued          integer NOT NULL DEFAULT 0 CHECK (issued >= 0 AND issued <= quantity)
);

CREATE TABLE inv_order (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  vendor_id       uuid NOT NULL REFERENCES inv_vendor (id) ON DELETE RESTRICT,
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'CLOSED', 'CANCELLED')),
  expected_on     date,
  note            text CHECK (note IS NULL OR length(note) <= 500),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp(),
  approved_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at     timestamptz,
  UNIQUE (organization_id, number)
);

CREATE TABLE inv_order_line (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  order_id        uuid NOT NULL REFERENCES inv_order (id) ON DELETE CASCADE,
  item_id         uuid NOT NULL REFERENCES inv_item (id) ON DELETE RESTRICT,
  quantity        integer NOT NULL CHECK (quantity BETWEEN 1 AND 100000),
  unit_price_paise bigint NOT NULL CHECK (unit_price_paise >= 0),
  tax_percent     numeric(4, 1) NOT NULL DEFAULT 0 CHECK (tax_percent BETWEEN 0 AND 50),
  received        integer NOT NULL DEFAULT 0 CHECK (received >= 0 AND received <= quantity)
);

-- Stock is the sum of its movements, which are never changed or removed.
CREATE TABLE inv_movement (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  item_id         uuid NOT NULL REFERENCES inv_item (id) ON DELETE RESTRICT,
  kind            text NOT NULL CHECK (kind IN ('OPENING', 'RECEIPT', 'ISSUE', 'RETURN', 'ADJUST', 'SALE', 'SALE_RETURN')),
  quantity        integer NOT NULL CHECK (quantity <> 0),
  party           text CHECK (party IS NULL OR length(party) <= 120),
  reference       text CHECK (reference IS NULL OR length(reference) <= 120),
  note            text CHECK (note IS NULL OR length(note) <= 300),
  order_line_id   uuid REFERENCES inv_order_line (id) ON DELETE RESTRICT,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX inv_movement_item_idx ON inv_movement (item_id);
REVOKE UPDATE, DELETE ON inv_movement FROM sb_app;

CREATE TABLE inv_asset (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  tag             text NOT NULL CHECK (length(tag) BETWEEN 1 AND 30),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  category        text CHECK (category IS NULL OR length(category) <= 60),
  location        text CHECK (location IS NULL OR length(location) <= 80),
  custodian       text CHECK (custodian IS NULL OR length(custodian) <= 120),
  vendor_id       uuid REFERENCES inv_vendor (id) ON DELETE SET NULL,
  purchased_on    date,
  cost_paise      bigint NOT NULL DEFAULT 0 CHECK (cost_paise >= 0),
  warranty_until  date,
  status          text NOT NULL DEFAULT 'IN_USE' CHECK (status IN ('IN_USE', 'IN_STORE', 'REPAIR', 'DISPOSED')),
  note            text CHECK (note IS NULL OR length(note) <= 500),
  service_every_days integer CHECK (service_every_days IS NULL OR service_every_days BETWEEN 1 AND 3650),
  service_due     date,
  UNIQUE (organization_id, tag)
);

CREATE TABLE inv_service (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  asset_id        uuid NOT NULL REFERENCES inv_asset (id) ON DELETE CASCADE,
  done_on         date NOT NULL,
  note            text NOT NULL CHECK (length(note) BETWEEN 1 AND 500),
  cost_paise      bigint NOT NULL DEFAULT 0 CHECK (cost_paise >= 0),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp()
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['inv_vendor', 'inv_item', 'inv_requisition', 'inv_requisition_line', 'inv_order', 'inv_order_line', 'inv_movement', 'inv_asset', 'inv_service'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('INVENTORY', 'Procurement & inventory', 'Vendors, stock, requests, purchase orders, asset register and maintenance dates',
   ARRAY['vendors', 'stock', 'requisitions', 'purchase_orders', 'asset_register', 'asset_service', 'purchase_export']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'INVENTORY', 'depth', 'STANDARD',
         'features', '["vendors", "stock", "requisitions", "purchase_orders"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'INVENTORY', 'depth', 'ADVANCED',
         'features', '["vendors", "stock", "requisitions", "purchase_orders", "asset_register", "asset_service", "purchase_export"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'INVENTORY', en.plan_code, 'STANDARD',
       ARRAY['vendors', 'stock', 'requisitions', 'purchase_orders'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'INVENTORY', en.plan_code, 'ADVANCED',
       ARRAY['vendors', 'stock', 'requisitions', 'purchase_orders', 'asset_register', 'asset_service', 'purchase_export'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
