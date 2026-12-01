-- M25 Alumni and community.

CREATE TABLE alum (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  batch_year      integer NOT NULL CHECK (batch_year BETWEEN 1900 AND 2100),
  phone           text CHECK (phone IS NULL OR length(phone) BETWEEN 6 AND 20),
  email           text CHECK (email IS NULL OR length(email) <= 200),
  city            text CHECK (city IS NULL OR length(city) <= 80),
  occupation      text CHECK (occupation IS NULL OR length(occupation) <= 120),
  mentoring_areas text CHECK (mentoring_areas IS NULL OR length(mentoring_areas) <= 300),
  may_contact     boolean NOT NULL DEFAULT false,
  status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'VERIFIED', 'REJECTED')),
  source          text NOT NULL CHECK (source IN ('WEBSITE', 'SCHOOL')),
  student_id      uuid UNIQUE REFERENCES student (id) ON DELETE SET NULL,
  registered_at   timestamptz NOT NULL DEFAULT clock_timestamp(),
  verified_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  CHECK (phone IS NOT NULL OR email IS NOT NULL)
);

CREATE TABLE alum_event (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  starts_at       timestamptz NOT NULL,
  venue           text CHECK (venue IS NULL OR length(venue) <= 200),
  details         text CHECK (details IS NULL OR length(details) <= 2000),
  capacity        integer CHECK (capacity IS NULL OR capacity BETWEEN 1 AND 100000),
  published       boolean NOT NULL DEFAULT false
);

CREATE TABLE alum_reply (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  event_id        uuid NOT NULL REFERENCES alum_event (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  phone           text NOT NULL CHECK (length(phone) BETWEEN 6 AND 20),
  guests          integer NOT NULL DEFAULT 0 CHECK (guests BETWEEN 0 AND 5),
  replied_at      timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (event_id, phone)
);

CREATE TABLE alum_mentoring (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  alum_id         uuid NOT NULL REFERENCES alum (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  topic           text NOT NULL CHECK (length(topic) BETWEEN 1 AND 200),
  started_on      date NOT NULL,
  ended_on        date,
  note            text CHECK (note IS NULL OR length(note) <= 500)
);

-- Gifts received outside the platform. A wrong entry is cancelled, not deleted.
CREATE TABLE alum_gift (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  alum_id         uuid REFERENCES alum (id) ON DELETE SET NULL,
  donor           text NOT NULL CHECK (length(donor) BETWEEN 1 AND 120),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  purpose         text NOT NULL CHECK (length(purpose) BETWEEN 1 AND 200),
  status          text NOT NULL CHECK (status IN ('PLEDGED', 'RECEIVED', 'CANCELLED')),
  received_on     date,
  reference       text CHECK (reference IS NULL OR length(reference) <= 120),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE DELETE ON alum_gift FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['alum', 'alum_event', 'alum_reply', 'alum_mentoring', 'alum_gift'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('ALUMNI', 'Alumni & community', 'Alumni registrations and directory, events, mentoring and gifts',
   ARRAY['alumni_directory', 'alumni_events', 'alumni_mentoring', 'alumni_giving']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ALUMNI', 'depth', 'ADVANCED',
         'features', '["alumni_directory", "alumni_events", "alumni_mentoring", "alumni_giving"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ALUMNI', en.plan_code, 'ADVANCED',
       ARRAY['alumni_directory', 'alumni_events', 'alumni_mentoring', 'alumni_giving'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
