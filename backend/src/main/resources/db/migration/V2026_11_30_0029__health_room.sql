-- M17 Health room: a confidential health record per student, the nurse's visit log, medicines given
-- only against a parent's consent, immunisations, periodic health checks and parent notices.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER',
                  'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE'));

CREATE TABLE health_profile (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid PRIMARY KEY REFERENCES student (id) ON DELETE CASCADE,
  allergies       text CHECK (allergies IS NULL OR length(allergies) <= 1000),
  conditions      text CHECK (conditions IS NULL OR length(conditions) <= 1000),
  regular_medicines text CHECK (regular_medicines IS NULL OR length(regular_medicines) <= 1000),
  emergency_plan  text CHECK (emergency_plan IS NULL OR length(emergency_plan) <= 2000),
  doctor          text CHECK (doctor IS NULL OR length(doctor) <= 200),
  updated_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE health_visit (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  arrived_at      timestamptz NOT NULL DEFAULT now(),
  complaint       text NOT NULL CHECK (length(complaint) BETWEEN 1 AND 300),
  observations    text CHECK (observations IS NULL OR length(observations) <= 2000),
  temperature     numeric(4, 1) CHECK (temperature BETWEEN 30 AND 45),      -- Celsius
  treatment       text CHECK (treatment IS NULL OR length(treatment) <= 1000),
  outcome         text CHECK (outcome IS NULL OR outcome IN ('BACK_TO_CLASS', 'RESTING', 'SENT_HOME', 'HOSPITAL')),
  left_at         timestamptz,
  parent_told_at  timestamptz,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK (left_at IS NULL OR left_at >= arrived_at)
);
CREATE INDEX health_visit_day_idx ON health_visit (organization_id, arrived_at DESC);
CREATE INDEX health_visit_student_idx ON health_visit (student_id, arrived_at DESC);

-- A medicine the school may give. It can be used only while a parent's consent stands.
CREATE TABLE health_medication (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  medicine        text NOT NULL CHECK (length(medicine) BETWEEN 1 AND 120),
  dose            text NOT NULL CHECK (length(dose) BETWEEN 1 AND 120),
  instructions    text NOT NULL CHECK (length(instructions) BETWEEN 1 AND 500),
  starts_on       date NOT NULL,
  ends_on         date NOT NULL,
  max_per_day     integer NOT NULL DEFAULT 1 CHECK (max_per_day BETWEEN 1 AND 6),
  status          text NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING', 'CONSENTED', 'REFUSED', 'STOPPED')),
  consent_by      uuid REFERENCES guardian (id) ON DELETE SET NULL,
  consent_how     text CHECK (consent_how IS NULL OR consent_how IN ('PORTAL', 'WRITTEN')),
  consent_note    text CHECK (consent_note IS NULL OR length(consent_note) <= 300),
  consent_at      timestamptz,
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK (ends_on >= starts_on AND ends_on - starts_on <= 366),
  CHECK (status <> 'CONSENTED' OR (consent_how IS NOT NULL AND consent_at IS NOT NULL))
);
CREATE INDEX health_medication_student_idx ON health_medication (student_id);

-- Each dose given is a record; it is never changed or removed by the application.
CREATE TABLE health_dose (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  medication_id   uuid NOT NULL REFERENCES health_medication (id) ON DELETE CASCADE,
  visit_id        uuid REFERENCES health_visit (id) ON DELETE CASCADE,
  given_at        timestamptz NOT NULL DEFAULT clock_timestamp(),
  note            text CHECK (note IS NULL OR length(note) <= 300),
  given_by        uuid REFERENCES app_user (id) ON DELETE SET NULL
);
CREATE INDEX health_dose_medication_idx ON health_dose (medication_id, given_at);

CREATE TABLE health_immunisation (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  vaccine         text NOT NULL CHECK (length(vaccine) BETWEEN 1 AND 80),
  given_on        date NOT NULL,
  note            text CHECK (note IS NULL OR length(note) <= 200)
);
CREATE INDEX health_immunisation_student_idx ON health_immunisation (student_id);

CREATE TABLE health_check (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  checked_on      date NOT NULL,
  height_cm       numeric(5, 1) CHECK (height_cm BETWEEN 40 AND 230),
  weight_kg       numeric(5, 1) CHECK (weight_kg BETWEEN 5 AND 200),
  vision_left     text CHECK (vision_left IS NULL OR length(vision_left) <= 12),
  vision_right    text CHECK (vision_right IS NULL OR length(vision_right) <= 12),
  dental          text CHECK (dental IS NULL OR length(dental) <= 200),
  remarks         text CHECK (remarks IS NULL OR length(remarks) <= 500),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  UNIQUE (student_id, checked_on)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['health_profile', 'health_visit', 'health_medication', 'health_dose', 'health_immunisation',
                           'health_check'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

REVOKE UPDATE ON health_dose FROM PUBLIC;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sb_app') THEN
    REVOKE UPDATE, DELETE ON health_dose FROM sb_app;
  END IF;
END
$$;

-- Standard and Global include the health room; Lite buys it as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('HEALTH_ROOM', 'Health room', 'Health records, nurse visit log, medicines with parent consent, immunisations and health checks',
   ARRAY['health_records', 'nurse_visits', 'medication_consent', 'immunisations', 'health_checks', 'health_notices']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'HEALTH_ROOM',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["health_records", "nurse_visits", "medication_consent", "immunisations", "health_checks", "health_notices"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'HEALTH_ROOM', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['health_records', 'nurse_visits', 'medication_consent', 'immunisations', 'health_checks', 'health_notices'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
