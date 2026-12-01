-- M38 International programmes. No board endorsement is implied.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER', 'CANTEEN', 'WARDEN', 'FACILITIES_MANAGER', 'IT_ADMIN', 'PROGRAMME_COORDINATOR'));

CREATE TABLE intl_settings (
  organization_id   uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  school_profile    text CHECK (school_profile IS NULL OR length(school_profile) <= 4000),
  share_predictions boolean NOT NULL DEFAULT false
);

CREATE TABLE intl_course (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  programme       text NOT NULL CHECK (programme IN ('PYP', 'MYP', 'DP', 'CP', 'CAMBRIDGE', 'AP', 'US')),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  grading         text NOT NULL CHECK (grading IN ('CRITERIA', 'SEVEN', 'LETTER', 'NINE', 'FIVE', 'GPA', 'NARRATIVE')),
  criteria        text CHECK (criteria IS NULL OR length(criteria) <= 400),
  boundaries      integer[],
  credits         numeric(4, 2) NOT NULL DEFAULT 0 CHECK (credits BETWEEN 0 AND 40),
  weighted        boolean NOT NULL DEFAULT false,
  teacher_id      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, programme, name)
);

CREATE TABLE intl_student (
  student_id      uuid PRIMARY KEY REFERENCES student (id) ON DELETE CASCADE,
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  programme       text NOT NULL CHECK (programme IN ('PYP', 'MYP', 'DP', 'CP', 'CAMBRIDGE', 'AP', 'US')),
  session         text CHECK (session IS NULL OR length(session) <= 40),
  tok_grade       text CHECK (tok_grade IN ('A', 'B', 'C', 'D', 'E')),
  ee_grade        text CHECK (ee_grade IN ('A', 'B', 'C', 'D', 'E')),
  cas_met         boolean NOT NULL DEFAULT false,
  enrolled_on     date NOT NULL
);

CREATE TABLE intl_enrolment (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES intl_student (student_id) ON DELETE CASCADE,
  course_id       uuid NOT NULL REFERENCES intl_course (id),
  level           text CHECK (level IN ('HL', 'SL')),
  UNIQUE (student_id, course_id)
);

CREATE TABLE intl_judgement (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  enrolment_id    uuid NOT NULL REFERENCES intl_enrolment (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 160),
  assessed_on     date NOT NULL,
  a               smallint CHECK (a BETWEEN 0 AND 8),
  b               smallint CHECK (b BETWEEN 0 AND 8),
  c               smallint CHECK (c BETWEEN 0 AND 8),
  d               smallint CHECK (d BETWEEN 0 AND 8),
  comment         text CHECK (comment IS NULL OR length(comment) <= 1000),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK (coalesce(a, b, c, d) IS NOT NULL)
);

CREATE TABLE intl_result (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  enrolment_id    uuid NOT NULL REFERENCES intl_enrolment (id) ON DELETE CASCADE,
  term            text NOT NULL CHECK (length(term) BETWEEN 1 AND 60),
  a               smallint CHECK (a BETWEEN 0 AND 8),
  b               smallint CHECK (b BETWEEN 0 AND 8),
  c               smallint CHECK (c BETWEEN 0 AND 8),
  d               smallint CHECK (d BETWEEN 0 AND 8),
  grade           text CHECK (grade IS NULL OR length(grade) <= 4),
  comment         text CHECK (comment IS NULL OR length(comment) <= 2000),
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED')),
  entered_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at     timestamptz,
  UNIQUE (enrolment_id, term)
);

-- The history of predicted grades is kept: an entry is decided once and never reworded.
CREATE TABLE intl_prediction (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  enrolment_id    uuid NOT NULL REFERENCES intl_enrolment (id) ON DELETE CASCADE,
  grade           text NOT NULL CHECK (length(grade) <= 4),
  rationale       text NOT NULL CHECK (length(rationale) BETWEEN 1 AND 1000),
  status          text NOT NULL DEFAULT 'PROPOSED' CHECK (status IN ('PROPOSED', 'APPROVED', 'RETURNED')),
  proposed_by     uuid,
  proposed_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  decided_by      uuid,
  decided_at      timestamptz,
  decision_note   text CHECK (decision_note IS NULL OR length(decision_note) <= 500)
);
CREATE UNIQUE INDEX intl_prediction_open_idx ON intl_prediction (enrolment_id) WHERE status = 'PROPOSED';

CREATE FUNCTION intl_prediction_keep() RETURNS trigger LANGUAGE plpgsql AS $f$
BEGIN
  IF OLD.status <> 'PROPOSED' OR NEW.grade <> OLD.grade OR NEW.rationale <> OLD.rationale
     OR NEW.proposed_by IS DISTINCT FROM OLD.proposed_by OR NEW.enrolment_id <> OLD.enrolment_id THEN
    RAISE EXCEPTION 'a predicted grade is decided once and not rewritten';
  END IF;
  RETURN NEW;
END
$f$;
CREATE TRIGGER intl_prediction_keep BEFORE UPDATE ON intl_prediction
  FOR EACH ROW EXECUTE FUNCTION intl_prediction_keep();
REVOKE DELETE ON intl_prediction FROM sb_app;

CREATE TABLE intl_project (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES intl_student (student_id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('EXTENDED_ESSAY', 'TOK_ESSAY', 'TOK_EXHIBITION', 'PERSONAL_PROJECT',
                    'COMMUNITY_PROJECT', 'EXHIBITION', 'INTERNAL_ASSESSMENT', 'REFLECTIVE_PROJECT')),
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 200),
  supervisor_id   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  due_on          date,
  status          text NOT NULL DEFAULT 'PLANNED' CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'SUBMITTED', 'ASSESSED')),
  grade           text CHECK (grade IS NULL OR length(grade) <= 20)
);

CREATE TABLE intl_project_note (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  project_id      uuid NOT NULL REFERENCES intl_project (id) ON DELETE CASCADE,
  noted_on        date NOT NULL,
  note            text NOT NULL CHECK (length(note) BETWEEN 1 AND 2000),
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

-- Creativity, activity and service (DP, CP) and service as action (MYP).
CREATE TABLE intl_activity (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES intl_student (student_id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 200),
  strands         text[] NOT NULL CHECK (cardinality(strands) > 0 AND strands <@ ARRAY['CREATIVITY', 'ACTIVITY', 'SERVICE']),
  starts_on       date NOT NULL,
  ends_on         date CHECK (ends_on IS NULL OR ends_on >= starts_on),
  outcomes        integer[] NOT NULL DEFAULT '{}' CHECK (outcomes <@ ARRAY[1, 2, 3, 4, 5, 6, 7]),
  supervisor_id   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  reflection      text CHECK (reflection IS NULL OR length(reflection) <= 4000),
  status          text NOT NULL DEFAULT 'PROPOSED' CHECK (status IN ('PROPOSED', 'APPROVED', 'COMPLETED')),
  signed_off_by   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  signed_off_at   timestamptz
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['intl_settings', 'intl_course', 'intl_student', 'intl_enrolment', 'intl_judgement', 'intl_result', 'intl_prediction', 'intl_project', 'intl_project_note', 'intl_activity'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('INTL_PROGRAMMES', 'International programmes', 'Criterion grading, predicted grades, diploma core, projects and transcripts',
   ARRAY['intl_assessment', 'intl_predictions', 'intl_core', 'intl_transcript']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'INTL_PROGRAMMES', 'depth', 'ADVANCED',
         'features', '["intl_assessment", "intl_predictions", "intl_core", "intl_transcript"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'INTL_PROGRAMMES', en.plan_code, 'ADVANCED',
       ARRAY['intl_assessment', 'intl_predictions', 'intl_core', 'intl_transcript'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
