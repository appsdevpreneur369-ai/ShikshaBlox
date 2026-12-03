-- Platform billing: our own details as the seller, each school's billing details, subscriptions
-- (plan, start and end date, price agreed) and GST tax invoices with payments received.
-- Only the platform (system context) writes these; a school reads its own rows.

-- ---------------------------------------------------------------------------------------------
-- Seller (ShikshaBlox / Aurora Blossom): one row, filled in from the platform billing settings.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE billing_seller (
  id              smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  legal_name      text CHECK (legal_name IS NULL OR length(legal_name) BETWEEN 2 AND 200),
  trade_name      text CHECK (trade_name IS NULL OR length(trade_name) <= 200),
  gstin           text CHECK (gstin IS NULL OR gstin ~ '^[0-9]{2}[A-Z0-9]{13}$'),
  pan             text CHECK (pan IS NULL OR pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
  state_code      text CHECK (state_code IS NULL OR state_code ~ '^[0-9]{2}$'),
  address         text CHECK (address IS NULL OR length(address) <= 500),
  email           text CHECK (email IS NULL OR length(email) <= 200),
  phone           text CHECK (phone IS NULL OR length(phone) <= 30),
  sac_code        text CHECK (sac_code IS NULL OR sac_code ~ '^[0-9]{4,8}$'),
  gst_rate_bp     integer NOT NULL DEFAULT 1800 CHECK (gst_rate_bp BETWEEN 0 AND 2800),
  invoice_prefix  text NOT NULL DEFAULT 'SB' CHECK (invoice_prefix ~ '^[A-Z0-9]{1,5}$'),
  payment_terms   text CHECK (payment_terms IS NULL OR length(payment_terms) <= 500),
  bank_details    text CHECK (bank_details IS NULL OR length(bank_details) <= 500),
  updated_at      timestamptz NOT NULL DEFAULT now()
);
INSERT INTO billing_seller (id) VALUES (1);

-- ---------------------------------------------------------------------------------------------
-- A school's billing details (who the invoice is made out to).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE school_billing_account (
  organization_id uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  legal_name      text NOT NULL CHECK (length(legal_name) BETWEEN 2 AND 200),
  address         text NOT NULL CHECK (length(address) BETWEEN 5 AND 500),
  state_code      text NOT NULL CHECK (state_code ~ '^[0-9]{2}$'),
  pincode         text CHECK (pincode IS NULL OR pincode ~ '^[0-9]{6}$'),
  gstin           text CHECK (gstin IS NULL OR gstin ~ '^[0-9]{2}[A-Z0-9]{13}$'),
  contact_name    text NOT NULL CHECK (length(contact_name) BETWEEN 2 AND 120),
  contact_email   text CHECK (contact_email IS NULL OR length(contact_email) <= 200),
  contact_phone   text CHECK (contact_phone IS NULL OR length(contact_phone) <= 30),
  notes           text CHECK (notes IS NULL OR length(notes) <= 1000),
  created_at      timestamptz NOT NULL DEFAULT now(),
  updated_at      timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------------------------------
-- Subscriptions: a plan for a term. Terms of one school never overlap (checked by the service
-- under an advisory lock). price_paise is per billing cycle, excluding GST.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE subscription (
  id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id     uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  plan_code           text NOT NULL REFERENCES plan (code),
  billing_cycle       text NOT NULL CHECK (billing_cycle IN ('YEARLY', 'MONTHLY')),
  starts_on           date NOT NULL,
  ends_on             date NOT NULL,
  list_price_paise    bigint NOT NULL CHECK (list_price_paise >= 0),
  price_paise         bigint NOT NULL CHECK (price_paise >= 0),
  onboarding_fee_paise bigint NOT NULL DEFAULT 0 CHECK (onboarding_fee_paise >= 0),
  discount_note       text CHECK (discount_note IS NULL OR length(discount_note) <= 200),
  notes               text CHECK (notes IS NULL OR length(notes) <= 1000),
  status              text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED')),
  cancel_reason       text CHECK (cancel_reason IS NULL OR length(cancel_reason) <= 300),
  cancelled_at        timestamptz,
  created_by          uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at          timestamptz NOT NULL DEFAULT now(),
  CHECK (ends_on >= starts_on),
  CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);
CREATE INDEX subscription_org_idx ON subscription (organization_id, starts_on);

-- ---------------------------------------------------------------------------------------------
-- Tax invoices. Numbers run without gaps per financial year (April-March). An issued invoice is
-- never changed or deleted; it can only be marked cancelled, with a reason.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE tax_invoice_counter (
  financial_year  text PRIMARY KEY CHECK (financial_year ~ '^[0-9]{4}-[0-9]{2}$'),
  last_seq        integer NOT NULL CHECK (last_seq >= 0)
);

CREATE TABLE tax_invoice (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE RESTRICT,
  subscription_id  uuid REFERENCES subscription (id) ON DELETE RESTRICT,
  invoice_no       text NOT NULL UNIQUE CHECK (length(invoice_no) <= 16),
  financial_year   text NOT NULL,
  seq              integer NOT NULL CHECK (seq > 0),
  issued_on        date NOT NULL,
  due_on           date,
  seller           jsonb NOT NULL,
  buyer            jsonb NOT NULL,
  place_of_supply  text NOT NULL CHECK (place_of_supply ~ '^[0-9]{2}$'),
  intra_state      boolean NOT NULL,
  gst_rate_bp      integer NOT NULL CHECK (gst_rate_bp BETWEEN 0 AND 2800),
  taxable_paise    bigint NOT NULL CHECK (taxable_paise > 0),
  cgst_paise       bigint NOT NULL CHECK (cgst_paise >= 0),
  sgst_paise       bigint NOT NULL CHECK (sgst_paise >= 0),
  igst_paise       bigint NOT NULL CHECK (igst_paise >= 0),
  total_paise      bigint NOT NULL,
  notes            text CHECK (notes IS NULL OR length(notes) <= 500),
  status           text NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED', 'CANCELLED')),
  cancel_reason    text CHECK (cancel_reason IS NULL OR length(cancel_reason) <= 300),
  cancelled_at     timestamptz,
  request_id       uuid NOT NULL UNIQUE, -- the same click twice issues one invoice
  created_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at       timestamptz NOT NULL DEFAULT now(),
  UNIQUE (financial_year, seq),
  CHECK (total_paise = taxable_paise + cgst_paise + sgst_paise + igst_paise),
  CHECK (intra_state OR (cgst_paise = 0 AND sgst_paise = 0)),
  CHECK (NOT intra_state OR igst_paise = 0),
  CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);
CREATE INDEX tax_invoice_org_idx ON tax_invoice (organization_id, issued_on DESC);

CREATE TABLE tax_invoice_line (
  invoice_id       uuid NOT NULL REFERENCES tax_invoice (id) ON DELETE RESTRICT,
  line_no          smallint NOT NULL CHECK (line_no BETWEEN 1 AND 20),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE RESTRICT,
  description      text NOT NULL CHECK (length(description) BETWEEN 2 AND 300),
  sac_code         text NOT NULL CHECK (sac_code ~ '^[0-9]{4,8}$'),
  period_from      date,
  period_to        date,
  taxable_paise    bigint NOT NULL CHECK (taxable_paise > 0),
  plan_period      boolean NOT NULL DEFAULT false, -- this line bills a period of the subscription
  PRIMARY KEY (invoice_id, line_no),
  CHECK (period_to IS NULL OR period_from IS NULL OR period_to >= period_from)
);

CREATE TABLE billing_payment (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES organization (id) ON DELETE RESTRICT,
  invoice_id       uuid NOT NULL REFERENCES tax_invoice (id) ON DELETE RESTRICT,
  received_on      date NOT NULL,
  amount_paise     bigint NOT NULL CHECK (amount_paise > 0),
  method           text NOT NULL CHECK (method IN ('UPI', 'BANK_TRANSFER', 'CHEQUE', 'CASH', 'CARD', 'OTHER')),
  reference        text CHECK (reference IS NULL OR length(reference) <= 100),
  tds_paise        bigint NOT NULL DEFAULT 0 CHECK (tds_paise >= 0),
  status           text NOT NULL DEFAULT 'RECEIVED' CHECK (status IN ('RECEIVED', 'VOID')),
  void_reason      text CHECK (void_reason IS NULL OR length(void_reason) <= 300),
  request_id       uuid NOT NULL UNIQUE,
  recorded_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at       timestamptz NOT NULL DEFAULT now(),
  CHECK ((status = 'VOID') = (void_reason IS NOT NULL))
);
CREATE INDEX billing_payment_invoice_idx ON billing_payment (invoice_id);

-- An issued invoice may only move to CANCELLED; nothing else about it, or its lines, changes.
CREATE FUNCTION tax_invoice_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'tax invoices cannot be deleted';
  END IF;
  IF OLD.status = 'CANCELLED' THEN
    RAISE EXCEPTION 'a cancelled tax invoice cannot be changed';
  END IF;
  IF NEW.status <> 'CANCELLED'
     OR (to_jsonb(NEW) - ARRAY['status', 'cancel_reason', 'cancelled_at'])
        IS DISTINCT FROM (to_jsonb(OLD) - ARRAY['status', 'cancel_reason', 'cancelled_at']) THEN
    RAISE EXCEPTION 'an issued tax invoice can only be cancelled';
  END IF;
  RETURN NEW;
END
$$;
CREATE TRIGGER tax_invoice_keep BEFORE UPDATE OR DELETE ON tax_invoice
  FOR EACH ROW EXECUTE FUNCTION tax_invoice_keep();

CREATE FUNCTION tax_invoice_line_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'tax invoice lines cannot be changed or deleted';
END
$$;
CREATE TRIGGER tax_invoice_line_keep BEFORE UPDATE OR DELETE ON tax_invoice_line
  FOR EACH ROW EXECUTE FUNCTION tax_invoice_line_keep();

-- A payment can only be voided (with a reason), never edited or deleted.
CREATE FUNCTION billing_payment_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'payments cannot be deleted';
  END IF;
  IF OLD.status = 'VOID' OR NEW.status <> 'VOID'
     OR (to_jsonb(NEW) - ARRAY['status', 'void_reason'])
        IS DISTINCT FROM (to_jsonb(OLD) - ARRAY['status', 'void_reason']) THEN
    RAISE EXCEPTION 'a payment can only be voided';
  END IF;
  RETURN NEW;
END
$$;
CREATE TRIGGER billing_payment_keep BEFORE UPDATE OR DELETE ON billing_payment
  FOR EACH ROW EXECUTE FUNCTION billing_payment_keep();

-- ---------------------------------------------------------------------------------------------
-- Row-level security: a school reads its own rows; only the platform writes.
-- ---------------------------------------------------------------------------------------------
DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['school_billing_account', 'subscription', 'tax_invoice', 'tax_invoice_line',
                           'billing_payment'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format('CREATE POLICY %I ON %I FOR SELECT USING (organization_id = sb_current_org() OR sb_is_system())',
                   t || '_tenant_read', t);
    EXECUTE format('CREATE POLICY %I ON %I FOR ALL USING (sb_is_system()) WITH CHECK (sb_is_system())',
                   t || '_system_write', t);
  END LOOP;
END
$$;

REVOKE DELETE ON tax_invoice, tax_invoice_line, billing_payment, tax_invoice_counter FROM PUBLIC;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sb_app') THEN
    REVOKE DELETE ON tax_invoice, tax_invoice_line, billing_payment, tax_invoice_counter FROM sb_app;
  END IF;
END
$$;
