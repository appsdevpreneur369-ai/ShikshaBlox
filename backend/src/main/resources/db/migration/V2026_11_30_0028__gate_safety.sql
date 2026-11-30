-- M15 Gate, visitor & pickup safety: visitor passes with a code, a watch list, who may collect each
-- child, early collection requested by parents and approved by the school, every release recorded,
-- an incident log whose entries cannot be rewritten, and an emergency headcount.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER',
                  'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY'));

CREATE TABLE gate_visit (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  pass_code       text NOT NULL CHECK (length(pass_code) = 6),
  visitor_name    text NOT NULL CHECK (length(visitor_name) BETWEEN 1 AND 120),
  phone           text CHECK (phone IS NULL OR length(phone) BETWEEN 8 AND 20),
  company         text CHECK (company IS NULL OR length(company) <= 120),
  purpose         text NOT NULL CHECK (length(purpose) BETWEEN 1 AND 200),
  host_user_id    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  host_name       text CHECK (host_name IS NULL OR length(host_name) <= 120),
  expected_on     date NOT NULL,
  people          integer NOT NULL DEFAULT 1 CHECK (people BETWEEN 1 AND 50),
  vehicle_no      text CHECK (vehicle_no IS NULL OR length(vehicle_no) <= 20),
  status          text NOT NULL DEFAULT 'EXPECTED'
                  CHECK (status IN ('EXPECTED', 'INSIDE', 'LEFT', 'CANCELLED', 'DENIED')),
  -- Which kind of identity paper was shown; its number is never stored.
  id_seen         text CHECK (id_seen IS NULL OR id_seen IN ('AADHAAR', 'DRIVING_LICENCE', 'VOTER_ID', 'PASSPORT', 'WORK_ID', 'OTHER', 'NONE')),
  badge_no        text CHECK (badge_no IS NULL OR length(badge_no) <= 20),
  note            text CHECK (note IS NULL OR length(note) <= 200),
  watch_override  text CHECK (watch_override IS NULL OR length(watch_override) <= 200),
  checked_in_at   timestamptz,
  checked_in_by   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  checked_out_at  timestamptz,
  checked_out_by  uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX gate_visit_code_uq ON gate_visit (organization_id, pass_code) WHERE status IN ('EXPECTED', 'INSIDE');
CREATE INDEX gate_visit_day_idx ON gate_visit (organization_id, expected_on);
CREATE INDEX gate_visit_inside_idx ON gate_visit (organization_id, status);

CREATE TABLE gate_watch (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  phone           text CHECK (phone IS NULL OR length(phone) BETWEEN 8 AND 20),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 300),
  active          boolean NOT NULL DEFAULT true,
  added_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);

-- Adults the family or school has authorised in addition to guardians.
CREATE TABLE gate_collector (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  relation        text CHECK (relation IS NULL OR length(relation) <= 60),
  phone           text CHECK (phone IS NULL OR length(phone) BETWEEN 8 AND 20),
  valid_until     date,
  added_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX gate_collector_student_idx ON gate_collector (student_id);

-- A request to collect a child early, and every release of a child at the gate.
CREATE TABLE gate_release (
  id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id    uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id         uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  guardian_id        uuid REFERENCES guardian (id) ON DELETE SET NULL,   -- who asked, from the portal
  needed_on          date NOT NULL,
  needed_at          time,
  reason             text CHECK (reason IS NULL OR length(reason) <= 300),
  collector_name     text NOT NULL CHECK (length(collector_name) BETWEEN 1 AND 120),
  collector_relation text CHECK (collector_relation IS NULL OR length(collector_relation) <= 60),
  collector_phone    text CHECK (collector_phone IS NULL OR length(collector_phone) <= 20),
  status             text NOT NULL CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'RELEASED')),
  pass_code          text CHECK (pass_code IS NULL OR length(pass_code) = 6),
  method             text CHECK (method IN ('PASS_CODE', 'ID_CHECK', 'OVERRIDE')),
  decision_note      text CHECK (decision_note IS NULL OR length(decision_note) <= 300),
  decided_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_at         timestamptz,
  released_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  released_at        timestamptz,
  created_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at         timestamptz NOT NULL DEFAULT now(),
  CHECK (status <> 'RELEASED' OR (released_at IS NOT NULL AND method IS NOT NULL))
);
CREATE INDEX gate_release_day_idx ON gate_release (organization_id, needed_on);
CREATE INDEX gate_release_student_idx ON gate_release (student_id, needed_on);
-- A child leaves through the gate once a day.
CREATE UNIQUE INDEX gate_release_once_uq ON gate_release (student_id, needed_on) WHERE status = 'RELEASED';

CREATE TABLE gate_incident (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('UNAUTHORISED_PICKUP', 'WATCH_LIST', 'TRESPASS', 'INJURY', 'AGGRESSION', 'LOST_CHILD', 'VEHICLE', 'EMERGENCY', 'OTHER')),
  occurred_at     timestamptz NOT NULL,
  description     text NOT NULL CHECK (length(description) BETWEEN 1 AND 2000),
  student_id      uuid REFERENCES student (id) ON DELETE SET NULL,
  status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
  reported_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX gate_incident_idx ON gate_incident (organization_id, status, occurred_at DESC);

-- Follow-up and closing notes are added; nothing already written is changed.
CREATE TABLE gate_incident_note (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  incident_id     uuid NOT NULL REFERENCES gate_incident (id) ON DELETE CASCADE,
  note            text NOT NULL CHECK (length(note) BETWEEN 1 AND 1000),
  added_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE gate_muster (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('DRILL', 'EMERGENCY')),
  started_at      timestamptz NOT NULL DEFAULT now(),
  started_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  ended_at        timestamptz,
  ended_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  note            text CHECK (note IS NULL OR length(note) <= 500)
);
CREATE UNIQUE INDEX gate_muster_open_uq ON gate_muster (organization_id) WHERE ended_at IS NULL;

CREATE TABLE gate_muster_person (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  muster_id       uuid NOT NULL REFERENCES gate_muster (id) ON DELETE CASCADE,
  person_type     text NOT NULL CHECK (person_type IN ('STUDENT', 'STAFF', 'VISITOR')),
  ref_id          uuid NOT NULL,
  name            text NOT NULL,
  group_label     text NOT NULL,
  state           text NOT NULL DEFAULT 'UNKNOWN' CHECK (state IN ('UNKNOWN', 'SAFE', 'MISSING', 'NOT_ON_SITE')),
  marked_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  marked_at       timestamptz,
  UNIQUE (muster_id, person_type, ref_id)
);
CREATE INDEX gate_muster_person_idx ON gate_muster_person (muster_id, group_label);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['gate_visit', 'gate_watch', 'gate_collector', 'gate_release', 'gate_incident',
                           'gate_incident_note', 'gate_muster', 'gate_muster_person'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- What happened is a record: the application may close an incident but never rewrite or remove it.
CREATE FUNCTION gate_incident_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF sb_is_system() THEN
    RETURN COALESCE(NEW, OLD);
  END IF;
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'incident records cannot be deleted';
  END IF;
  -- Removing a user or a student only empties the reference; nothing else may change but the status.
  IF NEW.kind IS DISTINCT FROM OLD.kind OR NEW.occurred_at IS DISTINCT FROM OLD.occurred_at
     OR NEW.description IS DISTINCT FROM OLD.description
     OR (NEW.reported_by IS DISTINCT FROM OLD.reported_by AND NEW.reported_by IS NOT NULL)
     OR (NEW.student_id IS DISTINCT FROM OLD.student_id AND NEW.student_id IS NOT NULL) THEN
    RAISE EXCEPTION 'incident records cannot be rewritten';
  END IF;
  RETURN NEW;
END
$$;
CREATE TRIGGER gate_incident_keep BEFORE UPDATE OR DELETE ON gate_incident
  FOR EACH ROW EXECUTE FUNCTION gate_incident_keep();

REVOKE UPDATE, DELETE ON gate_incident_note FROM PUBLIC;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sb_app') THEN
    REVOKE UPDATE, DELETE ON gate_incident_note FROM sb_app;
  END IF;
END
$$;

-- Standard and Global include gate safety; Lite buys it as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('GATE_SAFETY', 'Gate & visitor safety', 'Visitor passes, watch list, safe pickup, early collection, incidents and emergency headcount',
   ARRAY['visitor_passes', 'watch_list', 'pickup_release', 'collection_requests', 'gate_incidents', 'emergency_muster']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'GATE_SAFETY',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["visitor_passes", "watch_list", "pickup_release", "collection_requests", "gate_incidents", "emergency_muster"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'GATE_SAFETY', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['visitor_passes', 'watch_list', 'pickup_release', 'collection_requests', 'gate_incidents', 'emergency_muster'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
