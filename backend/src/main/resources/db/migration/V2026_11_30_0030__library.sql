-- M18 Library: catalogue and copies, lending to students and staff, reservations, fines and
-- online resources. Whether a copy is out or held is derived from loans and reservations.

ALTER TABLE role_assignment DROP CONSTRAINT IF EXISTS role_assignment_role_check;
ALTER TABLE role_assignment ADD CONSTRAINT role_assignment_role_check
  CHECK (role IN ('PLATFORM_SUPER_ADMIN', 'SCHOOL_ADMIN', 'CONTENT_EDITOR', 'CONTENT_APPROVER', 'VIEWER',
                  'ADMISSIONS_COUNSELLOR', 'FRONT_OFFICE', 'TEACHER', 'EXAM_CELL', 'ACCOUNTANT', 'HR_MANAGER',
                  'TRANSPORT_MANAGER', 'TRANSPORT_STAFF', 'SECURITY', 'NURSE', 'LIBRARIAN'));

CREATE TABLE library_settings (
  organization_id     uuid PRIMARY KEY REFERENCES organization (id) ON DELETE CASCADE,
  student_limit       integer NOT NULL DEFAULT 2 CHECK (student_limit BETWEEN 1 AND 20),
  staff_limit         integer NOT NULL DEFAULT 5 CHECK (staff_limit BETWEEN 1 AND 50),
  student_days        integer NOT NULL DEFAULT 14 CHECK (student_days BETWEEN 1 AND 180),
  staff_days          integer NOT NULL DEFAULT 30 CHECK (staff_days BETWEEN 1 AND 365),
  renewals            integer NOT NULL DEFAULT 1 CHECK (renewals BETWEEN 0 AND 5),
  fine_per_day_paise  bigint NOT NULL DEFAULT 0 CHECK (fine_per_day_paise BETWEEN 0 AND 100000),
  fine_cap_paise      bigint NOT NULL DEFAULT 10000 CHECK (fine_cap_paise BETWEEN 0 AND 10000000),
  hold_days           integer NOT NULL DEFAULT 3 CHECK (hold_days BETWEEN 1 AND 30)
);

CREATE TABLE library_title (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  kind            text NOT NULL DEFAULT 'BOOK' CHECK (kind IN ('BOOK', 'PERIODICAL', 'MEDIA', 'ONLINE')),
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 250),
  authors         text CHECK (authors IS NULL OR length(authors) <= 250),
  isbn            text CHECK (isbn IS NULL OR length(isbn) <= 20),
  publisher       text CHECK (publisher IS NULL OR length(publisher) <= 150),
  published_year  integer CHECK (published_year BETWEEN 1500 AND 2200),
  category        text CHECK (category IS NULL OR length(category) <= 80),
  language        text CHECK (language IS NULL OR length(language) <= 40),
  shelf           text CHECK (shelf IS NULL OR length(shelf) <= 40),
  resource_url    text CHECK (resource_url IS NULL OR (length(resource_url) <= 500 AND resource_url LIKE 'https://%')),
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX library_title_name_idx ON library_title (organization_id, lower(title));

CREATE TABLE library_copy (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  title_id        uuid NOT NULL REFERENCES library_title (id) ON DELETE CASCADE,
  accession_no    text NOT NULL CHECK (length(accession_no) BETWEEN 1 AND 30),
  condition       text NOT NULL DEFAULT 'GOOD' CHECK (condition IN ('GOOD', 'DAMAGED', 'LOST', 'WITHDRAWN')),
  price_paise     bigint CHECK (price_paise BETWEEN 0 AND 100000000),
  added_on        date NOT NULL DEFAULT current_date,
  UNIQUE (organization_id, accession_no)
);
CREATE INDEX library_copy_title_idx ON library_copy (title_id);

CREATE TABLE library_loan (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  copy_id         uuid NOT NULL REFERENCES library_copy (id) ON DELETE CASCADE,
  student_id      uuid REFERENCES student (id) ON DELETE CASCADE,
  staff_id        uuid REFERENCES staff (id) ON DELETE CASCADE,
  issued_on       date NOT NULL,
  due_on          date NOT NULL,
  returned_on     date,
  renewals        integer NOT NULL DEFAULT 0,
  fine_paise      bigint NOT NULL DEFAULT 0 CHECK (fine_paise >= 0),
  fine_status     text NOT NULL DEFAULT 'NONE' CHECK (fine_status IN ('NONE', 'DUE', 'PAID', 'WAIVED', 'BILLED')),
  fine_note       text CHECK (fine_note IS NULL OR length(fine_note) <= 300),
  reminded_on     date,
  issued_by       uuid REFERENCES app_user (id) ON DELETE SET NULL,
  returned_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  CHECK ((student_id IS NULL) <> (staff_id IS NULL)),
  CHECK (due_on >= issued_on),
  CHECK (fine_status = 'NONE' OR fine_paise > 0)
);
-- A copy can be with one borrower at a time.
CREATE UNIQUE INDEX library_loan_open_idx ON library_loan (copy_id) WHERE returned_on IS NULL;
CREATE INDEX library_loan_student_idx ON library_loan (student_id);
CREATE INDEX library_loan_staff_idx ON library_loan (staff_id);

CREATE TABLE library_reservation (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  title_id        uuid NOT NULL REFERENCES library_title (id) ON DELETE CASCADE,
  student_id      uuid REFERENCES student (id) ON DELETE CASCADE,
  staff_id        uuid REFERENCES staff (id) ON DELETE CASCADE,
  placed_at       timestamptz NOT NULL DEFAULT clock_timestamp(),
  status          text NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING', 'READY', 'FULFILLED', 'CANCELLED', 'EXPIRED')),
  copy_id         uuid REFERENCES library_copy (id) ON DELETE SET NULL,
  ready_until     date,
  CHECK ((student_id IS NULL) <> (staff_id IS NULL))
);
CREATE UNIQUE INDEX library_reservation_student_idx ON library_reservation (title_id, student_id)
  WHERE status IN ('WAITING', 'READY') AND student_id IS NOT NULL;
CREATE UNIQUE INDEX library_reservation_staff_idx ON library_reservation (title_id, staff_id)
  WHERE status IN ('WAITING', 'READY') AND staff_id IS NOT NULL;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['library_settings', 'library_title', 'library_copy', 'library_loan', 'library_reservation'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

-- Standard and Global include the library; Lite buys it as an add-on (docs spec §22.5).
INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('LIBRARY', 'Library', 'Catalogue, issue and return, reservations, fines, labels and online resources',
   ARRAY['catalogue', 'circulation', 'reservations', 'library_fines', 'barcode_labels', 'e_resources']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'LIBRARY',
         'depth', CASE p.code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
         'features', '["catalogue", "circulation", "reservations", "library_fines", "barcode_labels", "e_resources"]'::jsonb,
         'limits', '{}'::jsonb))
 WHERE p.code IN ('STANDARD', 'GLOBAL');

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'LIBRARY', en.plan_code,
       CASE en.plan_code WHEN 'STANDARD' THEN 'STANDARD' ELSE 'ADVANCED' END,
       ARRAY['catalogue', 'circulation', 'reservations', 'library_fines', 'barcode_labels', 'e_resources'],
       '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code IN ('STANDARD', 'GLOBAL')
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
