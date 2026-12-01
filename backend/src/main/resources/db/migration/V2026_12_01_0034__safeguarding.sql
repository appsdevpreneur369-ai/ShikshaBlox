-- M34 Safeguarding and child protection.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD'));

-- The named people who handle concerns. Appointing and removing them is audited.
CREATE TABLE safeguarding_member (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  duty            text NOT NULL CHECK (duty IN ('LEAD', 'DEPUTY', 'COMMITTEE')),
  appointed_at    timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, user_id)
);

-- A child's safeguarding history must outlive an ordinary deletion of the student record.
CREATE TABLE safeguarding_concern (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  student_id      uuid REFERENCES student (id) ON DELETE RESTRICT,
  child_named     text CHECK (child_named IS NULL OR length(child_named) <= 200),
  category        text NOT NULL CHECK (category IN ('PHYSICAL', 'EMOTIONAL', 'SEXUAL', 'NEGLECT', 'BULLYING', 'ONLINE', 'SELF_HARM', 'OTHER')),
  urgency         text NOT NULL CHECK (urgency IN ('ROUTINE', 'URGENT', 'IMMEDIATE')),
  account         text NOT NULL CHECK (length(account) BETWEEN 1 AND 4000),
  observed_at     timestamptz NOT NULL,
  place           text CHECK (place IS NULL OR length(place) <= 120),
  about_user_id   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  reported_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  reporter_name   text,
  reported_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  status          text NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'OPEN', 'CLOSED')),
  pocso           boolean NOT NULL DEFAULT false,
  assigned_to     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  closed_at       timestamptz,
  closing_reason  text CHECK (closing_reason IS NULL OR length(closing_reason) <= 500),
  UNIQUE (organization_id, number),
  CHECK (student_id IS NOT NULL OR child_named IS NOT NULL)
);

CREATE TABLE safeguarding_entry (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  concern_id      uuid NOT NULL REFERENCES safeguarding_concern (id) ON DELETE RESTRICT,
  kind            text NOT NULL CHECK (kind IN ('NOTE', 'ACTION', 'MEETING', 'DECISION', 'REFERRAL', 'ACCESS', 'STATUS')),
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 4000),
  agency          text CHECK (agency IS NULL OR length(agency) <= 120),
  reference       text CHECK (reference IS NULL OR length(reference) <= 80),
  due_on          date,
  done_at         timestamptz,
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  author_name     text,
  written_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX safeguarding_entry_concern_idx ON safeguarding_entry (concern_id, written_at);

CREATE FUNCTION sb_safeguarding_keep() RETURNS trigger LANGUAGE plpgsql AS $f$
BEGIN
  IF TG_TABLE_NAME = 'safeguarding_concern' THEN
    IF (NEW.account, NEW.observed_at, NEW.reported_at, NEW.number, NEW.category)
       IS DISTINCT FROM (OLD.account, OLD.observed_at, OLD.reported_at, OLD.number, OLD.category) THEN
      RAISE EXCEPTION 'a safeguarding report cannot be rewritten';
    END IF;
  ELSIF (NEW.body, NEW.kind, NEW.written_at, NEW.agency, NEW.reference)
        IS DISTINCT FROM (OLD.body, OLD.kind, OLD.written_at, OLD.agency, OLD.reference) THEN
    RAISE EXCEPTION 'a safeguarding chronology cannot be rewritten';
  END IF;
  RETURN NEW;
END
$f$;
CREATE TRIGGER safeguarding_concern_keep BEFORE UPDATE ON safeguarding_concern
  FOR EACH ROW EXECUTE FUNCTION sb_safeguarding_keep();
CREATE TRIGGER safeguarding_entry_keep BEFORE UPDATE ON safeguarding_entry
  FOR EACH ROW EXECUTE FUNCTION sb_safeguarding_keep();
REVOKE DELETE ON safeguarding_concern FROM sb_app;
REVOKE DELETE ON safeguarding_entry FROM sb_app;

-- Someone outside the team who may open one case for a time.
CREATE TABLE safeguarding_access (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  concern_id      uuid NOT NULL REFERENCES safeguarding_concern (id) ON DELETE CASCADE,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 300),
  emergency       boolean NOT NULL DEFAULT false,
  granted_at      timestamptz NOT NULL DEFAULT now(),
  ends_at         timestamptz NOT NULL,
  PRIMARY KEY (concern_id, user_id)
);

CREATE TABLE safeguarding_policy (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  version         integer NOT NULL,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 20000),
  published_at    timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, version)
);

CREATE TABLE safeguarding_ack (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  version         integer NOT NULL,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  acknowledged_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, version, user_id)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['safeguarding_member', 'safeguarding_concern', 'safeguarding_entry', 'safeguarding_access', 'safeguarding_policy', 'safeguarding_ack'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('SAFEGUARDING', 'Safeguarding', 'Confidential concerns, restricted cases, chronology, referrals and policy acknowledgements',
   ARRAY['concerns', 'safeguarding_cases', 'referrals', 'named_access', 'policy_ack']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'SAFEGUARDING', 'depth', 'BASIC',
         'features', '["concerns", "safeguarding_cases"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'LITE';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'SAFEGUARDING', 'depth', 'STANDARD',
         'features', '["concerns", "safeguarding_cases", "referrals", "named_access", "policy_ack"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'SAFEGUARDING', 'depth', 'ADVANCED',
         'features', '["concerns", "safeguarding_cases", "referrals", "named_access", "policy_ack"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'SAFEGUARDING', en.plan_code, 'BASIC',
       ARRAY['concerns', 'safeguarding_cases'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'LITE'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'SAFEGUARDING', en.plan_code, 'STANDARD',
       ARRAY['concerns', 'safeguarding_cases', 'referrals', 'named_access', 'policy_ack'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'SAFEGUARDING', en.plan_code, 'ADVANCED',
       ARRAY['concerns', 'safeguarding_cases', 'referrals', 'named_access', 'policy_ack'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
