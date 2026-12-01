-- M36 After-school programmes and day-care.

CREATE TABLE care_program (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  kind            text NOT NULL CHECK (kind IN ('ACTIVITY', 'DAYCARE')),
  description     text CHECK (description IS NULL OR length(description) <= 500),
  provider        text CHECK (provider IS NULL OR length(provider) <= 120),
  term            text CHECK (term IS NULL OR length(term) <= 40),
  meets           text CHECK (meets IS NULL OR length(meets) <= 120),
  venue           text CHECK (venue IS NULL OR length(venue) <= 80),
  capacity        integer NOT NULL CHECK (capacity BETWEEN 1 AND 500),
  grades          text CHECK (grades IS NULL OR length(grades) <= 300),
  booking_opens   date NOT NULL,
  booking_closes  date NOT NULL,
  allocation      text NOT NULL CHECK (allocation IN ('FIRST_COME', 'LOTTERY')),
  drawn_at        timestamptz,
  fee_paise       bigint NOT NULL DEFAULT 0 CHECK (fee_paise >= 0),
  fee_basis       text NOT NULL CHECK (fee_basis IN ('TERM', 'MONTH', 'HOUR')),
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name),
  CHECK (booking_closes >= booking_opens)
);

CREATE TABLE care_booking (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  program_id      uuid NOT NULL REFERENCES care_program (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  status          text NOT NULL CHECK (status IN ('REQUESTED', 'BOOKED', 'WAITING')),
  position        integer,
  by_family       boolean NOT NULL DEFAULT false,
  requested_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY (program_id, student_id)
);
CREATE INDEX care_booking_student_idx ON care_booking (student_id);

CREATE TABLE care_visit (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  program_id      uuid NOT NULL REFERENCES care_program (id) ON DELETE RESTRICT,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  day             date NOT NULL,
  arrived         time NOT NULL,
  left_at         time,
  collected_by    text CHECK (collected_by IS NULL OR length(collected_by) <= 120),
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  PRIMARY KEY (program_id, student_id, day),
  CHECK (left_at IS NULL OR left_at >= arrived)
);

-- One charge for a student, programme and period.
CREATE TABLE care_charge (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  program_id      uuid NOT NULL REFERENCES care_program (id) ON DELETE RESTRICT,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  period          text NOT NULL CHECK (length(period) BETWEEN 1 AND 40),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  billed_at       timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (program_id, student_id, period)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['care_program', 'care_booking', 'care_visit', 'care_charge'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('AFTERCARE', 'After-school & day-care', 'Programmes, booking windows, waiting lists, check-in and collection, charges',
   ARRAY['care_programs', 'care_booking', 'care_attendance', 'care_billing']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'AFTERCARE', 'depth', 'ADVANCED',
         'features', '["care_programs", "care_booking", "care_attendance", "care_billing"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'AFTERCARE', en.plan_code, 'ADVANCED',
       ARRAY['care_programs', 'care_booking', 'care_attendance', 'care_billing'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
