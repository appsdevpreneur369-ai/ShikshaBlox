-- M24 Counselling, inclusion and student support.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR'));

CREATE TABLE support_referral (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 1000),
  urgent          boolean NOT NULL DEFAULT false,
  status          text NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING', 'ACCEPTED', 'DECLINED')),
  reply           text CHECK (reply IS NULL OR length(reply) <= 500),
  referred_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  referred_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  decided_at      timestamptz
);

CREATE TABLE support_plan (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id        uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  kind              text NOT NULL CHECK (kind IN ('LEARNING', 'ACCOMMODATION', 'LANGUAGE', 'COUNSELLING', 'OTHER')),
  title             text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  needs             text CHECK (needs IS NULL OR length(needs) <= 4000),
  classroom         text CHECK (classroom IS NULL OR length(classroom) <= 1000),
  family_summary    text CHECK (family_summary IS NULL OR length(family_summary) <= 2000),
  status            text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ACTIVE', 'CLOSED')),
  starts_on         date NOT NULL,
  review_on         date,
  coordinator       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  shared_with_family boolean NOT NULL DEFAULT false,
  agreed_by         uuid REFERENCES guardian (id) ON DELETE SET NULL,
  agreed_at         timestamptz,
  created_at        timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX support_plan_student_idx ON support_plan (student_id);

CREATE TABLE support_goal (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  plan_id         uuid NOT NULL REFERENCES support_plan (id) ON DELETE CASCADE,
  goal            text NOT NULL CHECK (length(goal) BETWEEN 1 AND 300),
  measure         text CHECK (measure IS NULL OR length(measure) <= 300),
  progress        text NOT NULL DEFAULT 'NOT_STARTED' CHECK (progress IN ('NOT_STARTED', 'WORKING', 'MET', 'DROPPED')),
  updated_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE support_session (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  plan_id         uuid NOT NULL REFERENCES support_plan (id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('SESSION', 'INTERVENTION', 'MEETING', 'REVIEW')),
  held_on         date NOT NULL,
  minutes         integer CHECK (minutes IS NULL OR minutes BETWEEN 1 AND 600),
  note            text NOT NULL CHECK (length(note) BETWEEN 1 AND 4000),
  confidential    boolean NOT NULL DEFAULT false,
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  written_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE UPDATE ON support_session FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['support_referral', 'support_plan', 'support_goal', 'support_session'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('STUDENT_SUPPORT', 'Counselling & inclusion', 'Referrals, support plans and goals, classroom adjustments, sessions and reviews',
   ARRAY['support_referrals', 'support_plans', 'support_sessions', 'support_family']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'STUDENT_SUPPORT', 'depth', 'ADVANCED',
         'features', '["support_referrals", "support_plans", "support_sessions", "support_family"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'STUDENT_SUPPORT', en.plan_code, 'ADVANCED',
       ARRAY['support_referrals', 'support_plans', 'support_sessions', 'support_family'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
