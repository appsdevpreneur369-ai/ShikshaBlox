-- M06 Fees & finance (small + medium depth): fee heads and per-class plans with instalments, student
-- fee charges, counter collection with numbered receipts, UPI payment link, dues and reminders;
-- late fees, concessions with approval, refunds with approval, cashier closing and accounting export
-- on Standard / Global. All money is whole paise. Receipts are cancelled, never deleted.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT'));

CREATE TABLE fee_settings (
  organization_id     uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  receipt_prefix      text NOT NULL DEFAULT 'FR-' CHECK (length(receipt_prefix) <= 12),
  next_receipt_no     integer NOT NULL DEFAULT 1 CHECK (next_receipt_no > 0),
  next_credit_no      integer NOT NULL DEFAULT 1 CHECK (next_credit_no > 0),
  upi_id              text CHECK (upi_id IS NULL OR length(upi_id) <= 120),
  upi_payee           text CHECK (upi_payee IS NULL OR length(upi_payee) <= 60),
  receipt_note        text CHECK (receipt_note IS NULL OR length(receipt_note) <= 300),
  grace_days          integer NOT NULL DEFAULT 0 CHECK (grace_days BETWEEN 0 AND 90),
  late_fee_type       text NOT NULL DEFAULT 'NONE' CHECK (late_fee_type IN ('NONE', 'FLAT', 'PER_DAY')),
  late_fee_paise      bigint NOT NULL DEFAULT 0 CHECK (late_fee_paise >= 0),
  late_fee_cap_paise  bigint NOT NULL DEFAULT 0 CHECK (late_fee_cap_paise >= 0),   -- 0 = no cap
  updated_at          timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE fee_head (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  active          boolean NOT NULL DEFAULT true,
  sort_order      integer NOT NULL DEFAULT 0,
  UNIQUE (organization_id, name)
);

CREATE TABLE fee_plan (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  academic_year   text NOT NULL,
  grade           text NOT NULL CHECK (length(grade) BETWEEN 1 AND 40),
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  UNIQUE (organization_id, academic_year, grade, name)
);

CREATE TABLE fee_plan_item (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  plan_id         uuid NOT NULL REFERENCES fee_plan (id) ON DELETE CASCADE,
  head_id         uuid NOT NULL REFERENCES fee_head (id) ON DELETE RESTRICT,
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
  due_date        date NOT NULL,
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  optional        boolean NOT NULL DEFAULT false     -- e.g. transport: added per student
);
CREATE INDEX fee_plan_item_plan_idx ON fee_plan_item (plan_id);

-- What a student owes. balance = amount - concession - paid, never negative (enforced here).
CREATE TABLE fee_charge (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id       uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  academic_year    text NOT NULL,
  head_id          uuid NOT NULL REFERENCES fee_head (id) ON DELETE RESTRICT,
  plan_item_id     uuid REFERENCES fee_plan_item (id) ON DELETE SET NULL,
  late_of          uuid REFERENCES fee_charge (id) ON DELETE CASCADE,
  kind             text NOT NULL DEFAULT 'PLAN' CHECK (kind IN ('PLAN', 'ADHOC', 'LATE')),
  label            text NOT NULL CHECK (length(label) BETWEEN 1 AND 120),
  due_date         date NOT NULL,
  amount_paise     bigint NOT NULL CHECK (amount_paise > 0),
  concession_paise bigint NOT NULL DEFAULT 0 CHECK (concession_paise >= 0),
  paid_paise       bigint NOT NULL DEFAULT 0 CHECK (paid_paise >= 0),
  cancelled        boolean NOT NULL DEFAULT false,
  cancel_reason    text CHECK (cancel_reason IS NULL OR length(cancel_reason) <= 200),
  source_payment_id uuid,                -- the payment that raised this late fee
  created_at       timestamptz NOT NULL DEFAULT now(),
  CHECK (concession_paise + paid_paise <= amount_paise)
);
CREATE UNIQUE INDEX fee_charge_item_uq ON fee_charge (student_id, plan_item_id) WHERE plan_item_id IS NOT NULL AND NOT cancelled;
CREATE UNIQUE INDEX fee_charge_late_uq ON fee_charge (late_of) WHERE late_of IS NOT NULL AND NOT cancelled;
CREATE INDEX fee_charge_student_idx ON fee_charge (student_id, due_date);
CREATE INDEX fee_charge_due_idx ON fee_charge (organization_id, academic_year, due_date) WHERE NOT cancelled;

CREATE TABLE fee_payment (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  receipt_no      text NOT NULL,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE RESTRICT,
  academic_year   text NOT NULL,
  paid_on         date NOT NULL,
  mode            text NOT NULL CHECK (mode IN ('CASH', 'UPI', 'CHEQUE', 'BANK', 'CARD')),
  reference       text CHECK (reference IS NULL OR length(reference) <= 80),
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  note            text CHECK (note IS NULL OR length(note) <= 200),
  collected_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  status          text NOT NULL DEFAULT 'VALID' CHECK (status IN ('VALID', 'CANCELLED')),
  cancel_reason   text CHECK (cancel_reason IS NULL OR length(cancel_reason) <= 200),
  cancelled_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  cancelled_at    timestamptz,
  request_id      uuid NOT NULL,       -- a repeated submit returns the same receipt
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, receipt_no),
  UNIQUE (organization_id, request_id)
);
CREATE INDEX fee_payment_day_idx ON fee_payment (organization_id, paid_on);
CREATE INDEX fee_payment_student_idx ON fee_payment (student_id);

CREATE TABLE fee_allocation (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  payment_id      uuid NOT NULL REFERENCES fee_payment (id) ON DELETE CASCADE,
  charge_id       uuid NOT NULL REFERENCES fee_charge (id) ON DELETE RESTRICT,
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  refunded_paise  bigint NOT NULL DEFAULT 0 CHECK (refunded_paise >= 0 AND refunded_paise <= amount_paise),
  PRIMARY KEY (payment_id, charge_id)
);

CREATE TABLE fee_concession (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  academic_year   text NOT NULL,
  head_id         uuid REFERENCES fee_head (id) ON DELETE CASCADE,   -- null = every head
  kind            text NOT NULL CHECK (kind IN ('SIBLING', 'STAFF', 'SCHOLARSHIP', 'OTHER')),
  percent         integer CHECK (percent IS NULL OR percent BETWEEN 1 AND 100),
  amount_paise    bigint CHECK (amount_paise IS NULL OR amount_paise > 0),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),
  status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REVOKED')),
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_at      timestamptz,
  created_at      timestamptz NOT NULL DEFAULT now(),
  CHECK ((percent IS NULL) <> (amount_paise IS NULL))
);
CREATE INDEX fee_concession_student_idx ON fee_concession (student_id);

CREATE TABLE fee_refund (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  payment_id      uuid NOT NULL REFERENCES fee_payment (id) ON DELETE RESTRICT,
  amount_paise    bigint NOT NULL CHECK (amount_paise > 0),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),
  status          text NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'PAID')),
  credit_note_no  text,
  mode            text CHECK (mode IS NULL OR mode IN ('CASH', 'UPI', 'CHEQUE', 'BANK', 'CARD')),
  reference       text CHECK (reference IS NULL OR length(reference) <= 80),
  paid_on         date,
  paid_by         uuid REFERENCES app_user (id) ON DELETE SET NULL,
  requested_by    uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  decided_at      timestamptz,
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX fee_refund_payment_idx ON fee_refund (payment_id);

CREATE TABLE fee_closing (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  cashier_id      uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  closing_date    date NOT NULL,
  expected_paise  bigint NOT NULL,
  counted_paise   bigint NOT NULL CHECK (counted_paise >= 0),
  note            text CHECK (note IS NULL OR length(note) <= 300),
  closed_at       timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, cashier_id, closing_date)
);

CREATE TABLE fee_reminder (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  sent_at         timestamptz NOT NULL DEFAULT now(),
  amount_paise    bigint NOT NULL,
  PRIMARY KEY (student_id, sent_at)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['fee_settings', 'fee_head', 'fee_plan', 'fee_plan_item', 'fee_charge', 'fee_payment',
                           'fee_allocation', 'fee_concession', 'fee_refund', 'fee_closing', 'fee_reminder'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Receipts are financial records: the application can cancel them but never delete them.
REVOKE DELETE ON fee_payment, fee_allocation, fee_refund FROM PUBLIC;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sb_app') THEN
    REVOKE DELETE ON fee_payment, fee_allocation, fee_refund FROM sb_app;
  END IF;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('FEES', 'Fees & finance', 'Fee plans, collection with receipts, UPI link, dues and reminders, concessions, refunds and exports',
   ARRAY['fee_plans', 'collection', 'dues_reminders', 'upi_link', 'late_fees', 'concessions', 'refunds', 'cashier_closing', 'accounting_export']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'FEES',
         'depth', CASE p.code WHEN 'LITE' THEN 'LITE' WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', CASE p.code WHEN 'LITE' THEN '["fee_plans", "collection", "dues_reminders", "upi_link"]'::jsonb
                     ELSE '["fee_plans", "collection", "dues_reminders", "upi_link", "late_fees", "concessions", "refunds", "cashier_closing", "accounting_export"]'::jsonb END,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('LITE', 'STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'FEES', en.plan_code,
       CASE en.plan_code WHEN 'LITE' THEN 'LITE' WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       CASE en.plan_code WHEN 'LITE' THEN ARRAY['fee_plans', 'collection', 'dues_reminders', 'upi_link']
            ELSE ARRAY['fee_plans', 'collection', 'dues_reminders', 'upi_link', 'late_fees', 'concessions', 'refunds', 'cashier_closing', 'accounting_export'] END,
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('LITE', 'STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
