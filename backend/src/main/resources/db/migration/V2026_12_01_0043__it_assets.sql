-- M42 IT assets and devices.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER', 'CANTEEN', 'WARDEN', 'FACILITIES_MANAGER', 'IT_ADMIN'));

-- The rules for using school and personal devices, by version.
CREATE TABLE it_policy (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  version         integer NOT NULL,
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 10000),
  published_at    timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, version)
);

CREATE TABLE it_device (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  tag             text NOT NULL CHECK (length(tag) BETWEEN 1 AND 30),
  kind            text NOT NULL CHECK (kind IN ('LAPTOP', 'TABLET', 'DESKTOP', 'PROJECTOR', 'PHONE', 'NETWORK', 'OTHER')),
  model           text NOT NULL CHECK (length(model) BETWEEN 1 AND 120),
  serial          text CHECK (serial IS NULL OR length(serial) <= 80),
  purchased_on    date,
  warranty_until  date,
  condition       text NOT NULL DEFAULT 'WORKING' CHECK (condition IN ('WORKING', 'REPAIR', 'LOST', 'RETIRED')),
  note            text CHECK (note IS NULL OR length(note) <= 500),
  UNIQUE (organization_id, tag)
);

CREATE TABLE it_loan (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  device_id       uuid NOT NULL REFERENCES it_device (id) ON DELETE RESTRICT,
  student_id      uuid REFERENCES student (id) ON DELETE RESTRICT,
  user_id         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  borrower        text NOT NULL,
  lent_on         date NOT NULL,
  due_on          date,
  condition_out   text NOT NULL CHECK (length(condition_out) BETWEEN 1 AND 300),
  returned_on     date,
  condition_in    text CHECK (condition_in IS NULL OR length(condition_in) <= 300),
  accepted_by     text CHECK (accepted_by IS NULL OR length(accepted_by) <= 120),
  accepted_at     timestamptz,
  accepted_version integer,
  lent_by         uuid REFERENCES app_user (id) ON DELETE SET NULL
);
-- A device is with one borrower at a time.
CREATE UNIQUE INDEX it_loan_open_idx ON it_loan (device_id) WHERE returned_on IS NULL;
CREATE INDEX it_loan_student_idx ON it_loan (student_id);

CREATE TABLE it_byod (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid REFERENCES student (id) ON DELETE CASCADE,
  user_id         uuid REFERENCES app_user (id) ON DELETE CASCADE,
  owner           text NOT NULL,
  kind            text NOT NULL CHECK (kind IN ('LAPTOP', 'TABLET', 'PHONE', 'OTHER')),
  model           text NOT NULL CHECK (length(model) BETWEEN 1 AND 120),
  mac             text CHECK (mac IS NULL OR mac ~ '^([0-9A-F]{2}:){5}[0-9A-F]{2}$'),
  status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'BLOCKED', 'REMOVED')),
  accepted_by     text NOT NULL,
  accepted_version integer NOT NULL,
  registered_at   timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK ((student_id IS NULL) <> (user_id IS NULL))
);

CREATE TABLE it_ticket (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  detail          text CHECK (detail IS NULL OR length(detail) <= 1000),
  device_id       uuid REFERENCES it_device (id) ON DELETE SET NULL,
  status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED')),
  urgent          boolean NOT NULL DEFAULT false,
  reply           text CHECK (reply IS NULL OR length(reply) <= 1000),
  raised_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  raised_at       timestamptz NOT NULL DEFAULT clock_timestamp(),
  resolved_at     timestamptz,
  UNIQUE (organization_id, number)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['it_policy', 'it_device', 'it_loan', 'it_byod', 'it_ticket'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('IT_ASSETS', 'IT assets & devices', 'Device register, loans, personal-device registration and the IT help desk',
   ARRAY['it_register', 'it_loans', 'it_byod', 'it_helpdesk']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'IT_ASSETS', 'depth', 'ADVANCED',
         'features', '["it_register", "it_loans", "it_byod", "it_helpdesk"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'IT_ASSETS', en.plan_code, 'ADVANCED',
       ARRAY['it_register', 'it_loans', 'it_byod', 'it_helpdesk'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
