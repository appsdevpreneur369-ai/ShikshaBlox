-- M37 University and career counselling.

CREATE TABLE guid_student (
  student_id        uuid PRIMARY KEY REFERENCES student (id) ON DELETE CASCADE,
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  intended          text CHECK (intended IS NULL OR length(intended) <= 500),
  countries         text CHECK (countries IS NULL OR length(countries) <= 300),
  private_note      text CHECK (private_note IS NULL OR length(private_note) <= 4000),
  -- Documents leave the school only while the family's consent stands.
  consent_on        date,
  consent_source    text CHECK (consent_source IN ('PORTAL', 'PAPER')),
  consent_reference text CHECK (consent_reference IS NULL OR length(consent_reference) <= 200),
  survey_answers    integer[],
  survey_on         date,
  started_on        date NOT NULL
);

CREATE TABLE guid_meeting (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES guid_student (student_id) ON DELETE CASCADE,
  met_on          date NOT NULL,
  kind            text NOT NULL CHECK (kind IN ('ONE_TO_ONE', 'FAMILY', 'GROUP')),
  summary         text NOT NULL CHECK (length(summary) BETWEEN 1 AND 2000),
  private_note    text CHECK (private_note IS NULL OR length(private_note) <= 4000),
  next_step       text CHECK (next_step IS NULL OR length(next_step) <= 500),
  next_step_due   date,
  done            boolean NOT NULL DEFAULT false,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE guid_choice (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES guid_student (student_id) ON DELETE CASCADE,
  university      text NOT NULL CHECK (length(university) BETWEEN 1 AND 160),
  course          text NOT NULL CHECK (length(course) BETWEEN 1 AND 160),
  country         text NOT NULL CHECK (length(country) BETWEEN 1 AND 80),
  band            text NOT NULL CHECK (band IN ('REACH', 'MATCH', 'SAFETY')),
  status          text NOT NULL DEFAULT 'SHORTLISTED' CHECK (status IN ('SHORTLISTED', 'APPLYING', 'SUBMITTED',
                    'WAITLISTED', 'OFFER', 'CONDITIONAL', 'REJECTED', 'ACCEPTED', 'DECLINED', 'WITHDRAWN')),
  deadline        date,
  apply_through   text CHECK (apply_through IS NULL OR length(apply_through) <= 80),
  submitted_on    date,
  decision_on     date,
  conditions      text CHECK (conditions IS NULL OR length(conditions) <= 500),
  scholarship     text CHECK (scholarship IS NULL OR length(scholarship) <= 300),
  added_at        timestamptz NOT NULL DEFAULT clock_timestamp()
);
-- A student holds one accepted place at a time.
CREATE UNIQUE INDEX guid_choice_accepted_idx ON guid_choice (student_id) WHERE status = 'ACCEPTED';

CREATE TABLE guid_document (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES guid_student (student_id) ON DELETE CASCADE,
  choice_id       uuid REFERENCES guid_choice (id) ON DELETE SET NULL,
  kind            text NOT NULL CHECK (kind IN ('TRANSCRIPT', 'COUNSELLOR_RECOMMENDATION', 'TEACHER_RECOMMENDATION',
                    'SCHOOL_PROFILE', 'PREDICTED_GRADES', 'OTHER')),
  assigned_to     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  due_on          date NOT NULL,
  status          text NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'IN_PROGRESS', 'SENT', 'DECLINED', 'CANCELLED')),
  sent_on         date,
  note            text CHECK (note IS NULL OR length(note) <= 500)
);

CREATE TABLE guid_test (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES guid_student (student_id) ON DELETE CASCADE,
  test            text NOT NULL CHECK (test IN ('SAT', 'ACT', 'IELTS', 'TOEFL', 'PTE', 'DUOLINGO', 'AP', 'OTHER')),
  taken_on        date NOT NULL,
  score           text CHECK (score IS NULL OR length(score) <= 80)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['guid_student', 'guid_meeting', 'guid_choice', 'guid_document', 'guid_test'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('GUIDANCE', 'University & careers', 'Interest survey, university applications, documents, tests and outcomes',
   ARRAY['guidance_profiles', 'guidance_applications', 'guidance_outcomes']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'GUIDANCE', 'depth', 'ADVANCED',
         'features', '["guidance_profiles", "guidance_applications", "guidance_outcomes"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'GUIDANCE', en.plan_code, 'ADVANCED',
       ARRAY['guidance_profiles', 'guidance_applications', 'guidance_outcomes'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
