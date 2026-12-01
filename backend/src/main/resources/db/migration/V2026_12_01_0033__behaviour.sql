-- M33 Behaviour and pastoral care.

CREATE TABLE behaviour_category (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  kind            text NOT NULL CHECK (kind IN ('POSITIVE', 'CONCERN')),
  points          integer NOT NULL CHECK (points BETWEEN 0 AND 10),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

-- A wrong entry is cancelled with a reason, never edited or removed on its own.
CREATE TABLE behaviour_entry (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  category_id     uuid NOT NULL REFERENCES behaviour_category (id) ON DELETE RESTRICT,
  kind            text NOT NULL CHECK (kind IN ('POSITIVE', 'CONCERN')),
  points          integer NOT NULL,
  note            text CHECK (note IS NULL OR length(note) <= 500),
  happened_on     date NOT NULL,
  family_visible  boolean NOT NULL,
  house_point_id  uuid,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
  cancelled_at    timestamptz,
  cancel_reason   text CHECK (cancel_reason IS NULL OR length(cancel_reason) <= 200)
);
CREATE INDEX behaviour_entry_student_idx ON behaviour_entry (student_id, happened_on);

CREATE TABLE behaviour_step (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  points          integer NOT NULL CHECK (points BETWEEN 1 AND 500),
  window_days     integer NOT NULL CHECK (window_days BETWEEN 1 AND 366),
  suggestion      text NOT NULL CHECK (length(suggestion) BETWEEN 1 AND 200),
  UNIQUE (organization_id, points, window_days)
);

CREATE TABLE behaviour_action (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id        uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  kind              text NOT NULL CHECK (kind IN ('DETENTION', 'RESTORATIVE', 'PARENT_MEETING', 'MENTORING')),
  scheduled_at      timestamptz NOT NULL,
  venue             text CHECK (venue IS NULL OR length(venue) <= 80),
  reason            text NOT NULL CHECK (length(reason) BETWEEN 1 AND 300),
  status            text NOT NULL DEFAULT 'PLANNED' CHECK (status IN ('PLANNED', 'DONE', 'MISSED', 'CANCELLED')),
  outcome           text CHECK (outcome IS NULL OR length(outcome) <= 1000),
  family_visible    boolean NOT NULL DEFAULT true,
  acknowledged_at   timestamptz,
  created_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at        timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX behaviour_action_student_idx ON behaviour_action (student_id);

CREATE TABLE behaviour_note (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  written_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE UPDATE ON behaviour_note FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['behaviour_category', 'behaviour_entry', 'behaviour_step', 'behaviour_action', 'behaviour_note'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('BEHAVIOUR', 'Behaviour & pastoral care', 'Behaviour records, follow-up, restorative actions, parent meetings and pastoral notes',
   ARRAY['behaviour_log', 'behaviour_categories', 'pastoral_actions', 'pastoral_notes', 'escalation_steps']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'BEHAVIOUR', 'depth', 'BASIC',
         'features', '["behaviour_log", "behaviour_categories"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'LITE';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'BEHAVIOUR', 'depth', 'STANDARD',
         'features', '["behaviour_log", "behaviour_categories", "pastoral_actions", "pastoral_notes", "escalation_steps"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'BEHAVIOUR', 'depth', 'ADVANCED',
         'features', '["behaviour_log", "behaviour_categories", "pastoral_actions", "pastoral_notes", "escalation_steps"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'BEHAVIOUR', en.plan_code, 'BASIC',
       ARRAY['behaviour_log', 'behaviour_categories'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'LITE'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'BEHAVIOUR', en.plan_code, 'STANDARD',
       ARRAY['behaviour_log', 'behaviour_categories', 'pastoral_actions', 'pastoral_notes', 'escalation_steps'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'BEHAVIOUR', en.plan_code, 'ADVANCED',
       ARRAY['behaviour_log', 'behaviour_categories', 'pastoral_actions', 'pastoral_notes', 'escalation_steps'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
