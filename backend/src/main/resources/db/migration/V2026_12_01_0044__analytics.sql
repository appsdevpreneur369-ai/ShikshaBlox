-- M27 Analytics and command centre.

CREATE TABLE analytics_report (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  dataset         text NOT NULL CHECK (length(dataset) BETWEEN 1 AND 40),
  columns         text NOT NULL CHECK (length(columns) BETWEEN 1 AND 1000),
  section_id      uuid REFERENCES class_section (id) ON DELETE SET NULL,
  last_days       integer CHECK (last_days IS NULL OR last_days BETWEEN 1 AND 3650),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, name)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['analytics_report'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('ANALYTICS', 'Analytics & command centre', 'Headline figures, trends, follow-up lists and a report builder',
   ARRAY['command_centre', 'report_builder', 'report_export']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ANALYTICS', 'depth', 'BASIC',
         'features', '["command_centre"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'LITE';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ANALYTICS', 'depth', 'STANDARD',
         'features', '["command_centre", "report_builder", "report_export"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ANALYTICS', 'depth', 'ADVANCED',
         'features', '["command_centre", "report_builder", "report_export"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ANALYTICS', en.plan_code, 'BASIC',
       ARRAY['command_centre'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'LITE'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ANALYTICS', en.plan_code, 'STANDARD',
       ARRAY['command_centre', 'report_builder', 'report_export'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ANALYTICS', en.plan_code, 'ADVANCED',
       ARRAY['command_centre', 'report_builder', 'report_export'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
