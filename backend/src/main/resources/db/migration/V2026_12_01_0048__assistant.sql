-- M28 AI co-pilots. Sold as an add-on; listed under Global so it can be granted.

CREATE TABLE ai_settings (
  organization_id uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  enabled         boolean NOT NULL DEFAULT true,
  monthly_limit   integer NOT NULL DEFAULT 200 CHECK (monthly_limit BETWEEN 0 AND 100000)
);

CREATE TABLE ai_draft (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  task            text NOT NULL CHECK (task IN ('NOTICE', 'PARENT_MESSAGE', 'REPORT_COMMENT', 'LESSON_OUTLINE')),
  student_id      uuid REFERENCES student (id) ON DELETE CASCADE,
  request         text NOT NULL,
  evidence        text,
  draft           text NOT NULL,
  final_text      text CHECK (final_text IS NULL OR length(final_text) <= 8000),
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'DISCARDED')),
  provider        text NOT NULL,
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp(),
  decided_at      timestamptz
);
CREATE INDEX ai_draft_month_idx ON ai_draft (organization_id, created_at);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['ai_settings', 'ai_draft'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('AI_COPILOT', 'AI co-pilots', 'Drafting help with human approval, a monthly limit and a record of use',
   ARRAY['ai_drafting', 'ai_report_comments', 'ai_lesson_support']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'AI_COPILOT', 'depth', 'ADVANCED',
         'features', '["ai_drafting", "ai_report_comments", "ai_lesson_support"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'AI_COPILOT', en.plan_code, 'ADVANCED',
       ARRAY['ai_drafting', 'ai_report_comments', 'ai_lesson_support'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
