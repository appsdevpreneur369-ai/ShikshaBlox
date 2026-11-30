-- M22 Payroll & accounting export (small + medium depth): pay components, salary structures with
-- history, bank and statutory identifiers, monthly pay runs built from the M05 register with
-- separate preparation and approval, payslips, PF / ESI / professional tax / TDS settings the school
-- must confirm, annual tax statement data, bank, statutory and journal exports. Money is whole paise.

CREATE TABLE payroll_settings (
  organization_id     uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  lop_basis           text NOT NULL DEFAULT 'CALENDAR' CHECK (lop_basis IN ('CALENDAR', 'WORKING', 'FIXED_30')),
  pf_enabled          boolean NOT NULL DEFAULT false,
  pf_employee_pct     numeric(5, 2) NOT NULL DEFAULT 12.00 CHECK (pf_employee_pct BETWEEN 0 AND 30),
  pf_employer_pct     numeric(5, 2) NOT NULL DEFAULT 12.00 CHECK (pf_employer_pct BETWEEN 0 AND 30),
  pf_pension_pct      numeric(5, 2) NOT NULL DEFAULT 8.33 CHECK (pf_pension_pct BETWEEN 0 AND 30),
  pf_wage_ceiling     bigint NOT NULL DEFAULT 1500000 CHECK (pf_wage_ceiling > 0),
  pf_limit_to_ceiling boolean NOT NULL DEFAULT true,
  esi_enabled         boolean NOT NULL DEFAULT false,
  esi_employee_pct    numeric(5, 2) NOT NULL DEFAULT 0.75 CHECK (esi_employee_pct BETWEEN 0 AND 10),
  esi_employer_pct    numeric(5, 2) NOT NULL DEFAULT 3.25 CHECK (esi_employer_pct BETWEEN 0 AND 10),
  esi_wage_limit      bigint NOT NULL DEFAULT 2100000 CHECK (esi_wage_limit > 0),
  pt_enabled          boolean NOT NULL DEFAULT false,
  pt_slabs            jsonb NOT NULL DEFAULT '[]'::jsonb,
  tax_standard_deduction bigint NOT NULL DEFAULT 7500000 CHECK (tax_standard_deduction >= 0),
  tax_rebate_limit    bigint NOT NULL DEFAULT 120000000 CHECK (tax_rebate_limit >= 0),
  tax_rebate_max      bigint NOT NULL DEFAULT 6000000 CHECK (tax_rebate_max >= 0),
  tax_cess_pct        numeric(5, 2) NOT NULL DEFAULT 4.00 CHECK (tax_cess_pct BETWEEN 0 AND 20),
  tax_slabs           jsonb NOT NULL,
  employer_pan        text CHECK (employer_pan IS NULL OR length(employer_pan) <= 10),
  employer_tan        text CHECK (employer_tan IS NULL OR length(employer_tan) <= 10),
  pf_code             text CHECK (pf_code IS NULL OR length(pf_code) <= 30),
  esi_code            text CHECK (esi_code IS NULL OR length(esi_code) <= 30),
  confirmed_by        uuid REFERENCES app_user (id) ON DELETE SET NULL,
  confirmed_at        timestamptz,                    -- null until the school confirms the rates
  updated_at          timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE pay_component (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  code            text NOT NULL CHECK (length(code) BETWEEN 1 AND 12),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  kind            text NOT NULL CHECK (kind IN ('EARNING', 'DEDUCTION')),
  pf_wage         boolean NOT NULL DEFAULT false,
  esi_wage        boolean NOT NULL DEFAULT false,
  taxable         boolean NOT NULL DEFAULT true,
  active          boolean NOT NULL DEFAULT true,
  sort_order      integer NOT NULL DEFAULT 0,
  UNIQUE (organization_id, code)
);

-- A salary structure applies from the first day of a month until a later one replaces it.
CREATE TABLE staff_salary (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  effective_from  date NOT NULL CHECK (extract(day FROM effective_from) = 1),
  monthly_tds     bigint NOT NULL DEFAULT 0 CHECK (monthly_tds >= 0),
  pf              boolean NOT NULL DEFAULT false,
  esi             boolean NOT NULL DEFAULT false,
  pt              boolean NOT NULL DEFAULT false,
  note            text CHECK (note IS NULL OR length(note) <= 200),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (staff_id, effective_from)
);

CREATE TABLE staff_salary_line (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  salary_id       uuid NOT NULL REFERENCES staff_salary (id) ON DELETE CASCADE,
  component_id    uuid NOT NULL REFERENCES pay_component (id) ON DELETE RESTRICT,
  amount          bigint NOT NULL CHECK (amount > 0),
  PRIMARY KEY (salary_id, component_id)
);

CREATE TABLE staff_pay_profile (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  staff_id        uuid PRIMARY KEY REFERENCES staff (id) ON DELETE CASCADE,
  pan             text CHECK (pan IS NULL OR length(pan) <= 10),
  uan             text CHECK (uan IS NULL OR length(uan) <= 20),
  esi_number      text CHECK (esi_number IS NULL OR length(esi_number) <= 20),
  bank_name       text CHECK (bank_name IS NULL OR length(bank_name) <= 80),
  ifsc            text CHECK (ifsc IS NULL OR length(ifsc) <= 11),
  account_number  text CHECK (account_number IS NULL OR length(account_number) <= 24),
  bank_changed_at timestamptz,                        -- shown if it happens after a month is approved
  updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE payroll_run (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  month           date NOT NULL CHECK (extract(day FROM month) = 1),
  status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'PAID')),
  lop_basis       text NOT NULL,
  notices         jsonb NOT NULL DEFAULT '[]'::jsonb,      -- things the preparer should look at
  calculated_by   uuid REFERENCES app_user (id) ON DELETE SET NULL,
  calculated_at   timestamptz NOT NULL DEFAULT now(),
  approved_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  approved_at     timestamptz,
  paid_on         date,
  payment_ref     text CHECK (payment_ref IS NULL OR length(payment_ref) <= 80),
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, month),
  CHECK ((status = 'PAID') = (paid_on IS NOT NULL))
);

CREATE TABLE payslip (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  run_id          uuid NOT NULL REFERENCES payroll_run (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE RESTRICT,
  employee_code   text NOT NULL,
  staff_name      text NOT NULL,
  designation     text,
  basis_days      numeric(4, 1) NOT NULL,
  unpaid_days     numeric(4, 1) NOT NULL,
  unmarked_days   integer NOT NULL DEFAULT 0,
  earnings        bigint NOT NULL CHECK (earnings >= 0),
  deductions      bigint NOT NULL CHECK (deductions >= 0),
  net             bigint NOT NULL,                    -- a negative net blocks approval
  taxable         bigint NOT NULL DEFAULT 0,
  pf_wage         bigint NOT NULL DEFAULT 0,
  pension_wage    bigint NOT NULL DEFAULT 0,
  pf_employee     bigint NOT NULL DEFAULT 0,
  pf_pension      bigint NOT NULL DEFAULT 0,
  pf_employer     bigint NOT NULL DEFAULT 0,          -- employer provident fund share, pension excluded
  esi_wage        bigint NOT NULL DEFAULT 0,
  esi_employee    bigint NOT NULL DEFAULT 0,
  esi_employer    bigint NOT NULL DEFAULT 0,
  professional_tax bigint NOT NULL DEFAULT 0,
  tds             bigint NOT NULL DEFAULT 0,
  lines           jsonb NOT NULL,                     -- what was earned and deducted, as printed
  warnings        jsonb NOT NULL DEFAULT '[]'::jsonb,
  UNIQUE (run_id, staff_id)
);
CREATE INDEX payslip_staff_idx ON payslip (staff_id);

-- One-off changes for a month; they survive recalculation.
CREATE TABLE payroll_adjustment (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  run_id          uuid NOT NULL REFERENCES payroll_run (id) ON DELETE CASCADE,
  staff_id        uuid NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
  kind            text NOT NULL CHECK (kind IN ('EARNING', 'DEDUCTION', 'UNPAID_DAYS', 'TDS', 'EXCLUDE')),
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
  amount          bigint NOT NULL DEFAULT 0 CHECK (amount >= 0),
  days            numeric(4, 1) CHECK (days IS NULL OR days BETWEEN 0 AND 31),
  taxable         boolean NOT NULL DEFAULT true,
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX payroll_adjustment_run_idx ON payroll_adjustment (run_id, staff_id);
CREATE UNIQUE INDEX payroll_adjustment_single_uq ON payroll_adjustment (run_id, staff_id, kind)
  WHERE kind IN ('UNPAID_DAYS', 'TDS', 'EXCLUDE');

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['payroll_settings', 'pay_component', 'staff_salary', 'staff_salary_line',
                           'staff_pay_profile', 'payroll_run', 'payslip', 'payroll_adjustment'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Payslips of an approved or paid month cannot be added, changed or removed by the application,
-- and such a month cannot be deleted. It has to be reopened first.
CREATE FUNCTION payslip_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE run uuid;
BEGIN
  IF TG_OP = 'INSERT' THEN
    run := NEW.run_id;
  ELSE
    run := OLD.run_id;
  END IF;
  IF NOT sb_is_system()
     AND EXISTS (SELECT 1 FROM payroll_run r WHERE r.id = run AND r.status <> 'DRAFT') THEN
    RAISE EXCEPTION 'payslips of an approved month cannot be changed';
  END IF;
  IF TG_OP = 'DELETE' THEN
    RETURN OLD;
  END IF;
  RETURN NEW;
END
$$;
CREATE TRIGGER payslip_frozen BEFORE INSERT OR UPDATE OR DELETE ON payslip
  FOR EACH ROW EXECUTE FUNCTION payslip_frozen();

CREATE FUNCTION payroll_run_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NOT sb_is_system() AND OLD.status <> 'DRAFT' THEN
    RAISE EXCEPTION 'an approved month cannot be deleted';
  END IF;
  RETURN OLD;
END
$$;
CREATE TRIGGER payroll_run_keep BEFORE DELETE ON payroll_run FOR EACH ROW EXECUTE FUNCTION payroll_run_keep();

-- Standard and Global include payroll; Lite buys it as an add-on (docs spec §5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('PAYROLL', 'Payroll', 'Salary structures, monthly pay runs with approval, payslips, statutory deductions and accounting exports',
   ARRAY['salary_structures', 'payroll_runs', 'payslips', 'statutory_deductions', 'tax_statement', 'bank_advice', 'payroll_journal']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'PAYROLL',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["salary_structures", "payroll_runs", "payslips", "statutory_deductions", "tax_statement", "bank_advice", "payroll_journal"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'PAYROLL', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['salary_structures', 'payroll_runs', 'payslips', 'statutory_deductions', 'tax_statement', 'bank_advice', 'payroll_journal'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
