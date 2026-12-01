-- M16 Meals and canteen.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER', 'CANTEEN'));

CREATE TABLE meal_item (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  price_paise     bigint NOT NULL CHECK (price_paise BETWEEN 0 AND 10000000),
  vegetarian      boolean NOT NULL DEFAULT true,
  allergens       text NOT NULL DEFAULT '',
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

CREATE TABLE meal_menu (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  day             date NOT NULL,
  meal            text NOT NULL CHECK (meal IN ('BREAKFAST', 'LUNCH', 'SNACK')),
  item_id         uuid NOT NULL REFERENCES meal_item (id) ON DELETE CASCADE,
  PRIMARY KEY (organization_id, day, meal, item_id)
);

CREATE TABLE meal_profile (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid PRIMARY KEY REFERENCES student (id) ON DELETE CASCADE,
  diet            text NOT NULL DEFAULT 'ANY' CHECK (diet IN ('ANY', 'VEGETARIAN', 'EGGETARIAN', 'JAIN')),
  allergens       text NOT NULL DEFAULT '',
  note            text CHECK (note IS NULL OR length(note) <= 300),
  daily_limit_paise bigint CHECK (daily_limit_paise IS NULL OR daily_limit_paise >= 0),
  updated_at      timestamptz NOT NULL DEFAULT now()
);

-- The wallet is the sum of its entries, which are never changed or removed on their own.
CREATE TABLE meal_wallet_entry (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE RESTRICT,
  kind            text NOT NULL CHECK (kind IN ('TOPUP', 'PURCHASE', 'REFUND', 'REVERSAL')),
  amount_paise    bigint NOT NULL CHECK (amount_paise <> 0),
  payment         text CHECK (payment IS NULL OR payment IN ('CASH', 'UPI', 'CARD')),
  detail          text CHECK (detail IS NULL OR length(detail) <= 500),
  reverses        uuid UNIQUE REFERENCES meal_wallet_entry (id),
  request_id      uuid NOT NULL,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (organization_id, request_id)
);
CREATE INDEX meal_wallet_student_idx ON meal_wallet_entry (student_id, recorded_at);
REVOKE UPDATE, DELETE ON meal_wallet_entry FROM sb_app;

CREATE TABLE meal_served (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  day             date NOT NULL,
  meal            text NOT NULL CHECK (meal IN ('BREAKFAST', 'LUNCH', 'SNACK')),
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  PRIMARY KEY (day, meal, student_id)
);

-- The daily register a school keeps for its meal scheme (for example PM POSHAN).
CREATE TABLE meal_log (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  day             date NOT NULL,
  meal            text NOT NULL CHECK (meal IN ('BREAKFAST', 'LUNCH', 'SNACK')),
  served          integer NOT NULL CHECK (served BETWEEN 0 AND 100000),
  grain_grams     bigint CHECK (grain_grams IS NULL OR grain_grams >= 0),
  note            text CHECK (note IS NULL OR length(note) <= 300),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  PRIMARY KEY (organization_id, day, meal)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['meal_item', 'meal_menu', 'meal_profile', 'meal_wallet_entry', 'meal_served', 'meal_log'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('MEALS', 'Meals & canteen', 'Menu, allergy flags, canteen wallet, serving and the meal register',
   ARRAY['meal_menu', 'meal_allergy', 'meal_wallet', 'meal_register']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'MEALS', 'depth', 'ADVANCED',
         'features', '["meal_menu", "meal_allergy", "meal_wallet", "meal_register"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'MEALS', en.plan_code, 'ADVANCED',
       ARRAY['meal_menu', 'meal_allergy', 'meal_wallet', 'meal_register'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
