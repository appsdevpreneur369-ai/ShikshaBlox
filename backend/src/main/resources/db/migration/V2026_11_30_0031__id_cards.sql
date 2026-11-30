-- M44 Digital ID cards: a card design for students and for staff, photographs, issued cards with a
-- verification code and optional RFID/NFC number, print batches and lost-card replacement.

CREATE TABLE idcard_design (
  organization_id    uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  holder_type        text NOT NULL CHECK (holder_type IN ('STUDENT', 'STAFF')),
  heading            text NOT NULL CHECK (length(heading) BETWEEN 1 AND 60),
  accent             text NOT NULL CHECK (accent ~ '^#[0-9a-fA-F]{6}$'),
  layout             text NOT NULL DEFAULT 'PORTRAIT' CHECK (layout IN ('PORTRAIT', 'LANDSCAPE')),
  show_birth_date    boolean NOT NULL DEFAULT false,
  show_blood_group   boolean NOT NULL DEFAULT true,
  show_phone         boolean NOT NULL DEFAULT true,
  signatory          text CHECK (signatory IS NULL OR length(signatory) <= 60),
  footer             text CHECK (footer IS NULL OR length(footer) <= 200),
  valid_until        date,
  replacement_paise  bigint NOT NULL DEFAULT 0 CHECK (replacement_paise BETWEEN 0 AND 1000000),
  PRIMARY KEY (organization_id, holder_type)
);

CREATE TABLE idcard_photo (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid UNIQUE REFERENCES student (id) ON DELETE CASCADE,
  staff_id        uuid UNIQUE REFERENCES staff (id) ON DELETE CASCADE,
  photo_key       text NOT NULL,
  uploaded_at     timestamptz NOT NULL DEFAULT now(),
  CHECK ((student_id IS NULL) <> (staff_id IS NULL))
);

CREATE TABLE idcard_batch (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  holder_type     text NOT NULL CHECK (holder_type IN ('STUDENT', 'STAFF')),
  label           text NOT NULL CHECK (length(label) BETWEEN 1 AND 120),
  created_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  created_at      timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE idcard_card (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  batch_id        uuid REFERENCES idcard_batch (id) ON DELETE SET NULL,
  student_id      uuid REFERENCES student (id) ON DELETE CASCADE,
  staff_id        uuid REFERENCES staff (id) ON DELETE CASCADE,
  serial          text NOT NULL,
  code            text NOT NULL CHECK (code ~ '^[A-Z2-9]{12}$'),
  rfid            text CHECK (rfid IS NULL OR rfid ~ '^[A-Z0-9]{4,32}$'),
  status          text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED', 'REPLACED')),
  issued_on       date NOT NULL,
  valid_until     date,
  blocked_reason  text CHECK (blocked_reason IS NULL OR length(blocked_reason) <= 200),
  blocked_at      timestamptz,
  fee_paise       bigint NOT NULL DEFAULT 0 CHECK (fee_paise >= 0),
  fee_status      text NOT NULL DEFAULT 'NONE' CHECK (fee_status IN ('NONE', 'DUE', 'PAID', 'WAIVED', 'BILLED')),
  issued_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  CHECK ((student_id IS NULL) <> (staff_id IS NULL)),
  CHECK (fee_status = 'NONE' OR fee_paise > 0),
  UNIQUE (organization_id, serial),
  UNIQUE (organization_id, code)
);
-- One working card for a person, and a chip number belongs to one working card.
CREATE UNIQUE INDEX idcard_card_student_idx ON idcard_card (student_id) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX idcard_card_staff_idx ON idcard_card (staff_id) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX idcard_card_rfid_idx ON idcard_card (organization_id, rfid) WHERE status = 'ACTIVE' AND rfid IS NOT NULL;
CREATE INDEX idcard_card_batch_idx ON idcard_card (batch_id);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['idcard_design', 'idcard_photo', 'idcard_batch', 'idcard_card'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Standard and Global include ID cards; Lite buys them as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('ID_CARDS', 'Digital ID cards', 'Card designs, print batches, QR and chip numbers, lost-card replacement and digital IDs',
   ARRAY['id_design', 'id_batches', 'id_verification', 'id_replacement', 'digital_id']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ID_CARDS',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["id_design", "id_batches", "id_verification", "id_replacement", "digital_id"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ID_CARDS', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['id_design', 'id_batches', 'id_verification', 'id_replacement', 'digital_id'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
