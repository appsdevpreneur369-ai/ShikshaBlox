-- M29 Integrations and developer access.

CREATE TABLE integ_key (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  prefix          text NOT NULL,
  key_hash        text NOT NULL UNIQUE,
  scopes          text NOT NULL,
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  last_used_at    timestamptz,
  revoked_at      timestamptz
);

CREATE TABLE integ_webhook (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  url             text NOT NULL CHECK (url LIKE 'https://%' AND length(url) <= 500),
  events          text NOT NULL,
  secret          text NOT NULL,
  active          boolean NOT NULL DEFAULT true,
  last_event      bigint NOT NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE integ_delivery (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  webhook_id      uuid NOT NULL REFERENCES integ_webhook (id) ON DELETE CASCADE,
  audit_id        bigint NOT NULL,
  event           text NOT NULL,
  body            text NOT NULL,
  status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
  attempts        integer NOT NULL DEFAULT 0,
  http_status     integer,
  error           text,
  next_try_at     timestamptz NOT NULL DEFAULT now(),
  created_at      timestamptz NOT NULL DEFAULT now(),
  sent_at         timestamptz,
  UNIQUE (webhook_id, audit_id)
);
CREATE INDEX integ_delivery_due_idx ON integ_delivery (organization_id, status, next_try_at);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['integ_key', 'integ_webhook', 'integ_delivery'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('INTEGRATIONS', 'Integrations', 'Read-only API keys, event webhooks and learning-system export',
   ARRAY['api_access', 'webhooks', 'oneroster_export']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'INTEGRATIONS', 'depth', 'ADVANCED',
         'features', '["api_access", "webhooks", "oneroster_export"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'INTEGRATIONS', en.plan_code, 'ADVANCED',
       ARRAY['api_access', 'webhooks', 'oneroster_export'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
