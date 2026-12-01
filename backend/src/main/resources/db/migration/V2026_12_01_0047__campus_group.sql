-- M30 Multi-campus and group control. Sold as an add-on; listed under Global so it can be granted.

-- Held by the lead school.
CREATE TABLE grp_group (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL UNIQUE REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  created_at      timestamptz NOT NULL DEFAULT now()
);

-- Held by the invited school, which alone decides to join and what to share.
CREATE TABLE grp_member (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  group_id         uuid NOT NULL REFERENCES grp_group (id) ON DELETE CASCADE,
  group_name       text NOT NULL,
  lead_name        text NOT NULL,
  school_name      text NOT NULL,
  status           text NOT NULL DEFAULT 'INVITED' CHECK (status IN ('INVITED', 'JOINED', 'LEFT')),
  share_students   boolean NOT NULL DEFAULT false,
  share_attendance boolean NOT NULL DEFAULT false,
  share_fees       boolean NOT NULL DEFAULT false,
  invited_at       timestamptz NOT NULL DEFAULT now(),
  answered_at      timestamptz,
  UNIQUE (organization_id, group_id)
);

CREATE TABLE grp_policy (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  group_id        uuid NOT NULL REFERENCES grp_group (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 10000),
  version         integer NOT NULL DEFAULT 1,
  published_at    timestamptz NOT NULL DEFAULT now(),
  UNIQUE (group_id, title)
);

-- A member's agreement to a policy, with its own local note.
CREATE TABLE grp_adoption (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  policy_id       uuid NOT NULL REFERENCES grp_policy (id) ON DELETE CASCADE,
  version         integer NOT NULL,
  local_note      text CHECK (local_note IS NULL OR length(local_note) <= 2000),
  adopted_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  adopted_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, policy_id)
);

-- Held by the sending school. details is what the receiving school is offered, and nothing else.
CREATE TABLE grp_transfer (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  group_id          uuid NOT NULL REFERENCES grp_group (id) ON DELETE CASCADE,
  student_id        uuid REFERENCES student (id) ON DELETE SET NULL,
  student_name      text NOT NULL,
  from_name         text NOT NULL,
  to_organization   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  to_name           text NOT NULL,
  details           text NOT NULL,
  status            text NOT NULL DEFAULT 'OFFERED' CHECK (status IN ('OFFERED', 'ACCEPTED', 'DECLINED', 'WITHDRAWN')),
  reply             text CHECK (reply IS NULL OR length(reply) <= 300),
  offered_at        timestamptz NOT NULL DEFAULT now(),
  answered_at       timestamptz
);
CREATE UNIQUE INDEX grp_transfer_open_idx ON grp_transfer (student_id) WHERE status = 'OFFERED';

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['grp_group', 'grp_member', 'grp_policy', 'grp_adoption', 'grp_transfer'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('MULTI_CAMPUS', 'Multi-campus & group', 'Group of schools: shared totals, group policies and student transfers',
   ARRAY['group_reports', 'group_policies', 'group_transfers']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'MULTI_CAMPUS', 'depth', 'ADVANCED',
         'features', '["group_reports", "group_policies", "group_transfers"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'MULTI_CAMPUS', en.plan_code, 'ADVANCED',
       ARRAY['group_reports', 'group_policies', 'group_transfers'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
