-- M35 Trips, excursions and permissions.

CREATE TABLE trip (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number           integer NOT NULL,
  title            text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  destination      text NOT NULL CHECK (length(destination) BETWEEN 1 AND 200),
  purpose          text CHECK (purpose IS NULL OR length(purpose) <= 1000),
  starts_at        timestamptz NOT NULL,
  ends_at          timestamptz NOT NULL,
  meeting_point    text CHECK (meeting_point IS NULL OR length(meeting_point) <= 200),
  bring            text CHECK (bring IS NULL OR length(bring) <= 1000),
  emergency_phone  text CHECK (emergency_phone IS NULL OR length(emergency_phone) <= 20),
  fee_paise        bigint NOT NULL DEFAULT 0 CHECK (fee_paise >= 0),
  consent_by       date NOT NULL,
  status           text NOT NULL DEFAULT 'PROPOSED' CHECK (status IN ('PROPOSED', 'APPROVED', 'COMPLETED', 'CANCELLED')),
  proposed_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at      timestamptz,
  closing_note     text CHECK (closing_note IS NULL OR length(closing_note) <= 500),
  UNIQUE (organization_id, number),
  CHECK (ends_at > starts_at)
);

CREATE TABLE trip_risk (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES trip (id) ON DELETE CASCADE,
  hazard          text NOT NULL CHECK (length(hazard) BETWEEN 1 AND 200),
  level           text NOT NULL CHECK (level IN ('LOW', 'MEDIUM', 'HIGH')),
  control         text NOT NULL CHECK (length(control) BETWEEN 1 AND 500)
);

CREATE TABLE trip_staff (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES trip (id) ON DELETE CASCADE,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  duty            text NOT NULL CHECK (duty IN ('LEAD', 'STAFF')),
  PRIMARY KEY (trip_id, user_id)
);

CREATE TABLE trip_student (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES trip (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  consent         text NOT NULL DEFAULT 'PENDING' CHECK (consent IN ('PENDING', 'GIVEN', 'REFUSED')),
  consent_source  text CHECK (consent_source IS NULL OR consent_source IN ('PORTAL', 'PAPER')),
  signed_name     text CHECK (signed_name IS NULL OR length(signed_name) <= 120),
  guardian_id     uuid REFERENCES guardian (id) ON DELETE SET NULL,
  answered_at     timestamptz,
  medical_note    text CHECK (medical_note IS NULL OR length(medical_note) <= 1000),
  contact_phone   text CHECK (contact_phone IS NULL OR length(contact_phone) <= 20),
  billed          boolean NOT NULL DEFAULT false,
  PRIMARY KEY (trip_id, student_id)
);
CREATE INDEX trip_student_student_idx ON trip_student (student_id);

CREATE TABLE trip_check (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES trip (id) ON DELETE CASCADE,
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
  taken_at        timestamptz NOT NULL DEFAULT clock_timestamp(),
  taken_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  present         integer NOT NULL,
  expected        integer NOT NULL,
  missing         text
);

CREATE TABLE trip_log (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES trip (id) ON DELETE CASCADE,
  note            text NOT NULL CHECK (length(note) BETWEEN 1 AND 2000),
  incident        boolean NOT NULL DEFAULT false,
  written_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  written_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE UPDATE ON trip_log FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['trip', 'trip_risk', 'trip_staff', 'trip_student', 'trip_check', 'trip_log'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('TRIPS', 'Trips & permissions', 'Trip approval, risk assessment, consent slips, payments, medical pack and headcounts',
   ARRAY['trips', 'trip_consent', 'trip_risk', 'trip_billing', 'trip_headcount']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'TRIPS', 'depth', 'STANDARD',
         'features', '["trips", "trip_consent", "trip_risk", "trip_billing", "trip_headcount"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'TRIPS', 'depth', 'ADVANCED',
         'features', '["trips", "trip_consent", "trip_risk", "trip_billing", "trip_headcount"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'TRIPS', en.plan_code, 'STANDARD',
       ARRAY['trips', 'trip_consent', 'trip_risk', 'trip_billing', 'trip_headcount'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'TRIPS', en.plan_code, 'ADVANCED',
       ARRAY['trips', 'trip_consent', 'trip_risk', 'trip_billing', 'trip_headcount'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
