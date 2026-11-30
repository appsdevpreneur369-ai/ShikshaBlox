# Local test stack without Docker (Windows, Git Bash)

Uses the installed PostgreSQL binaries for a **separate throwaway cluster** (port 5499, loopback, no password);
the machine's own PostgreSQL service is not touched. `fake_s3.py` stands in for object storage.

```bash
L=/tmp/sb-local; PG="/c/Program Files/PostgreSQL/18/bin"; mkdir -p $L
"$PG/initdb.exe" -D $L/pgdata -U postgres --auth=trust -E UTF8 --locale=C
"$PG/pg_ctl.exe" -D $L/pgdata -l $L/pg.log -o "-p 5499 -h 127.0.0.1" -w start
"$PG/psql.exe" -h 127.0.0.1 -p 5499 -U postgres <<'SQL'
CREATE ROLE sb_owner LOGIN PASSWORD 'sb_owner_dev';
CREATE ROLE sb_app LOGIN PASSWORD 'sb_app_dev' NOSUPERUSER NOBYPASSRLS;
CREATE DATABASE shikshablox OWNER sb_owner;
\c shikshablox
ALTER SCHEMA public OWNER TO sb_owner;
GRANT CONNECT ON DATABASE shikshablox TO sb_app;
SQL

python -I scripts/local-stack/fake_s3.py $L/files &            # port 9000
export SEED_PASSWORD="$(grep -E '^SEED_PASSWORD=' .env.example | cut -d= -f2- | tr -d '\r')"

(cd backend && ./mvnw -q -DskipTests package &&
 DB_URL=jdbc:postgresql://127.0.0.1:5499/shikshablox DB_POOL_SIZE=8 SEED_ENABLED=true \
 SEED_EXTRA_DOMAINS=greenfield=localhost SITE_REVALIDATE_URL=http://localhost:3000/api/revalidate \
 SITE_PUBLIC_URLS=greenfield=http://localhost:3000 ADMIN_BASE_URL=http://localhost:3001 \
 java -Xmx900m -jar target/shikshablox.jar) &                   # port 8080

(cd apps/admin && API_INTERNAL_URL=http://localhost:8080 SB_SITE_URLS=greenfield=http://localhost:3000 npx next dev --port 3001) &
(cd apps/site && API_INTERNAL_URL=http://localhost:8080 SB_SITE_PROTOCOL=http npx next dev --port 3000) &

cd e2e && node <module>-check.mjs http://localhost:3000 http://localhost:3001 test-results/<module>
```

Afterwards stop the Java, Python and both Next.js processes (the `next dev` child processes outlive `npx`), run
`pg_ctl -D $L/pgdata stop`, and discard the change `next dev` makes to `apps/site/next-env.d.ts`.
