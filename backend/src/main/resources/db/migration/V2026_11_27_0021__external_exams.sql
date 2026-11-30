-- M45 External exam entries (medium depth): an entry session per board exam (e.g. CBSE Class 9 /
-- 11 registration, Class 10 / 12 List of Candidates, or another external exam), the subjects on
-- offer with board codes, candidates built from the chosen classes with their subject choices,
-- category / CWSN details collected only for the entry, an eligibility check, an entry file in
-- the board's common columns, fee status, roll numbers imported after submission, and results
-- imported for analysis. Official board portals are used for the actual submission.

CREATE TABLE ext_session (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  academic_year   text NOT NULL,
  board           text NOT NULL CHECK (board IN ('CBSE', 'ICSE', 'STATE', 'OTHER')),
  kind            text NOT NULL CHECK (kind IN ('REGISTRATION', 'LOC', 'OTHER')),
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  grades          text[] NOT NULL,
  fee_paise       bigint NOT NULL DEFAULT 0 CHECK (fee_paise >= 0),
  deadline        date,
  min_subjects    integer NOT NULL DEFAULT 1 CHECK (min_subjects BETWEEN 0 AND 12),
  max_subjects    integer NOT NULL DEFAULT 7 CHECK (max_subjects BETWEEN 1 AND 12),
  status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'SUBMITTED', 'RESULTS')),
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK (max_subjects >= min_subjects)
);

CREATE TABLE ext_subject (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  session_id      uuid NOT NULL REFERENCES ext_session (id) ON DELETE CASCADE,
  code            text NOT NULL CHECK (length(code) BETWEEN 1 AND 20),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  compulsory      boolean NOT NULL DEFAULT false,
  sort_order      integer NOT NULL DEFAULT 0,
  UNIQUE (session_id, code)
);

CREATE TABLE ext_candidate (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  session_id      uuid NOT NULL REFERENCES ext_session (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  subject_ids     uuid[] NOT NULL DEFAULT '{}',
  category        text CHECK (category IS NULL OR category IN ('GENERAL', 'SC', 'ST', 'OBC', 'EWS')),
  cwsn            text CHECK (cwsn IS NULL OR length(cwsn) <= 200),     -- access arrangements
  fee_paid        boolean NOT NULL DEFAULT false,
  receipt_no      text CHECK (receipt_no IS NULL OR length(receipt_no) <= 40),
  roll_no         text CHECK (roll_no IS NULL OR length(roll_no) <= 30),
  result          text CHECK (result IS NULL OR length(result) <= 40),
  excluded        boolean NOT NULL DEFAULT false,
  UNIQUE (session_id, student_id)
);

CREATE TABLE ext_result (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  candidate_id    uuid NOT NULL REFERENCES ext_candidate (id) ON DELETE CASCADE,
  subject_code    text NOT NULL,
  marks           numeric(6, 2),
  grade           text CHECK (grade IS NULL OR length(grade) <= 6),
  PRIMARY KEY (candidate_id, subject_code)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['ext_session', 'ext_subject', 'ext_candidate', 'ext_result'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('EXTERNAL_EXAMS', 'External exam entries', 'Board registration / LOC data, subject choices, eligibility check, entry file, roll numbers, results import',
   ARRAY['entries', 'entry_file', 'results_import']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'EXTERNAL_EXAMS',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["entries", "entry_file", "results_import"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'EXTERNAL_EXAMS', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['entries', 'entry_file', 'results_import'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
