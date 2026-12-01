-- M41 Facilities, maintenance and bookings.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER', 'CANTEEN', 'WARDEN', 'FACILITIES_MANAGER'));

CREATE TABLE fac_space (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  kind            text NOT NULL CHECK (kind IN ('ROOM', 'HALL', 'GROUND', 'LAB', 'OTHER')),
  capacity        integer CHECK (capacity IS NULL OR capacity BETWEEN 1 AND 100000),
  needs_approval  boolean NOT NULL DEFAULT false,
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

CREATE TABLE fac_booking (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  space_id        uuid NOT NULL REFERENCES fac_space (id) ON DELETE CASCADE,
  starts_at       timestamptz NOT NULL,
  ends_at         timestamptz NOT NULL,
  purpose         text NOT NULL CHECK (length(purpose) BETWEEN 1 AND 200),
  attendees       integer CHECK (attendees IS NULL OR attendees BETWEEN 1 AND 100000),
  status          text NOT NULL CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED')),
  reply           text CHECK (reply IS NULL OR length(reply) <= 300),
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  requested_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK (ends_at > starts_at)
);
CREATE INDEX fac_booking_space_idx ON fac_booking (space_id, starts_at);

CREATE TABLE fac_ticket (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  number          integer NOT NULL,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  detail          text CHECK (detail IS NULL OR length(detail) <= 1000),
  location        text NOT NULL CHECK (length(location) BETWEEN 1 AND 120),
  category        text NOT NULL CHECK (category IN ('ELECTRICAL', 'PLUMBING', 'CIVIL', 'FURNITURE', 'CLEANING', 'SAFETY', 'OTHER')),
  priority        text NOT NULL CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
  status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_PROGRESS', 'ON_HOLD', 'RESOLVED', 'CANCELLED')),
  due_at          timestamptz NOT NULL,
  assignee        text CHECK (assignee IS NULL OR length(assignee) <= 120),
  vendor_id       uuid REFERENCES inv_vendor (id) ON DELETE SET NULL,
  cost_paise      bigint NOT NULL DEFAULT 0 CHECK (cost_paise >= 0),
  raised_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  raised_at       timestamptz NOT NULL DEFAULT clock_timestamp(),
  resolved_at     timestamptz,
  UNIQUE (organization_id, number)
);

CREATE TABLE fac_ticket_note (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  ticket_id       uuid NOT NULL REFERENCES fac_ticket (id) ON DELETE CASCADE,
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 500),
  author_id       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  written_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE fac_check (
  id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id     uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  title               text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  kind                text NOT NULL CHECK (kind IN ('FIRE', 'ELECTRICAL', 'LIFT', 'WATER', 'BUILDING', 'OTHER')),
  statutory           boolean NOT NULL DEFAULT false,
  every_days          integer NOT NULL CHECK (every_days BETWEEN 1 AND 3650),
  next_due            date NOT NULL,
  responsible         text CHECK (responsible IS NULL OR length(responsible) <= 120),
  certificate_no      text CHECK (certificate_no IS NULL OR length(certificate_no) <= 80),
  certificate_expires date,
  active              boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, title)
);

-- An inspection record is evidence: it is added to, never changed.
CREATE TABLE fac_check_log (
  id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id     uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  check_id            uuid NOT NULL REFERENCES fac_check (id) ON DELETE RESTRICT,
  done_on             date NOT NULL,
  result              text NOT NULL CHECK (result IN ('PASS', 'ATTENTION', 'FAIL')),
  note                text NOT NULL CHECK (length(note) BETWEEN 1 AND 500),
  certificate_no      text,
  certificate_expires date,
  recorded_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  recorded_at         timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE UPDATE, DELETE ON fac_check_log FROM sb_app;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['fac_space', 'fac_booking', 'fac_ticket', 'fac_ticket_note', 'fac_check', 'fac_check_log'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('FACILITIES', 'Facilities & bookings', 'Repair requests, inspections and certificates, room and ground booking',
   ARRAY['fac_tickets', 'fac_bookings', 'fac_inspections']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'FACILITIES', 'depth', 'ADVANCED',
         'features', '["fac_tickets", "fac_bookings", "fac_inspections"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'FACILITIES', en.plan_code, 'ADVANCED',
       ARRAY['fac_tickets', 'fac_bookings', 'fac_inspections'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
