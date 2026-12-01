-- M19 Activities, sports and houses.

CREATE TABLE activity_house (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 40),
  colour          text NOT NULL CHECK (colour ~ '^#[0-9a-fA-F]{6}$'),
  motto           text CHECK (motto IS NULL OR length(motto) <= 120),
  UNIQUE (organization_id, name)
);

-- A wrong entry is cancelled, never removed, so a total can always be explained.
CREATE TABLE activity_point (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  house_id        uuid NOT NULL REFERENCES activity_house (id) ON DELETE RESTRICT,
  student_id      uuid REFERENCES student (id) ON DELETE SET NULL,
  points          integer NOT NULL CHECK (points <> 0 AND points BETWEEN -50 AND 100),
  reason          text NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),
  academic_year   text NOT NULL,
  awarded_by      uuid REFERENCES app_user (id) ON DELETE SET NULL,
  awarded_at      timestamptz NOT NULL DEFAULT clock_timestamp(),
  cancelled_at    timestamptz,
  cancelled_by    uuid REFERENCES app_user (id) ON DELETE SET NULL
);
CREATE INDEX activity_point_house_idx ON activity_point (house_id, academic_year);
CREATE INDEX activity_point_student_idx ON activity_point (student_id);

CREATE TABLE activity_club (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  name            text NOT NULL CHECK (length(name) BETWEEN 1 AND 80),
  kind            text NOT NULL CHECK (kind IN ('CLUB', 'TEAM')),
  description     text CHECK (description IS NULL OR length(description) <= 500),
  leader_user_id  uuid REFERENCES app_user (id) ON DELETE SET NULL,
  meets           text CHECK (meets IS NULL OR length(meets) <= 120),
  venue           text CHECK (venue IS NULL OR length(venue) <= 80),
  capacity        integer CHECK (capacity IS NULL OR capacity BETWEEN 1 AND 500),
  signup_open     boolean NOT NULL DEFAULT false,
  active          boolean NOT NULL DEFAULT true,
  UNIQUE (organization_id, name)
);

CREATE TABLE activity_member (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  club_id         uuid NOT NULL REFERENCES activity_club (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  status          text NOT NULL CHECK (status IN ('ENROLLED', 'WAITING')),
  by_family       boolean NOT NULL DEFAULT false,
  joined_at       timestamptz NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY (club_id, student_id)
);
CREATE INDEX activity_member_student_idx ON activity_member (student_id);

CREATE TABLE activity_attendance (
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  club_id         uuid NOT NULL REFERENCES activity_club (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  held_on         date NOT NULL,
  present         boolean NOT NULL,
  PRIMARY KEY (club_id, held_on, student_id)
);

CREATE TABLE activity_fixture (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  club_id         uuid NOT NULL REFERENCES activity_club (id) ON DELETE CASCADE,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  opponent        text CHECK (opponent IS NULL OR length(opponent) <= 120),
  venue           text CHECK (venue IS NULL OR length(venue) <= 120),
  starts_at       timestamptz NOT NULL,
  status          text NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'PLAYED', 'CANCELLED')),
  result          text CHECK (result IS NULL OR result IN ('WON', 'LOST', 'DRAW', 'PLACED')),
  score           text CHECK (score IS NULL OR length(score) <= 60),
  note            text CHECK (note IS NULL OR length(note) <= 300)
);

CREATE TABLE activity_achievement (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
  student_id      uuid NOT NULL REFERENCES student (id) ON DELETE CASCADE,
  club_id         uuid REFERENCES activity_club (id) ON DELETE SET NULL,
  title           text NOT NULL CHECK (length(title) BETWEEN 1 AND 120),
  level           text NOT NULL CHECK (level IN ('SCHOOL', 'INTER_SCHOOL', 'DISTRICT', 'STATE', 'NATIONAL', 'INTERNATIONAL')),
  award           text CHECK (award IS NULL OR length(award) <= 80),
  achieved_on     date NOT NULL,
  number          integer NOT NULL,
  recorded_by     uuid REFERENCES app_user (id) ON DELETE SET NULL,
  UNIQUE (organization_id, number)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['activity_house', 'activity_point', 'activity_club', 'activity_member', 'activity_attendance', 'activity_fixture', 'activity_achievement'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format(
      'CREATE POLICY %I ON %I USING (organization_id = sb_current_org() OR sb_is_system())'
      ' WITH CHECK (organization_id = sb_current_org() OR sb_is_system())', t || '_tenant', t);
  END LOOP;
END
$$;

INSERT INTO module_catalogue (code, name, description, features) VALUES
  ('ACTIVITIES', 'Activities & houses', 'Houses and points, clubs and teams, fixtures, achievements and certificates',
   ARRAY['houses', 'house_points', 'achievements', 'clubs', 'club_signup', 'fixtures', 'activity_certificates']);

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ACTIVITIES', 'depth', 'BASIC',
         'features', '["houses", "house_points", "achievements"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'LITE';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ACTIVITIES', 'depth', 'STANDARD',
         'features', '["houses", "house_points", "achievements", "clubs", "club_signup", "fixtures", "activity_certificates"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'STANDARD';

UPDATE plan p
   SET entitlements = p.entitlements || jsonb_build_array(jsonb_build_object(
         'module', 'ACTIVITIES', 'depth', 'ADVANCED',
         'features', '["houses", "house_points", "achievements", "clubs", "club_signup", "fixtures", "activity_certificates"]'::jsonb, 'limits', '{}'::jsonb))
 WHERE p.code = 'GLOBAL';

SELECT set_config('app.system', 'on', true);
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ACTIVITIES', en.plan_code, 'BASIC',
       ARRAY['houses', 'house_points', 'achievements'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'LITE'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ACTIVITIES', en.plan_code, 'STANDARD',
       ARRAY['houses', 'house_points', 'achievements', 'clubs', 'club_signup', 'fixtures', 'activity_certificates'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'STANDARD'
ON CONFLICT (organization_id, module_code) DO NOTHING;
INSERT INTO entitlement (organization_id, module_code, plan_code, depth, features, limits)
SELECT DISTINCT ON (en.organization_id) en.organization_id, 'ACTIVITIES', en.plan_code, 'ADVANCED',
       ARRAY['houses', 'house_points', 'achievements', 'clubs', 'club_signup', 'fixtures', 'activity_certificates'], '{}'::jsonb
  FROM entitlement en
 WHERE en.plan_code = 'GLOBAL'
ON CONFLICT (organization_id, module_code) DO NOTHING;
SELECT set_config('app.system', '', true);
