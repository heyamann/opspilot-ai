# OpsPilot AI — Deployment Guide

## 1. Target architecture

| Component | Platform       | Artifact                                        |
| --------- | -------------- | ----------------------------------------------- |
| Frontend  | Vercel         | Vite static build (`frontend/dist`)             |
| Backend   | Render         | Docker image from `backend/Dockerfile`, Java 21 |
| Database  | Supabase       | Managed PostgreSQL 16                           |
| CI        | GitHub Actions | Tests, lint, Flyway validation, Docker build    |

```mermaid
flowchart LR
    U[Browser] -->|HTTPS| V[Vercel SPA]
    V -->|HTTPS + Bearer JWT| R[Render Docker API]
    R -->|TLS JDBC| S[(Supabase PostgreSQL)]
    R -->|/api/v1/health| HC[Render health check]
```

Nothing in this repository hardcodes a deployment URL. All URLs are platform-generated or supplied through environment variables.

## 2. Prerequisites

- A GitHub repository containing this project.
- A Supabase account and project.
- A Render account (Docker runtime).
- A Vercel account.
- A random JWT secret of at least 32 bytes: `openssl rand -base64 48`.

## 3. Database — Supabase

1. Create a project and choose a strong database password. Store it in a password manager.
2. Open **Project Settings → Database → Connection string**.
3. Use the **Session pooler** connection details for the backend. Flyway and Hibernate need a stable session; the transaction pooler can break migration advisory locks and prepared statements.
4. Convert the connection string to JDBC form:

```text
jdbc:postgresql://<host>:5432/postgres?sslmode=require
```

If you must use the transaction pooler (port `6543`), append `&prepareThreshold=0` and test migrations carefully; the session pooler is strongly preferred.

5. Record four values for Render:

| Variable                     | Example                                                                            |
| ---------------------------- | ---------------------------------------------------------------------------------- |
| `SPRING_DATASOURCE_URL`      | `jdbc:postgresql://aws-0-region.pooler.supabase.com:5432/postgres?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | `postgres.<project-ref>`                                                           |
| `SPRING_DATASOURCE_PASSWORD` | the database password                                                              |
| `DB_POOL_SIZE`               | `10` (optional)                                                                    |

6. No manual schema creation is required. Flyway applies `V1`, `V3`, `V4`, `V5` and `V6` in version order on first backend start.
7. **Demo data is not applied in production.** `application-prod.yml` limits Flyway to `classpath:db/migration`; the seed lives in `db/demo` and is never discovered. Verify after deployment:

```sql
SELECT version, description FROM flyway_schema_history ORDER BY installed_rank;
-- expected: 1 (initial schema), 3 (organizations and telemetry),
--           4 (drop unused demo organization), 5 (organization invitations),
--           6 (demo metric history and incident timeline)

SELECT count(*) FROM users;          -- expected: 0 on a fresh production database
SELECT count(*) FROM organizations;  -- expected: 0 (V4 removes the V3 backfill placeholder)
SELECT count(*) FROM metric_samples; -- expected: 0 (V6 only seeds the demo organization)
```

If a database was cloned from development, demo accounts exist and must be removed or have their passwords rotated.

### Option B: Render managed PostgreSQL

The repository's `render.yaml` can provision a free Render PostgreSQL database and link it to the web service automatically. Render injects `DATABASE_URL` in libpq form (`postgres://user:password@host/dbname`); the container entrypoint converts it to the JDBC form Spring Boot expects, so no manual URL editing is required. If you create the database manually or reuse an existing one, set the variables below yourself.

Render internal hostnames (such as `dpg-...`) are only reachable from services in the same region. For a service in a different region, use the external hostname and port `5432` with `?sslmode=require`.

If you set `SPRING_DATASOURCE_URL` by hand, it must be a **JDBC** URL and must **not** contain credentials or a missing port:

```text
jdbc:postgresql://<host>:5432/<dbname>
```

Put the username and password in `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Pasting Render's `postgres://...` string directly (or embedding `user:password@` in the URL) is what produces the `url must start with "jdbc"` and `invalid port number` errors.

## 4. Backend — Render

### Option A: Blueprint (`render.yaml`)

The repository includes a Render blueprint:

```yaml
services:
  - type: web
    name: opspilot-api
    runtime: docker
    rootDir: backend
    dockerfilePath: ./Dockerfile
    healthCheckPath: /api/v1/health
```

1. In Render, choose **New → Blueprint** and connect the repository.
2. Apply the blueprint.
3. Set the secret environment variables marked `sync: false`:

| Variable                        | Value                            |
| ------------------------------- | -------------------------------- |
| `SPRING_DATASOURCE_URL`         | Supabase JDBC URL from section 3 |
| `SPRING_DATASOURCE_USERNAME`    | Supabase pooler username         |
| `SPRING_DATASOURCE_PASSWORD`    | Supabase password                |
| `OPSPILOT_CORS_ALLOWED_ORIGINS` | `https://<your-vercel-domain>`   |

The blueprint generates `OPSPILOT_JWT_SECRET` and sets `SPRING_PROFILES_ACTIVE=prod`. Do not replace the generated secret with a short or shared value.

### Option B: Manual web service

1. **New → Web Service**, connect the repository.
2. Runtime: **Docker**.
3. Root directory: `backend`.
4. Dockerfile path: `Dockerfile`.
5. Health check path: `/api/v1/health`.
6. Add the environment variables below.
7. Deploy.

### Required environment variables

| Variable                          | Required | Notes                                                         |
| --------------------------------- | -------- | ------------------------------------------------------------- |
| `SPRING_PROFILES_ACTIVE`          | yes      | `prod`                                                        |
| `SPRING_DATASOURCE_URL`           | yes      | JDBC URL with SSL                                             |
| `SPRING_DATASOURCE_USERNAME`      | yes      |                                                               |
| `SPRING_DATASOURCE_PASSWORD`      | yes      |                                                               |
| `OPSPILOT_JWT_SECRET`             | yes      | ≥32 bytes; no default in prod                                 |
| `OPSPILOT_CORS_ALLOWED_ORIGINS`   | yes      | exact Vercel origin, comma-separated                          |
| `OPSPILOT_JWT_EXPIRATION_MINUTES` | no       | default 30                                                    |
| `OPSPILOT_LOGIN_MAX_ATTEMPTS`     | no       | default 5                                                     |
| `OPSPILOT_LOGIN_LOCK_MINUTES`     | no       | default 15                                                    |
| `OPSPILOT_BOOTSTRAP_TOKEN`        | one-time | ≥32 chars; enables first-run admin creation; remove after use |
| `OPSPILOT_API_DOCS_ENABLED`       | no       | default `false`; never enable with the prod profile           |
| `PORT`                            | platform | Render injects it; the app binds to it                        |

Production properties set by the profile:

- `spring.jpa.hibernate.ddl-auto=validate` — the schema must match the entities,
- `spring.flyway.locations=classpath:db/migration` — no demo seed,
- `opspilot.seed.demo-data=false`,
- Actuator exposes `/actuator/health` only, with no details,
- startup fails if the JWT secret or datasource values are missing.

### First administrator

Production has no seeded users and registration is invitation-only. Create the first administrator once with the deployment bootstrap token:

1. Set `OPSPILOT_BOOTSTRAP_TOKEN` to a random value of at least 32 characters (for example `openssl rand -base64 36`).
2. Open `/register` → **First-run setup**, or call `POST /api/v1/auth/bootstrap` with `email`, `fullName`, `password`, `organizationName` and `bootstrapToken`.
3. The endpoint returns `201` with an ADMIN session. It is refused with `409 BOOTSTRAP_ALREADY_COMPLETED` once any user or organization exists.
4. Remove `OPSPILOT_BOOTSTRAP_TOKEN` and restart. Invite later users from **Settings → Invitations** (single-use, email-bound, 72-hour links) or add them in **Settings → Team access**.

The bootstrap token is never stored in the database and is compared in constant time. There is no SQL role-promotion step.

### Verify

```bash
curl -i https://<your-render-service>.onrender.com/api/v1/health
# 200, {"status":"UP","database":"UP",...}

curl -i https://<your-render-service>.onrender.com/api/v1/dashboard/summary
# 401 without a token
```

## 5. Frontend — Vercel

1. **Add New → Project**, import the repository.
2. Root directory: `frontend`.
3. Framework preset: Vite. Build command `npm run build`; output directory `dist`.
4. Environment variable:

| Variable            | Value                                               |
| ------------------- | --------------------------------------------------- |
| `VITE_API_BASE_URL` | `https://<your-render-service>.onrender.com/api/v1` |

5. Deploy. `frontend/vercel.json` supplies the SPA fallback:

```json
{ "rewrites": [{ "source": "/(.*)", "destination": "/index.html" }] }
```

6. Copy the production Vercel origin into Render's `OPSPILOT_CORS_ALLOWED_ORIGINS` and redeploy/restart the backend. Include the scheme, omit a trailing slash.

If you attach a custom domain, update both `VITE_API_BASE_URL` (only if the API domain changes) and the CORS allowlist. CORS failures are browser-side and will not appear as backend errors.

## 6. Database migrations in production

Flyway runs automatically at backend startup. Operational rules:

- Migrations are **forward-only**. Never edit an applied migration.
- Add `V3__...sql` under `backend/src/main/resources/db/migration`.
- Test the new migration against a PostgreSQL 16 instance before deploying.
- Keep a backup before a destructive migration.
- If a migration fails, the application fails to start rather than serving against a partial schema.
- The backend container may restart during a Render deploy; Flyway is idempotent and records checksums.

Supabase connection limits: keep `DB_POOL_SIZE` modest (the default is 10). The free tier has a low connection ceiling; a pool of 10 plus Flyway is normally fine for a demo.

## 7. CI

`.github/workflows/ci.yml` runs on pushes to `main` and on pull requests:

1. **Backend**: Java 21, `./mvnw -B clean verify` against a PostgreSQL 16 service. `PostgresMigrationTest` (enabled by `OPSPILOT_POSTGRES_IT=true`) applies the seeded chain `V1→V2→V3→V4→V5→V6` and the production chain `V1→V3→V4→V5→V6` to two schemas, asserts tables, constraints, seed counts, the synthetic metric flag, demo timeline rows and an empty production schema, then CI prints both `flyway_schema_history` tables with `psql`.
2. **Frontend**: Node 22, `npm ci`, `npm run build`, `npm run lint`, `npm run test`.
3. **Docker**: builds `backend/Dockerfile`.

The workflow needs no secrets. It does not deploy. Render and Vercel deploy from their own GitHub integrations.

## 8. Local Docker

```bash
cp .env.example .env
# edit OPSPILOT_JWT_SECRET

docker compose up --build -d
docker compose logs -f backend
docker compose ps
```

Compose starts PostgreSQL 16 (with a named volume) and the backend on port 8080. The frontend runs separately with Vite:

```bash
cd frontend
cp .env.example .env.local
npm install
npm run dev
```

To reset all data:

```bash
docker compose down -v
docker compose up --build -d
```

`docker compose config` validates interpolation and syntax without starting anything.

## 9. Rollback

| Situation                | Action                                                                                               |
| ------------------------ | ---------------------------------------------------------------------------------------------------- |
| Bad frontend deploy      | Promote the previous Vercel deployment                                                               |
| Bad backend deploy       | Roll back the Render deploy to the previous image                                                    |
| Bad migration            | Do **not** edit history. Restore the database backup or write a forward-fix migration                |
| Leaked JWT secret        | Rotate `OPSPILOT_JWT_SECRET`; all sessions are invalidated                                           |
| Leaked database password | Rotate it in Supabase and Render, then restart                                                       |
| Seed data in production  | Delete the demo rows by email/reference after taking a backup; fix the Flyway location configuration |

Because migrations are forward-only, a code rollback that expects an older schema may fail `ddl-auto=validate`. Prefer a forward fix or restore the matching database backup.

## 10. Post-deployment verification

- [ ] `GET /api/v1/health` returns 200 and `database: UP`.
- [ ] `GET /api/v1/dashboard/summary` returns 401 without a token.
- [ ] First-run bootstrap creates an ADMIN exactly once; a repeated bootstrap returns `409 BOOTSTRAP_ALREADY_COMPLETED`.
- [ ] Anonymous registration returns `403 REGISTRATION_REQUIRES_INVITATION`, and an ADMIN can invite a VIEWER/ENGINEER who joins only the inviting organization.
- [ ] ADMIN can open `/audit`.
- [ ] Viewer receives 403 on `/api/v1/audit-logs` and `/api/v1/executions`.
- [ ] CORS allows the exact Vercel origin and rejects another origin.
- [ ] Flyway history contains V1, V3, V4, V5 and V6 (no V2); users, organizations and metric samples are 0 before bootstrap.
- [ ] `OPSPILOT_BOOTSTRAP_TOKEN` is set for the first start and removed afterwards.
- [ ] `OPSPILOT_API_DOCS_ENABLED` is `false`.
- [ ] `/swagger-ui/index.html` and `/v3/api-docs` return 401 anonymously and 403 for a non-ADMIN token (they are disabled by default).
- [ ] HTTPS only; no mixed-content requests in the browser console.
- [ ] Supabase backup/PITR enabled according to plan.
- [ ] Render logs contain no secrets, tokens or passwords.

## 11. Cost and platform notes

- Render free instances sleep after inactivity; the first request after sleep is slow. The health check may report a cold start.
- Supabase free projects can pause after inactivity. The backend will fail health checks until the project resumes.
- Vercel and Render provide HTTPS automatically.
- The backend is a long-running Java container; do **not** deploy it to Vercel serverless functions.
- No paid AI API is required or called.

## 12. Troubleshooting

| Symptom                           | Likely cause                                      | Fix                                                  |
| --------------------------------- | ------------------------------------------------- | ---------------------------------------------------- |
| Render deploy starts then exits   | Missing `OPSPILOT_JWT_SECRET` or datasource vars  | Add them; the prod profile fails fast                |
| `Flyway validate failed`          | An applied migration was edited                   | Restore the original file or add a forward migration |
| `relation "users" does not exist` | Flyway did not run or pointed at the wrong schema | Check `SPRING_DATASOURCE_URL` and startup logs       |
| CORS error in browser             | Origin mismatch                                   | Set the exact Vercel origin, including scheme        |
| 401 immediately after login       | Token not attached or backend clock skew          | Check the Axios header and server time               |
| 403 on admin pages                | Account is still VIEWER                           | Promote it with the SQL above, then sign in again    |
| Health 503                        | Database unreachable or Supabase paused           | Check Supabase status and connection limits          |
