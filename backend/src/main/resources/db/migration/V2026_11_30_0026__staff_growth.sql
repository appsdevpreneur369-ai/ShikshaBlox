-- M40 Staff growth & appraisal: training catalogue, continuing professional development records with
-- certificates and expiry, a yearly hours target, and appraisal cycles with goals, self-assessment,
-- reviewer assessment, anonymous peer comments and the staff member's sign-off.

CREATE TABLE growth_settings (
  organization_id  uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  cpd_target_hours numeric(5, 1) NOT NULL DEFAULT 50 CHECK (cpd_target_hours BETWEEN 0 AND 500),
  year_start       integer NOT NULL DEFAULT 4 CHECK (year_start BETWEEN 1 AND 12),
  updated_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE training_course (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  provider        text CHECK (provider IS NULL OR length(provider) <= 120),
  category        text NOT NULL CHECK (category IN ('SAFEGUARDING', 'FIRST_AID', 'SAFETY', 'SUBJECT', 'TEACHING', 'LEADERSHIP', 'COMPLIANCE', 'OTHER')),
  hours           numeric(5, 1) NOT NULL DEFAULT 0 CHECK (hours BETWEEN 0 AND 500),
  valid_months    integer CHECK (valid_months IS NULL OR valid_months BETWEEN 1 AND 120),
  mandatory_for   text NOT NULL DEFAULT 'NONE' CHECK (mandatory_for IN ('NONE', 'ALL', 'TEACHING', 'NON_TEACHING')),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, title)
);

CREATE TABLE training_record (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id          uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  course_id         uuid REFERENCES training_course (id) ON DELETE RESTRICT,
  title             text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  category          text NOT NULL CHECK (category IN ('SAFEGUARDING', 'FIRST_AID', 'SAFETY', 'SUBJECT', 'TEACHING', 'LEADERSHIP', 'COMPLIANCE', 'OTHER')),
  provider          text CHECK (provider IS NULL OR length(provider) <= 120),
  completed_on      date NOT NULL,
  hours             numeric(5, 1) NOT NULL CHECK (hours BETWEEN 0 AND 500),
  expires_on        date,
  note              text CHECK (note IS NULL OR length(note) <= 300),
  -- A person's own entry waits until HR has checked it.
  status            text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'VERIFIED', 'REJECTED')),
  decision_note     text CHECK (decision_note IS NULL OR length(decision_note) <= 200),
  file_name         text,
  file_key          text,
  added_by          uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at        timestamptz NOT NULL DEFAULT now(),
  CHECK (expires_on IS NULL OR expires_on >= completed_on)
);
CREATE INDEX training_record_staff_idx ON training_record (staff_id, completed_on);
CREATE INDEX training_record_status_idx ON training_record (organization_id, status);

CREATE TABLE appraisal_cycle (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  starts_on       date NOT NULL,
  ends_on         date NOT NULL,
  self_due        date,
  review_due      date,
  criteria        jsonb NOT NULL,                     -- [{name, weight}]
  peer_reviews    boolean NOT NULL DEFAULT false,
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED')),
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, name),
  CHECK (ends_on >= starts_on)
);

CREATE TABLE appraisal (
  id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id    uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  cycle_id           uuid NOT NULL REFERENCES appraisal_cycle (id) ON DELETE CASCADE,
  staff_id           uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  reviewer_id        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  self_scores        jsonb,
  self_summary       text CHECK (self_summary IS NULL OR length(self_summary) <= 4000),
  self_submitted_at  timestamptz,
  review_scores      jsonb,
  review_summary     text CHECK (review_summary IS NULL OR length(review_summary) <= 4000),
  development_plan   text CHECK (development_plan IS NULL OR length(development_plan) <= 4000),
  overall            numeric(3, 2) CHECK (overall BETWEEN 1 AND 5),
  review_submitted_at timestamptz,
  acknowledged_at    timestamptz,
  staff_comment      text CHECK (staff_comment IS NULL OR length(staff_comment) <= 2000),
  created_at         timestamptz NOT NULL DEFAULT now(),
  UNIQUE (cycle_id, staff_id),
  CHECK (acknowledged_at IS NULL OR review_submitted_at IS NOT NULL)
);
CREATE INDEX appraisal_staff_idx ON appraisal (staff_id);
CREATE INDEX appraisal_reviewer_idx ON appraisal (reviewer_id);

CREATE TABLE appraisal_goal (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  appraisal_id    uuid NOT NULL REFERENCES appraisal (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 200),
  measure         text CHECK (measure IS NULL OR length(measure) <= 300),
  progress        integer NOT NULL DEFAULT 0 CHECK (progress BETWEEN 0 AND 100),
  staff_note      text CHECK (staff_note IS NULL OR length(staff_note) <= 1000),
  reviewer_note   text CHECK (reviewer_note IS NULL OR length(reviewer_note) <= 1000),
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX appraisal_goal_idx ON appraisal_goal (appraisal_id);

CREATE TABLE appraisal_peer (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  appraisal_id    uuid NOT NULL REFERENCES appraisal (id) ON DELETE CASCADE,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  strengths       text CHECK (strengths IS NULL OR length(strengths) <= 2000),
  suggestions     text CHECK (suggestions IS NULL OR length(suggestions) <= 2000),
  submitted_at    timestamptz,
  PRIMARY KEY (appraisal_id, user_id)
);
CREATE INDEX appraisal_peer_user_idx ON appraisal_peer (user_id);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['growth_settings', 'training_course', 'training_record', 'appraisal_cycle', 'appraisal',
                           'appraisal_goal', 'appraisal_peer'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Included in Global; an optional add-on for Standard schools (docs spec §5.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('STAFF_GROWTH', 'Staff growth & appraisal', 'Training records and certificates, appraisal cycles, goals and peer comments',
   ARRAY['training_catalogue', 'cpd_records', 'certification_alerts', 'appraisal_cycles', 'staff_goals', 'peer_reviews']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'STAFF_GROWTH',
         'depth', 'ADVANCED',
         'features', '["training_catalogue", "cpd_records", "certification_alerts", "appraisal_cycles", "staff_goals", "peer_reviews"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'STAFF_GROWTH', en.plan_code, 'ADVANCED',
       ARRAY['training_catalogue', 'cpd_records', 'certification_alerts', 'appraisal_cycles', 'staff_goals', 'peer_reviews'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
