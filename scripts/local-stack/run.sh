#!/usr/bin/env bash
# Docker-free local test stack (Git Bash on Windows). See README.md in this folder.
#   bash scripts/local-stack/run.sh up       fresh database, build, start everything, wait until ready
#   bash scripts/local-stack/run.sh check fees portal     run e2e/<name>-check.mjs against it
#   bash scripts/local-stack/run.sh down     stop everything and discard the data
#   bash scripts/local-stack/run.sh it       what CI runs for the backend (build, format check, all tests)
# Loopback only. The database is a separate throwaway cluster on port 5499.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
L="${SB_LOCAL_DIR:-${TMPDIR:-/tmp}/sb-local}"
PG="${PG_BIN:-/c/Program Files/PostgreSQL/18/bin}"
PORTS="3000 3001 8080 5499 9000"
seed_value() { grep -E '^SEED_PASSWORD=' "$ROOT/.env.example" | cut -d= -f2- | tr -d '\r'; }

stop_ports() {
  for p in 3000 3001 8080 9000; do
    for pid in $(netstat -ano | grep LISTENING | grep -E "[:.]$p " | awk '{print $NF}' | sort -u); do
      taskkill //F //PID "$pid" >/dev/null 2>&1 || true
    done
  done
}

down() {
  stop_ports
  "$PG/pg_ctl.exe" -D "$L/pgdata" -m fast stop >/dev/null 2>&1 || true
  rm -rf "$L"
  git -C "$ROOT" checkout -q -- apps/site/next-env.d.ts apps/admin/next-env.d.ts 2>/dev/null || true
  echo "local stack stopped"
}

up() {
  # The Studio and website servers prove themselves to the API with this (local value only).
  export SB_PROXY_SECRET=dev-only-proxy-secret
  for p in $PORTS; do
    if netstat -ano | grep LISTENING | grep -qE "[:.]$p "; then
      echo "port $p is in use; run '$0 down' first"; exit 1
    fi
  done
  rm -rf "$L"; mkdir -p "$L"
  # The school site keeps API answers between runs; they would point at the previous database.
  rm -rf "$ROOT/apps/site/.next/dev/cache/fetch-cache"
  "$PG/initdb.exe" -D "$L/pgdata" -U postgres --auth=trust -E UTF8 --locale=C >"$L/initdb.log" 2>&1
  "$PG/pg_ctl.exe" -D "$L/pgdata" -l "$L/pg.log" -o "-p 5499 -h 127.0.0.1" -w start >/dev/null 2>&1
  "$PG/psql.exe" -q -h 127.0.0.1 -p 5499 -U postgres -v ON_ERROR_STOP=1 <<'SQL'
CREATE ROLE sb_owner LOGIN PASSWORD 'sb_owner_dev';
CREATE ROLE sb_app LOGIN PASSWORD 'sb_app_dev' NOSUPERUSER NOBYPASSRLS;
CREATE DATABASE shikshablox OWNER sb_owner;
\c shikshablox
ALTER SCHEMA public OWNER TO sb_owner;
GRANT CONNECT ON DATABASE shikshablox TO sb_app;
SQL
  (cd "$ROOT/backend" && MAVEN_OPTS="-Xmx768m -XX:+UseSerialGC" ./mvnw -q -B -DskipTests package)
  nohup python -I "$ROOT/scripts/local-stack/fake_s3.py" "$L/files" >"$L/s3.log" 2>&1 &
  (cd "$ROOT/backend" && SEED_PASSWORD="$(seed_value)" \
    DB_URL=jdbc:postgresql://127.0.0.1:5499/shikshablox DB_POOL_SIZE=8 SEED_ENABLED=true \
    SEED_EXTRA_DOMAINS=greenfield=localhost SITE_REVALIDATE_URL=http://localhost:3000/api/revalidate \
    SITE_PUBLIC_URLS=greenfield=http://localhost:3000 ADMIN_BASE_URL=http://localhost:3001 \
    nohup java -Xmx900m -jar target/shikshablox.jar >"$L/api.log" 2>&1 &)
  (cd "$ROOT/apps/admin" && API_INTERNAL_URL=http://localhost:8080 SB_SITE_URLS=greenfield=http://localhost:3000 \
    NEXT_TELEMETRY_DISABLED=1 nohup npx next dev --port 3001 >"$L/admin.log" 2>&1 &)
  (cd "$ROOT/apps/site" && API_INTERNAL_URL=http://localhost:8080 SB_SITE_PROTOCOL=http \
    NEXT_TELEMETRY_DISABLED=1 nohup npx next dev --port 3000 >"$L/site.log" 2>&1 &)
  echo "waiting for demo data..."
  for _ in $(seq 1 150); do
    # "Seed data ready" comes first; the last module seeder runs a little later.
    if grep -q "Application run failed" "$L/api.log" 2>/dev/null; then
      echo "backend failed to start; see $L/api.log"; exit 1
    fi
    if curl -s --max-time 3 http://localhost:8080/actuator/health/readiness | grep -q UP; then break; fi
    sleep 2
  done
  for u in http://localhost:3001/login http://localhost:3000/parent; do
    curl -s -o /dev/null --retry 30 --retry-delay 3 --retry-connrefused --max-time 180 "$u"
  done
  grep -E "seed skipped| ERROR " "$L/api.log" | cut -c1-240 || true
  echo "local stack ready (logs in $L)"
}

check() {
  local value failed=0
  value="$(seed_value)"
  for m in "$@"; do
    echo "== $m"
    # A few older checks take only the Studio address.
    local urls=(http://localhost:3000 http://localhost:3001)
    if grep -q '^const \[studio' "$ROOT/e2e/$m-check.mjs"; then urls=(http://localhost:3001); fi
    (cd "$ROOT/e2e" && SEED_PASSWORD="$value" node "$m-check.mjs" "${urls[@]}" "test-results/local-$m") || failed=1
  done
  return $failed
}

# Integration tests against their own throwaway cluster, in place of the Docker container CI uses.
it() {
  local d="${L}-it" code=0
  rm -rf "$d"; mkdir -p "$d"
  "$PG/initdb.exe" -D "$d/pgdata" -U postgres --auth=trust -E UTF8 --locale=C >"$d/initdb.log" 2>&1
  "$PG/pg_ctl.exe" -D "$d/pgdata" -l "$d/pg.log" -o "-p 5498 -h 127.0.0.1" -w start >/dev/null 2>&1
  "$PG/psql.exe" -q -h 127.0.0.1 -p 5498 -U postgres -v ON_ERROR_STOP=1 -c 'CREATE DATABASE test'
  "$PG/psql.exe" -q -h 127.0.0.1 -p 5498 -U postgres -d test -v ON_ERROR_STOP=1     -f "$ROOT/backend/src/test/resources/db/test-init/roles.sql"
  (cd "$ROOT/backend" && MAVEN_OPTS="-Xmx768m -XX:+UseSerialGC"     SB_TEST_DB_URL=jdbc:postgresql://127.0.0.1:5498/test ./mvnw -B verify) || code=$?
  "$PG/pg_ctl.exe" -D "$d/pgdata" -m fast stop >/dev/null 2>&1 || true
  rm -rf "$d"
  return $code
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  it) it ;;
  check) shift; check "$@" ;;
  *) echo "usage: $0 up | check <module>... | down | it"; exit 2 ;;
esac
