# Local test stack without Docker (Windows, Git Bash)

Uses the installed PostgreSQL binaries for a **separate throwaway cluster** (port 5499, loopback, no password);
the machine's own PostgreSQL service is not touched. `fake_s3.py` stands in for object storage. Demo sign-ins use
the `SEED_PASSWORD` value in `.env.example`, on `localhost` only.

```bash
bash scripts/local-stack/run.sh up                      # fresh database, build, start, wait for demo data
bash scripts/local-stack/run.sh check fees portal       # runs e2e/<name>-check.mjs, screenshots in e2e/test-results
bash scripts/local-stack/run.sh down                    # stop everything, delete the data
bash scripts/local-stack/run.sh it                      # backend as CI runs it: build, format check, all tests
```

`it` uses its own cluster on port 5498 and rewrites `docs/api/openapi.json`.

Needs ports 3000, 3001, 8080, 5499 and 9000. Logs are in `$SB_LOCAL_DIR` (default `/tmp/sb-local`).
`PG_BIN` overrides the PostgreSQL folder (default `C:/Program Files/PostgreSQL/18/bin`).

`up` can look unfinished when its output is piped: the background servers keep the pipe open. It is ready once it
prints "local stack ready", or `http://localhost:8080/actuator/health/readiness` returns UP. After changing Java
code run `down` and `up` again; the Next.js apps reload by themselves.
