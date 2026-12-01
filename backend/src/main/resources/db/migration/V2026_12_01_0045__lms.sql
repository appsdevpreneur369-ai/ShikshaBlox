-- M23 Learning management and virtual classroom.

CREATE TABLE lms_course (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  class_section_id uuid NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
  subject          text NOT NULL CHECK (length(subject) BETWEEN 1 AND 60),
  title            text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  description      text CHECK (description IS NULL OR length(description) <= 1000),
  teacher_user_id  uuid REFERENCES app_user (id) ON DELETE SET NULL,
  published        boolean NOT NULL DEFAULT false,
  created_at       timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE lms_lesson (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  course_id       uuid NOT NULL REFERENCES lms_course (id) ON DELETE CASCADE,
  position        integer NOT NULL,
  kind            text NOT NULL CHECK (kind IN ('READING', 'VIDEO', 'LIVE', 'RECORDING')),
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  body            text CHECK (body IS NULL OR length(body) <= 5000),
  link            text CHECK (link IS NULL OR (link LIKE 'https://%' AND length(link) <= 500)),
  live_at         timestamptz,
  published       boolean NOT NULL DEFAULT true
);

CREATE TABLE lms_quiz (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  course_id       uuid NOT NULL REFERENCES lms_course (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  instructions    text CHECK (instructions IS NULL OR length(instructions) <= 1000),
  closes_at       timestamptz,
  attempts        integer NOT NULL DEFAULT 1 CHECK (attempts BETWEEN 1 AND 5),
  published       boolean NOT NULL DEFAULT false,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

-- choices is one option per line; correct is the number of the right line, from 1.
CREATE TABLE lms_question (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  quiz_id         uuid NOT NULL REFERENCES lms_quiz (id) ON DELETE CASCADE,
  position        integer NOT NULL,
  prompt          text NOT NULL CHECK (length(prompt) BETWEEN 1 AND 500),
  choices         text NOT NULL CHECK (length(choices) BETWEEN 1 AND 1000),
  correct         integer NOT NULL CHECK (correct BETWEEN 1 AND 6),
  points          integer NOT NULL DEFAULT 1 CHECK (points BETWEEN 1 AND 20)
);

CREATE TABLE lms_attempt (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  quiz_id         uuid NOT NULL REFERENCES lms_quiz (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  answers         text NOT NULL,
  score           integer NOT NULL,
  out_of          integer NOT NULL,
  submitted_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (quiz_id, student_id, number)
);

CREATE TABLE lms_progress (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  lesson_id       uuid NOT NULL REFERENCES lms_lesson (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  done_at         timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (lesson_id, student_id)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['lms_course', 'lms_lesson', 'lms_quiz', 'lms_question', 'lms_attempt', 'lms_progress'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('LMS', 'Learning (LMS)', 'Course spaces, lessons, live classes, recordings, quizzes and progress',
   ARRAY['lms_courses', 'lms_live', 'lms_quizzes', 'lms_progress']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'LMS', 'depth', 'ADVANCED',
         'features', '["lms_courses", "lms_live", "lms_quizzes", "lms_progress"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'LMS', en.plan_code, 'ADVANCED',
       ARRAY['lms_courses', 'lms_live', 'lms_quizzes', 'lms_progress'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
