-- M14 Transport & fleet: vehicles and crew with compliance expiry dates, routes and stops, one
-- active seat per student with a capacity check, trips run from the attendant's phone where every
-- child on the roster is accounted for, parent alerts, a tracking link shown only while a trip runs,
-- and route fees raised into M06. Live GPS and RFID hardware are not connected.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER',
                  'TRANSPORT_MANAGER', 'TRANSPORT_STAFF'));

CREATE TABLE transport_settings (
  organization_id uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  boarding_alerts boolean NOT NULL DEFAULT false,
  one_way_percent integer NOT NULL DEFAULT 60 CHECK (one_way_percent BETWEEN 0 AND 100),
  updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE transport_vehicle (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  registration    text NOT NULL CHECK (length(registration) BETWEEN 3 AND 20),
  name            text CHECK (name IS NULL OR length(name) <= 60),
  kind            text NOT NULL DEFAULT 'BUS' CHECK (kind IN ('BUS', 'MINIBUS', 'VAN', 'CAR', 'OTHER')),
  capacity        integer NOT NULL CHECK (capacity BETWEEN 1 AND 120),
  contractor      text CHECK (contractor IS NULL OR length(contractor) <= 120),
  fitness_until   date,
  permit_until    date,
  insurance_until date,
  pollution_until date,
  tax_until       date,
  tracking_url    text CHECK (tracking_url IS NULL OR (tracking_url LIKE 'https://%' AND length(tracking_url) <= 300)),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, registration)
);

CREATE TABLE transport_crew (
  id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id      uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  kind                 text NOT NULL CHECK (kind IN ('DRIVER', 'ATTENDANT')),
  name                 text NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  phone                text NOT NULL CHECK (length(phone) BETWEEN 8 AND 20),
  user_id              uuid REFERENCES app_user (id) ON DELETE SET NULL,     -- to run trips on a phone
  licence_no           text CHECK (licence_no IS NULL OR length(licence_no) <= 30),
  licence_until        date,
  police_checked_until date,
  active               boolean NOT NULL DEFAULT true
);

CREATE TABLE transport_route (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  code            text NOT NULL CHECK (length(code) BETWEEN 1 AND 12),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  vehicle_id      uuid REFERENCES transport_vehicle (id) ON DELETE SET NULL,
  driver_id       uuid REFERENCES transport_crew (id) ON DELETE SET NULL,
  attendant_id    uuid REFERENCES transport_crew (id) ON DELETE SET NULL,
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, code)
);

CREATE TABLE transport_stop (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  route_id        uuid NOT NULL REFERENCES transport_route (id) ON DELETE CASCADE,
  position        integer NOT NULL CHECK (position BETWEEN 1 AND 200),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 100),
  pickup_time     time,
  drop_time       time,
  fee_paise       bigint NOT NULL DEFAULT 0 CHECK (fee_paise >= 0),     -- per billing period, both ways
  UNIQUE (route_id, name)
);

CREATE TABLE transport_allocation (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  route_id        uuid NOT NULL REFERENCES transport_route (id) ON DELETE CASCADE,
  stop_id         uuid NOT NULL REFERENCES transport_stop (id) ON DELETE RESTRICT,
  direction       text NOT NULL DEFAULT 'BOTH' CHECK (direction IN ('BOTH', 'PICKUP', 'DROP')),
  starts_on       date NOT NULL,
  ends_on         date,
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK (ends_on IS NULL OR ends_on >= starts_on)
);
CREATE UNIQUE INDEX transport_allocation_open_uq ON transport_allocation (student_id) WHERE ends_on IS NULL;
CREATE INDEX transport_allocation_route_idx ON transport_allocation (route_id);

CREATE TABLE transport_trip (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  route_id        uuid NOT NULL REFERENCES transport_route (id) ON DELETE CASCADE,
  date            date NOT NULL,
  direction       text NOT NULL CHECK (direction IN ('PICKUP', 'DROP')),
  vehicle         text,                                   -- registration used, kept for the record
  status          text NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'ENDED')),
  started_at      timestamptz NOT NULL DEFAULT now(),
  started_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  override_reason text CHECK (override_reason IS NULL OR length(override_reason) <= 200),
  delay_minutes   integer CHECK (delay_minutes BETWEEN 1 AND 240),
  delay_at        timestamptz,
  ended_at        timestamptz,
  ended_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  checked_empty   boolean NOT NULL DEFAULT false,
  UNIQUE (route_id, date, direction),
  CHECK (status = 'RUNNING' OR (ended_at IS NOT NULL AND checked_empty))
);
CREATE INDEX transport_trip_date_idx ON transport_trip (organization_id, date);

-- One line per child on a trip: expected when it starts, then boarded, got off, or not travelling.
CREATE TABLE transport_rider (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  trip_id         uuid NOT NULL REFERENCES transport_trip (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  stop_name       text,
  position        integer NOT NULL DEFAULT 999,
  extra           boolean NOT NULL DEFAULT false,         -- not on this route's list
  state           text NOT NULL DEFAULT 'EXPECTED' CHECK (state IN ('EXPECTED', 'BOARDED', 'ALIGHTED', 'ABSENT')),
  boarded_at      timestamptz,
  alighted_at     timestamptz,
  marked_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  alerted_state   text,                                   -- last state parents were told about
  PRIMARY KEY (trip_id, student_id)
);
CREATE INDEX transport_rider_student_idx ON transport_rider (student_id);

CREATE TABLE transport_charge (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  period          text NOT NULL CHECK (length(period) BETWEEN 1 AND 40),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (student_id, period)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['transport_settings', 'transport_vehicle', 'transport_crew', 'transport_route', 'transport_stop',
                           'transport_allocation', 'transport_trip', 'transport_rider', 'transport_charge'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Standard and Global include transport; Lite buys it as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('TRANSPORT', 'Transport', 'Vehicles and compliance, routes and stops, seats, boarding on a phone, parent alerts and route fees',
   ARRAY['routes', 'seat_allocation', 'vehicle_compliance', 'boarding', 'boarding_alerts', 'tracking_link', 'route_billing']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'TRANSPORT',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["routes", "seat_allocation", "vehicle_compliance", "boarding", "boarding_alerts", "tracking_link", "route_billing"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'TRANSPORT', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['routes', 'seat_allocation', 'vehicle_compliance', 'boarding', 'boarding_alerts', 'tracking_link', 'route_billing'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
