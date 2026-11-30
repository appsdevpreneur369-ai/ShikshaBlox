-- M05 Staff & HR (small + medium depth): staff records with or without a Studio sign-in,
-- qualifications, private documents, verification checks with expiry; weekly offs and holidays;
-- staff attendance marked by HR or self check-in near the school; leave types, balances,
-- applications with approval; monthly register and payroll inputs for M22.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER'));

CREATE TABLE hr_settings (
  organization_id     uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  employee_prefix     text NOT NULL DEFAULT 'EMP-' CHECK (length(employee_prefix) <= 10),
  next_employee_no    integer NOT NULL DEFAULT 1 CHECK (next_employee_no > 0),
  weekly_offs         integer[] NOT NULL DEFAULT ARRAY[7],          -- ISO weekdays
  leave_year_start    integer NOT NULL DEFAULT 4 CHECK (leave_year_start BETWEEN 1 AND 12),
  self_checkin        boolean NOT NULL DEFAULT false,
  latitude            numeric(9, 6) CHECK (latitude BETWEEN -90 AND 90),
  longitude           numeric(9, 6) CHECK (longitude BETWEEN -180 AND 180),
  radius_m            integer NOT NULL DEFAULT 200 CHECK (radius_m BETWEEN 50 AND 5000),
  day_starts          time NOT NULL DEFAULT '08:00',
  late_after_minutes  integer NOT NULL DEFAULT 15 CHECK (late_after_minutes BETWEEN 0 AND 240),
  updated_at          timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE hr_holiday (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  date            date NOT NULL,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  PRIMARY KEY (organization_id, date)
);

CREATE TABLE staff (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  user_id           uuid REFERENCES app_user (id) ON DELETE SET NULL,    -- null = no Studio sign-in
  employee_code     text NOT NULL CHECK (length(employee_code) BETWEEN 1 AND 30),
  name              text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  designation       text CHECK (designation IS NULL OR length(designation) <= 80),
  department        text CHECK (department IS NULL OR length(department) <= 80),
  employment_type   text NOT NULL DEFAULT 'PERMANENT'
                    CHECK (employment_type IN ('PERMANENT', 'PROBATION', 'CONTRACT', 'PART_TIME', 'VISITING')),
  teaching          boolean NOT NULL DEFAULT false,
  status            text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'EXITED')),
  join_date         date,
  exit_date         date,
  exit_reason       text CHECK (exit_reason IS NULL OR length(exit_reason) <= 200),
  contract_ends     date,
  phone             text CHECK (phone IS NULL OR length(phone) BETWEEN 6 AND 20),
  email             text CHECK (email IS NULL OR length(email) <= 200),
  date_of_birth     date,
  gender            text CHECK (gender IS NULL OR gender IN ('FEMALE', 'MALE', 'OTHER')),
  address           text CHECK (address IS NULL OR length(address) <= 500),
  emergency_contact text CHECK (emergency_contact IS NULL OR length(emergency_contact) <= 200),
  created_at        timestamptz NOT NULL DEFAULT now(),
  updated_at        timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, employee_code),
  CHECK (exit_date IS NULL OR join_date IS NULL OR exit_date >= join_date)
);
CREATE UNIQUE INDEX staff_user_uq ON staff (organization_id, user_id) WHERE user_id IS NOT NULL;

CREATE TABLE staff_qualification (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  institution     text CHECK (institution IS NULL OR length(institution) <= 160),
  year            integer CHECK (year IS NULL OR year BETWEEN 1950 AND 2100)
);

CREATE TABLE staff_document (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id   uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id          uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  title             text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  original_filename text NOT NULL,
  content_type      text NOT NULL,
  size_bytes        bigint NOT NULL,
  storage_key       text NOT NULL,
  uploaded_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at        timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE staff_check (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('POLICE', 'MEDICAL', 'SAFEGUARDING', 'REFERENCE', 'OTHER')),
  status          text NOT NULL CHECK (status IN ('PENDING', 'CLEARED', 'CONCERN')),
  checked_on      date,
  expires_on      date,
  note            text CHECK (note IS NULL OR length(note) <= 200)
);

CREATE TABLE staff_attendance (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  date            date NOT NULL,
  status          text NOT NULL CHECK (status IN ('P', 'A', 'H', 'LV', 'OD')),
  late            boolean NOT NULL DEFAULT false,
  check_in        timestamptz,
  check_out       timestamptz,
  source          text NOT NULL DEFAULT 'MANUAL' CHECK (source IN ('MANUAL', 'SELF', 'LEAVE')),
  distance_m      integer,
  note            text CHECK (note IS NULL OR length(note) <= 200),
  marked_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  PRIMARY KEY (staff_id, date)
);
CREATE INDEX staff_attendance_day_idx ON staff_attendance (organization_id, date);

CREATE TABLE leave_type (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  code            text NOT NULL CHECK (length(code) BETWEEN 1 AND 10),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  paid            boolean NOT NULL DEFAULT true,
  annual_days     numeric(5, 1) NOT NULL DEFAULT 0 CHECK (annual_days BETWEEN 0 AND 365),
  active          boolean NOT NULL DEFAULT true,
  sort_order      integer NOT NULL DEFAULT 0,
  UNIQUE (organization_id, code)
);

CREATE TABLE leave_adjustment (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  leave_type_id   uuid NOT NULL REFERENCES leave_type (id) ON DELETE CASCADE,
  leave_year      integer NOT NULL,                       -- calendar year the leave year starts in
  days            numeric(5, 1) NOT NULL CHECK (days <> 0 AND days BETWEEN -365 AND 365),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE staff_leave (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  leave_type_id   uuid NOT NULL REFERENCES leave_type (id) ON DELETE RESTRICT,
  leave_year      integer NOT NULL,
  from_date       date NOT NULL,
  to_date         date NOT NULL,
  half_day        boolean NOT NULL DEFAULT false,
  days            numeric(5, 1) NOT NULL CHECK (days > 0),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 300),
  status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  applied_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_at      timestamptz,
  decision_note   text CHECK (decision_note IS NULL OR length(decision_note) <= 200),
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK (to_date >= from_date AND (NOT half_day OR from_date = to_date))
);
CREATE INDEX staff_leave_staff_idx ON staff_leave (staff_id, from_date);
CREATE INDEX staff_leave_status_idx ON staff_leave (organization_id, status);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['hr_settings', 'hr_holiday', 'staff', 'staff_qualification', 'staff_document', 'staff_check',
                           'staff_attendance', 'leave_type', 'leave_adjustment', 'staff_leave'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Standard and Global include staff & HR; Lite buys it as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('STAFF_HR', 'Staff & HR', 'Staff records, documents, verifications, attendance, leave and payroll inputs',
   ARRAY['directory', 'staff_documents', 'staff_attendance', 'staff_leave', 'self_checkin', 'verifications', 'leave_substitutions', 'payroll_inputs']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'STAFF_HR',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["directory", "staff_documents", "staff_attendance", "staff_leave", "self_checkin", "verifications", "leave_substitutions", "payroll_inputs"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'STAFF_HR', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['directory', 'staff_documents', 'staff_attendance', 'staff_leave', 'self_checkin', 'verifications', 'leave_substitutions', 'payroll_inputs'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
