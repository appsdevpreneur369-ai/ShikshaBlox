-- M20 Hostel and boarding. Sold as an add-on; listed under Global so it can be granted.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_APPROVER', 'CONTENT_EDITOR', 'VIEWER', 'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER', 'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN', 'SAFEGUARDING_LEAD', 'COUNSELLOR', 'STORE_KEEPER', 'CANTEEN', 'WARDEN'));

CREATE TABLE hostel (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  kind            text NOT NULL CHECK (kind IN ('BOYS', 'GIRLS', 'MIXED')),
  warden_user_id  uuid REFERENCES app_user (id) ON DELETE SET NULL,
  phone           text CHECK (phone IS NULL OR length(phone) <= 20),
  UNIQUE (organization_id, name)
);

CREATE TABLE hostel_room (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  hostel_id       uuid NOT NULL REFERENCES hostel (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 20),
  beds            integer NOT NULL CHECK (beds BETWEEN 1 AND 60),
  UNIQUE (hostel_id, name)
);

CREATE TABLE hostel_stay (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  room_id         uuid NOT NULL REFERENCES hostel_room (id) ON DELETE RESTRICT,
  bed             integer NOT NULL CHECK (bed >= 1),
  from_date       date NOT NULL,
  to_date         date,
  monthly_paise   bigint NOT NULL DEFAULT 0 CHECK (monthly_paise >= 0),
  mess            text NOT NULL DEFAULT 'VEGETARIAN' CHECK (mess IN ('VEGETARIAN', 'NON_VEGETARIAN', 'NONE')),
  CHECK (to_date IS NULL OR to_date >= from_date)
);
-- One bed for one boarder, and one bed for a boarder.
CREATE UNIQUE INDEX hostel_stay_student_idx ON hostel_stay (student_id) WHERE to_date IS NULL;
CREATE UNIQUE INDEX hostel_stay_bed_idx ON hostel_stay (room_id, bed) WHERE to_date IS NULL;

CREATE TABLE hostel_rollcall (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  hostel_id       uuid NOT NULL REFERENCES hostel (id) ON DELETE CASCADE,
  day             date NOT NULL,
  slot            text NOT NULL CHECK (slot IN ('MORNING', 'EVENING', 'NIGHT')),
  taken_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  taken_at        timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE (hostel_id, day, slot)
);

CREATE TABLE hostel_rollmark (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  rollcall_id     uuid NOT NULL REFERENCES hostel_rollcall (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  status          text NOT NULL CHECK (status IN ('PRESENT', 'ABSENT', 'OUT', 'SICK')),
  PRIMARY KEY (rollcall_id, student_id)
);

CREATE TABLE hostel_outing (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  leaves_at       timestamptz NOT NULL,
  returns_at      timestamptz NOT NULL,
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 300),
  going_with      text NOT NULL CHECK (length(going_with) BETWEEN 1 AND 120),
  guardian_id     uuid REFERENCES guardian (id) ON DELETE SET NULL,
  status          text NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'OUT', 'BACK', 'CANCELLED')),
  reply           text CHECK (reply IS NULL OR length(reply) <= 300),
  decided_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  went_at         timestamptz,
  back_at         timestamptz,
  requested_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK (returns_at > leaves_at)
);
CREATE INDEX hostel_outing_student_idx ON hostel_outing (student_id);

CREATE TABLE hostel_visitor (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  visitor         text NOT NULL CHECK (length(visitor) BETWEEN 1 AND 120),
  relation        text NOT NULL CHECK (length(relation) BETWEEN 1 AND 60),
  arrived_at      timestamptz NOT NULL DEFAULT clock_timestamp(),
  left_at         timestamptz,
  note            text CHECK (note IS NULL OR length(note) <= 300),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL
);

CREATE TABLE hostel_message (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  from_school     boolean NOT NULL,
  author          text NOT NULL,
  body            text NOT NULL CHECK (length(body) BETWEEN 1 AND 1000),
  sent_at         timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX hostel_message_student_idx ON hostel_message (student_id, sent_at);

CREATE TABLE hostel_charge (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  stay_id         uuid NOT NULL REFERENCES hostel_stay (id) ON DELETE CASCADE,
  period          text NOT NULL CHECK (period ~ '^\d{4}-\d{2}$'),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  billed_at       timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (stay_id, period)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['hostel', 'hostel_room', 'hostel_stay', 'hostel_rollcall', 'hostel_rollmark', 'hostel_outing', 'hostel_visitor', 'hostel_message', 'hostel_charge'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('HOSTEL', 'Hostel & boarding', 'Rooms and beds, roll calls, outings, visitors, house-parent messages and boarding charges',
   ARRAY['hostel_rooms', 'hostel_rollcall', 'hostel_outings', 'hostel_visitors', 'hostel_messages', 'hostel_billing']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'HOSTEL', 'depth', 'ADVANCED',
         'features', '["hostel_rooms", "hostel_rollcall", "hostel_outings", "hostel_visitors", "hostel_messages", "hostel_billing"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'HOSTEL', en.plan_code, 'ADVANCED',
       ARRAY['hostel_rooms', 'hostel_rollcall', 'hostel_outings', 'hostel_visitors', 'hostel_messages', 'hostel_billing'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
