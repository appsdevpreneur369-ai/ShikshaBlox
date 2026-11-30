-- M39 Recruitment & onboarding: vacancies with approval shown on the school's careers page, online
-- and walk-in applications with a private CV, a pipeline, interviews with panel scorecards, offer
-- letters with approval, joining and onboarding checklist, and conversion to a staff record (M05).

CREATE TABLE recruitment_settings (
  organization_id uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  criteria        jsonb NOT NULL,                          -- what interviewers score, 1 to 5
  checklist       jsonb NOT NULL,                          -- [{label, stage, required}]
  offer_template  text NOT NULL CHECK (length(offer_template) BETWEEN 1 AND 8000),
  next_vacancy_no integer NOT NULL DEFAULT 1,
  next_applicant_no integer NOT NULL DEFAULT 1,
  updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE vacancy (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  reference       text NOT NULL,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  department      text CHECK (department IS NULL OR length(department) <= 80),
  location        text CHECK (location IS NULL OR length(location) <= 120),
  employment_type text NOT NULL DEFAULT 'PERMANENT'
                  CHECK (employment_type IN ('PERMANENT', 'PROBATION', 'CONTRACT', 'PART_TIME', 'VISITING')),
  teaching        boolean NOT NULL DEFAULT true,
  openings        integer NOT NULL DEFAULT 1 CHECK (openings BETWEEN 1 AND 100),
  description     text NOT NULL CHECK (length(description) BETWEEN 1 AND 5000),
  requirements    text CHECK (requirements IS NULL OR length(requirements) <= 3000),
  closes_on       date,
  on_website      boolean NOT NULL DEFAULT true,
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PENDING', 'OPEN', 'CLOSED')),
  review_note     text CHECK (review_note IS NULL OR length(review_note) <= 200),
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at     timestamptz,
  created_at      timestamptz NOT NULL DEFAULT now(),
  updated_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, reference)
);
CREATE INDEX vacancy_status_idx ON vacancy (organization_id, status);

CREATE TABLE job_application (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  vacancy_id      uuid NOT NULL REFERENCES vacancy (id) ON DELETE CASCADE,
  reference       text NOT NULL,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  phone           text NOT NULL CHECK (length(phone) BETWEEN 8 AND 20),
  email           text CHECK (email IS NULL OR length(email) <= 200),
  qualification   text CHECK (qualification IS NULL OR length(qualification) <= 200),
  experience_years numeric(4, 1) CHECK (experience_years BETWEEN 0 AND 60),
  current_employer text CHECK (current_employer IS NULL OR length(current_employer) <= 160),
  message         text CHECK (message IS NULL OR length(message) <= 2000),
  source          text NOT NULL DEFAULT 'WEBSITE' CHECK (source IN ('WEBSITE', 'WALK_IN', 'REFERRAL', 'AGENCY', 'OTHER')),
  stage           text NOT NULL DEFAULT 'NEW'
                  CHECK (stage IN ('NEW', 'SHORTLISTED', 'INTERVIEW', 'SELECTED', 'OFFERED', 'ACCEPTED', 'JOINED', 'REJECTED', 'WITHDRAWN')),
  consent         boolean NOT NULL DEFAULT false,
  staff_id        uuid REFERENCES staff (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  updated_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, reference)
);
CREATE INDEX job_application_vacancy_idx ON job_application (vacancy_id, stage);

CREATE TABLE job_application_file (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  application_id    uuid NOT NULL REFERENCES job_application (id) ON DELETE CASCADE,
  label             text NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
  original_filename text NOT NULL,
  content_type      text NOT NULL,
  size_bytes        bigint NOT NULL,
  storage_key       text NOT NULL,
  created_at        timestamptz NOT NULL DEFAULT now()
);

-- Notes and stage changes, oldest first.
CREATE TABLE job_application_event (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  application_id  uuid NOT NULL REFERENCES job_application (id) ON DELETE CASCADE,
  text            text NOT NULL CHECK (length(text) BETWEEN 1 AND 500),
  actor_id        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE interview (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  application_id  uuid NOT NULL REFERENCES job_application (id) ON DELETE CASCADE,
  starts_at       timestamptz NOT NULL,
  kind            text NOT NULL CHECK (kind IN ('IN_PERSON', 'ONLINE', 'PHONE', 'DEMO_CLASS')),
  place           text CHECK (place IS NULL OR length(place) <= 200),
  cancelled       boolean NOT NULL DEFAULT false,
  created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE interview_panelist (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  interview_id    uuid NOT NULL REFERENCES interview (id) ON DELETE CASCADE,
  user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  scores          jsonb,                                   -- {criterion: 1..5}
  recommendation  text CHECK (recommendation IN ('STRONG_YES', 'YES', 'NO', 'STRONG_NO')),
  comments        text CHECK (comments IS NULL OR length(comments) <= 2000),
  submitted_at    timestamptz,
  PRIMARY KEY (interview_id, user_id)
);
CREATE INDEX interview_panelist_user_idx ON interview_panelist (user_id);

CREATE TABLE job_offer (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  application_id  uuid NOT NULL REFERENCES job_application (id) ON DELETE CASCADE,
  designation     text NOT NULL CHECK (length(designation) BETWEEN 1 AND 80),
  joining_date    date NOT NULL,
  monthly_gross   bigint CHECK (monthly_gross IS NULL OR monthly_gross > 0),   -- paise
  respond_by      date,
  letter          text NOT NULL CHECK (length(letter) BETWEEN 1 AND 10000),
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'ACCEPTED', 'DECLINED', 'WITHDRAWN')),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at     timestamptz,
  answered_at     timestamptz,
  created_at      timestamptz NOT NULL DEFAULT now()
);
-- One offer in play per application.
CREATE UNIQUE INDEX job_offer_live_uq ON job_offer (application_id) WHERE status IN ('DRAFT', 'APPROVED', 'ACCEPTED');

CREATE TABLE joining_item (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  application_id  uuid NOT NULL REFERENCES job_application (id) ON DELETE CASCADE,
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 120),
  stage           text NOT NULL CHECK (stage IN ('PRE_JOINING', 'ONBOARDING')),
  required        boolean NOT NULL DEFAULT true,
  check_kind      text CHECK (check_kind IN ('POLICE', 'MEDICAL', 'SAFEGUARDING', 'REFERENCE', 'OTHER')),
  status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DONE', 'WAIVED')),
  note            text CHECK (note IS NULL OR length(note) <= 200),
  done_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  done_at         timestamptz,
  sort_order      integer NOT NULL DEFAULT 0
);
CREATE INDEX joining_item_application_idx ON joining_item (application_id);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['recruitment_settings', 'vacancy', 'job_application', 'job_application_file',
                           'job_application_event', 'interview', 'interview_panelist', 'job_offer', 'joining_item'] LOOP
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
  ('RECRUITMENT', 'Recruitment & onboarding', 'Vacancies, careers page applications, interviews, offers and joining checklist',
   ARRAY['vacancies', 'careers_apply', 'applicant_tracking', 'interviews', 'offers', 'joining_checklist']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'RECRUITMENT',
         'depth', 'ADVANCED',
         'features', '["vacancies", "careers_apply", "applicant_tracking", "interviews", "offers", "joining_checklist"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'RECRUITMENT', en.plan_code, 'ADVANCED',
       ARRAY['vacancies', 'careers_apply', 'applicant_tracking', 'interviews', 'offers', 'joining_checklist'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
