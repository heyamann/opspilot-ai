# OpsPilot AI

**Enterprise engineering operations copilot** — a portfolio-grade full-stack application for simulated incident response.

OpsPilot monitors simulated services, stores realistic application logs, investigates incidents with a **deterministic rule engine**, cites the evidence behind every hypothesis, and only executes remediation after an **independent human approval**.

> Every service, log line, incident and execution in this project is simulated. OpsPilot is not connected to real production infrastructure and does not call a paid AI model.

---

## Table of contents

1. [Feature highlights](#feature-highlights)
2. [Technology stack](#technology-stack)
3. [Project structure](#project-structure)
4. [Prerequisites](#prerequisites)
5. [Quick start (recommended)](#quick-start-recommended)
6. [Manual local setup](#manual-local-setup)
7. [Demo accounts](#demo-accounts)
8. [Running the tests](#running-the-tests)
9. [API and Swagger](#api-and-swagger)
10. [Database migrations and seed data](#database-migrations-and-seed-data)
11. [Docker](#docker)
12. [Deployment](#deployment)
13. [Security notes](#security-notes)
14. [Demonstration guide](docs/DEMO_GUIDE.md)
15. [Known limitations](#known-limitations)
16. [How to explain OpsPilot AI in an interview](#how-to-explain-opspilot-ai-in-an-interview)

---

## Feature highlights

### Operations

- **Dashboard** with service health, active/critical/resolved incidents, mean resolution time, pending approvals, 14-day incident trend and recent audit activity — all from real API aggregates.
- **Service catalog** with environment, owning team, health, dependencies, related incidents and recent logs. Admins can create, edit and archive services; engineers can run a simulated health check.
- **Incident management** with LOW/MEDIUM/HIGH/CRITICAL severities, a validated `OPEN → INVESTIGATING → MITIGATING → RESOLVED` state machine, assignment, history derived from the audit trail and related logs.
- **Log explorer** with keyword search, service/severity/incident/time-range filters, sorting, pagination and a full log detail view.

### Investigation

- **Deterministic rule engine** (`RULE_BASED_V1`) over the last 72 hours of logs, declared dependencies and historical incidents.
- Six diagnostic rule families: database connection exhaustion, HTTP 5xx spikes, high latency, authentication failures, dependency degradation and memory pressure.
- Transparent scoring: the primary rule score plus up to 15 points of supporting-rule bonus, clamped to 25–95. No match returns a 15% inconclusive result and **no recommendation** instead of inventing a cause.
- Every hypothesis carries cited evidence with type, source, description and weight.

### Controlled actions

- **Allowlisted agent tools** with typed JSON input schemas, server-side validation, role checks, audit logging and measured duration. No shell, no arbitrary code.
- **Human approval workflow**: recommendation → approval request → independent reviewer → approve/reject → one simulated execution → audit record.
- Requesters can never decide their own request; HIGH risk actions require an ADMIN; rejected/expired requests cannot execute; a database unique constraint prevents duplicate execution.
- **Execution history** and an **append-only admin audit trail** filterable by actor, action, entity type and outcome.

### Experience

- Premium dark editorial UI: near-black charcoal, off-white type, electric orange accent, fine grey borders, serif display headings, monospaced telemetry.
- 14 implemented routes with role-aware navigation, protected routes, loading/empty/error states, form validation, toasts and responsive layouts.
- Honest labelling throughout: the header, sidebar and dashboard identify the environment as simulated demo data.

---

## Technology stack

| Layer       | Technology                                                                                                                                               |
| ----------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Frontend    | React 18, TypeScript (strict), Vite 5, Tailwind CSS 3, React Router 6, Axios, Lucide, Recharts, Zod                                                      |
| Backend     | Java 21, Spring Boot 3.5.16, Maven, Spring Web, Spring Data JPA, Spring Security, JJWT 0.12.6, Jakarta Validation, Actuator, DevTools, springdoc OpenAPI |
| Database    | PostgreSQL 16, Flyway migrations                                                                                                                         |
| Tests       | JUnit 5, Mockito, MockMvc, H2 (PostgreSQL mode), Vitest, React Testing Library, Playwright                                                               |
| Engineering | Docker, Docker Compose, GitHub Actions, Vercel, Render, Supabase PostgreSQL                                                                              |

---

## Project structure

```
OpsPilot-AI/
├── backend/
│   ├── src/main/java/com/opspilot/
│   │   ├── agent/              # allowlisted tool registry and tools
│   │   ├── api/                # REST controllers, DTOs, error handling
│   │   ├── config/             # security, OpenAPI, web configuration
│   │   ├── domain/             # JPA entities and enums
│   │   ├── investigation/      # engine abstraction, rules, action catalog
│   │   ├── repository/         # Spring Data repositories
│   │   ├── security/           # JWT filter, principal, handlers
│   │   ├── service/            # business services and transactions
│   │   ├── telemetry/          # metrics
│   │   └── util/
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   ├── application-prod.yml
│   │   └── db/
│   │       ├── migration/      # V1 schema (always runs, including production)
│   │       └── demo/           # V2 idempotent demo seed (never loaded in production)
│   ├── src/test/java/com/opspilot/
│   ├── Dockerfile
│   ├── mvnw / mvnw.cmd
│   └── pom.xml
├── frontend/
│   ├── src/
│   │   ├── components/         # design system, layout, status badges, charts
│   │   ├── context/            # auth and toast providers
│   │   ├── lib/                # API client, types, validation, formatting
│   │   ├── pages/              # 14 routes
│   │   └── test/               # Vitest + RTL suites
│   ├── e2e/                    # Playwright specs
│   ├── package.json
│   ├── vercel.json
│   └── .env.example
├── docs/
│   ├── ARCHITECTURE.md
│   ├── DATABASE_SCHEMA.md
│   ├── API_DOCUMENTATION.md
│   ├── SECURITY.md
│   └── DEPLOYMENT.md
├── .github/workflows/ci.yml
├── docker-compose.yml
├── render.yaml
├── .env.example
├── LICENSE
└── README.md
```

---

## Prerequisites

| Tool                     | Version                             | Check           |
| ------------------------ | ----------------------------------- | --------------- |
| Java JDK                 | 21 (or newer; the build targets 21) | `java -version` |
| Node.js                  | 20 LTS or newer (22 recommended)    | `node -v`       |
| npm                      | 10+                                 | `npm -v`        |
| Docker Desktop or Colima | any recent release                  | `docker info`   |

The Maven Wrapper is committed, so a separate Maven installation is not required. If you prefer a manual PostgreSQL install, PostgreSQL 16 and `psql` are enough; Docker is optional.

---

## Quick start (recommended)

One command starts the complete demo stack: PostgreSQL, the API, the nginx-served frontend and the sample telemetry service.

```bash
# 1. From the project root, create local configuration.
cp .env.example .env
# Edit .env and replace OPSPILOT_JWT_SECRET with a random value:
openssl rand -base64 48

# 2. Build and start every service.
docker compose up --build -d

# 3. Wait for all containers to report healthy.
docker compose ps
curl http://localhost:8080/api/v1/health
curl http://localhost:3000/
```

Open **http://localhost:3000** and sign in with a [demo account](#demo-accounts). The
frontend talks to `/api/v1` on the same origin; nginx proxies that path to the
`backend` container, so no CORS configuration is needed for this path.

The first backend startup runs Flyway migrations `V1` to `V6`. With
`OPSPILOT_SEED_DEMO_DATA=true` the demo seed (`V2`) creates four users, five
services, six incidents, 47 logs, two investigations, four approvals and one
execution; V6 adds a clearly flagged 23-hour metric window for the five demo
services plus demo incident timeline/history rows, so health history is populated
out of the box. With seeding disabled the migrations create an empty schema (no
demo users, services, incidents, organizations, metric samples or timeline rows).

### Enabling sample-service telemetry in Compose

The sample service is started but its telemetry is disabled until it has an
ingestion credential:

1. In the UI: **Services → sample-service → Integration → Create credential** (or
   register a service named `sample-service` first).
2. Copy the `ops_...` key into `.env` as `OPSPILOT_INGESTION_KEY=<key>`.
3. Apply it: `docker compose up -d sample-service`.

The container posts to `http://backend:8080/api/ingestion/v1` over the Compose
network. Check `docker compose logs -f sample-service` for delivery warnings.

Useful commands:

```bash
docker compose logs -f backend      # API logs
docker compose logs -f frontend     # nginx logs
docker compose ps                   # service status
docker compose down                 # stop, keep data
docker compose down -v              # stop and delete the demo database
```

### If you change the Compose defaults

`docker-compose.yml` reads `POSTGRES_*`, `OPSPILOT_JWT_SECRET` and `OPSPILOT_CORS_ALLOWED_ORIGINS` from `.env`. Changing `POSTGRES_PASSWORD` after the volume exists does not change the password inside PostgreSQL. Either keep the original value or remove the volume (`docker compose down -v`) before re-seeding.

---

## Manual local setup

Use this when you prefer a native PostgreSQL installation or want to run the backend from VS Code.

### 1. PostgreSQL

Create a database and user:

```bash
psql -U postgres <<'SQL'
CREATE USER opspilot WITH PASSWORD 'opspilot-local-only';
CREATE DATABASE opspilot OWNER opspilot;
SQL
```

If PostgreSQL is not installed, use the Compose database only:

```bash
docker compose up -d postgres
```

### 2. Backend

```bash
cd backend

export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/opspilot"
export SPRING_DATASOURCE_USERNAME="opspilot"
export SPRING_DATASOURCE_PASSWORD="opspilot-local-only"
export OPSPILOT_JWT_SECRET="$(openssl rand -base64 48)"
export OPSPILOT_CORS_ALLOWED_ORIGINS="http://localhost:5173,http://127.0.0.1:5173"
export OPSPILOT_SEED_DEMO_DATA="true"
export OPSPILOT_BOOTSTRAP_TOKEN="$(openssl rand -base64 36)"

./mvnw spring-boot:run
```

Flyway creates the schema and seeds demo data automatically. The API listens on `http://localhost:8080`. With demo data enabled, sign in with a demo account; on an empty database, open `/register` and use **First-run setup** with `OPSPILOT_BOOTSTRAP_TOKEN` to create the first administrator.

API documentation (Swagger UI at `/swagger-ui.html`) is disabled by default. Set `OPSPILOT_API_DOCS_ENABLED=true` for local development; the specification then requires an ADMIN session. The application refuses to start with both a `prod` profile and API docs enabled.

> Do not put secrets in a committed file. The values above are exported in your shell only. Spring Boot does not read the root `.env` automatically.

### 3. Frontend

```bash
cd frontend
cp .env.example .env.local
npm install
npm run dev
```

Open `http://127.0.0.1:5173`.

### Troubleshooting

| Symptom                                      | Cause / fix                                                                                                              |
| -------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `Cannot reach the OpsPilot API`              | Backend is not running; check `curl http://localhost:8080/api/v1/health`.                                                |
| `Invalid email or password` after 5 failures | Login lockout is active for 15 minutes. Wait, or reset the database.                                                     |
| `Connection refused` from the backend        | PostgreSQL is not up or credentials differ from `SPRING_DATASOURCE_*`.                                                   |
| Flyway validation error                      | The schema was changed outside Flyway. Reset the local database or add a new migration; never edit an applied migration. |
| CORS error in the browser                    | Add your exact frontend origin to `OPSPILOT_CORS_ALLOWED_ORIGINS` and restart the backend.                               |
| Port 5432 already in use                     | Set `POSTGRES_PORT=5433` in `.env`, then use `jdbc:postgresql://localhost:5433/opspilot` for a native backend.           |

---

## Demo accounts

| Role     | Email                   | Password            | Capabilities                                                                  |
| -------- | ----------------------- | ------------------- | ----------------------------------------------------------------------------- |
| ADMIN    | `admin@opspilot.dev`    | `Admin!Demo2026`    | Everything, including users, audit logs and HIGH risk approvals               |
| ENGINEER | `engineer@opspilot.dev` | `Engineer!Demo2026` | Investigate, open incidents, request and review approvals                     |
| ENGINEER | `jordan@opspilot.dev`   | `Engineer!Demo2026` | Second engineer for separation-of-duties demonstrations                       |
| VIEWER   | `viewer@opspilot.dev`   | `Viewer!Demo2026`   | Read-only dashboards, services, incidents, logs, investigations and approvals |

Registration is invitation-only. An administrator invites a teammate from **Settings → Invitations**, choosing ENGINEER or VIEWER; the single-use link is bound to that email address and expires after 72 hours. The very first administrator of an empty installation is created once through **First-run setup** on `/register` using `OPSPILOT_BOOTSTRAP_TOKEN`; bootstrap is refused after the first account exists. Administrators can still add members directly with a temporary password from **Settings → Team access**.

> These are demonstration credentials. Set `OPSPILOT_SEED_DEMO_DATA=false` and remove or rotate every seeded account before exposing the application anywhere public. On a fresh database the flag removes the demo Flyway location entirely; it does not delete demo rows that already exist.

---

## Running the tests

### Backend

```bash
cd backend
./mvnw clean verify
```

- **85 JUnit 5 tests** across 21 test classes. 83 run against H2 in PostgreSQL mode; the 2 `PostgresMigrationTest` tests run when `OPSPILOT_POSTGRES_IT=true`. Coverage includes registration/bootstrap/invitation security, organization-scoped telemetry audit and backfill, API-docs access, the investigation engine and evidence deduplication, JWT behaviour, login lockout, incident transitions, approval and execution rules, ingestion rate limiting, credential revocation, cross-organization isolation, routing/error handling, log/span correlation and the migration chain.
- MockMvc/HTTP integration suites: `OpsPilotApiIntegrationTest` 10, `TelemetryIngestionIntegrationTest` 6, `ApiRoutingTest` 9 (MockMvc), `ApiRoutingContainerTest` 3 (real servlet container), `ApprovalWorkflowIntegrationTest` 4 and `TelemetryCorrelationIntegrationTest` 4.
- Tests use an in-memory H2 database in PostgreSQL compatibility mode; Flyway is disabled there and Hibernate creates the schema. **PostgreSQL migration validation is a separate, real-PostgreSQL test** (`PostgresMigrationTest`, 2 tests) that is skipped unless explicitly enabled.

Validate the full Flyway chain against a real PostgreSQL server (never H2):

```bash
cd backend
OPSPILOT_POSTGRES_IT=true \
OPSPILOT_POSTGRES_IT_URL=jdbc:postgresql://localhost:5432/opspilot \
OPSPILOT_POSTGRES_IT_USER=opspilot \
OPSPILOT_POSTGRES_IT_PASSWORD=opspilot \
./mvnw test -Dtest=PostgresMigrationTest
```

That test resets two PostgreSQL schemas and asserts that the seeded chain applies
`V1 → V2 → V3 → V4 → V5 → V6` and the production chain applies
`V1 → V3 → V4 → V5 → V6`, then checks every expected table, the key constraints,
the seed counts, the synthetic metric flag, demo timeline rows, that the production
schema contains no demo organization or seeded samples, and that a second
`migrate()` is a no-op.

### Frontend

```bash
cd frontend
npm run build     # tsc --noEmit + vite build
npm run lint
npm run test      # Vitest + React Testing Library
```

### Verification performed on this build

| Check                                                   | Result                                                                                                                                                                                                                                                                              |
| ------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `./mvnw clean verify` (H2)                              | 81 tests, 0 failures                                                                                                                                                                                                                                                                |
| Full suite with `OPSPILOT_POSTGRES_IT=true`             | 85 tests, 0 failures (includes 2 real-PostgreSQL migration tests)                                                                                                                                                                                                                   |
| `PostgresMigrationTest` on PostgreSQL 16                | 2 tests, 0 failures                                                                                                                                                                                                                                                                 |
| `npm run build`                                         | passed (TypeScript + Vite)                                                                                                                                                                                                                                                          |
| `npm run lint`                                          | 0 errors, 3 fast-refresh warnings                                                                                                                                                                                                                                                   |
| `npm run test`                                          | 17 tests, 0 failures                                                                                                                                                                                                                                                                |
| Sample service `mvn test`                               | 9 tests, 0 failures                                                                                                                                                                                                                                                                 |
| `docker compose config -q`                              | passed                                                                                                                                                                                                                                                                              |
| Docker images (`backend`, `frontend`, `sample-service`) | all three built                                                                                                                                                                                                                                                                     |
| `docker compose up --build -d`                          | four services healthy; nginx proxies `/api/v1` to the backend                                                                                                                                                                                                                       |
| Errors contract live                                    | unknown path → `404 API_NOT_FOUND`; `DELETE /api/v1/incidents` → `405` + `Allow: GET, POST`                                                                                                                                                                                         |
| PostgreSQL workflow                                     | sample service → ingestion → 2 distinct incidents (4 repeated DB timeouts folded into one, `occurrenceCount=4`) → correlation timeline → investigation (78%) → 5 evidence rows → approval by ADMIN after ENGINEER self-approval was refused → execution `SUCCEEDED` → audit entries |
| Browser                                                 | signed in at `http://localhost:3000`. Health history rendered 294 real metric samples / 9 series; incident evidence rendered 5 observed facts under one inferred hypothesis (78%)                                                                                                   |
| Playwright                                              | 6 tests passed against the Compose frontend (`PLAYWRIGHT_BASE_URL=http://localhost:3000`)                                                                                                                                                                                           |

### End-to-end (Playwright)

Playwright needs the full stack running against a **freshly seeded** database and its Chromium browser installed:

```bash
cd frontend
npx playwright install chromium
npm run e2e
```

The suite mutates the demo data (it opens an incident and approves a pending request). Reset with `docker compose down -v && docker compose up -d` before re-running. Set `PLAYWRIGHT_BASE_URL` if the frontend is not on `http://127.0.0.1:5173`.

---

## API and Swagger

- Base path: `/api/v1`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs` (ADMIN only; disabled by default)
- Swagger UI: `http://localhost:8080/swagger-ui.html` (ADMIN only; disabled by default)
- Enable for local development with `OPSPILOT_API_DOCS_ENABLED=true`; never with a production profile
- Health: `GET http://localhost:8080/api/v1/health` (public)
- Actuator: `http://localhost:8080/actuator/health` (public), `/actuator/info`, `/actuator/metrics` (authenticated; production exposes health only)

Full endpoint reference: [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md).

Example:

```bash
TOKEN=$(curl -s http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@opspilot.dev","password":"Admin!Demo2026"}' | jq -r .accessToken)

curl -s http://localhost:8080/api/v1/dashboard/summary \
  -H "Authorization: Bearer $TOKEN" | jq
```

---

## Database migrations and seed data

- `V1__initial_schema.sql` creates the original 11 tables with foreign keys, unique constraints, CHECK constraints and indexes.
- `V2__seed_demo_data.sql` lives in `db/demo` and is registered as a Flyway location only when `OPSPILOT_SEED_DEMO_DATA=true`. The production profile limits Flyway to `classpath:db/migration`, so a fresh production database never receives demo accounts.
- `V3__organizations_and_telemetry.sql` adds organizations, membership, per-service ingestion credentials, trace-aware log columns, telemetry events, metric samples, incident comments/events and organization-scoped uniqueness; it backfills legacy rows before setting `organization_id NOT NULL`.
- `V4__drop_unused_demo_organization.sql` removes the placeholder organization V3 creates when nothing needed backfilling, so a production schema contains no demonstration data at all.
- `V5__organization_invitations.sql` adds the invitation table (hashed single-use tokens, email, role, expiry, revocation) with organization/user foreign keys and a unique token hash.
- `V6__demo_metric_history_and_incident_timeline.sql` adds `metric_samples.synthetic` (default `false`, so real ingestion is never marked synthetic), seeds a bounded demo metric window for the five demo services only when they have no real samples, and adds demo incident timeline/history rows idempotently.
- Migrations are **versioned and ordered**: `V1 → V2 (demo only) → V3 → V4 → V5 → V6`. Flyway applies each version once; do not replay `V2` by hand against a post-V3 schema (the seed predates the `services.organization_id NOT NULL` constraint). Use `docker compose down -v` for a fresh demo database instead. Applied migrations are forward-only; recovery is a forward fix or a database restore, as described in [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md#9-rollback).
- Passwords are BCrypt hashes with cost 12. Plaintext passwords never appear in the database.

See [docs/DATABASE_SCHEMA.md](docs/DATABASE_SCHEMA.md) for the full data model and ER diagram.

---

## Docker

The Compose stack contains four services on one bridge network:

| Service          | Image                | Port | Notes                                                               |
| ---------------- | -------------------- | ---- | ------------------------------------------------------------------- |
| `postgres`       | `postgres:16-alpine` | 5432 | healthcheck `pg_isready`, persistent volume                         |
| `backend`        | `./backend`          | 8080 | starts after PostgreSQL is healthy; healthcheck on `/api/v1/health` |
| `frontend`       | `./frontend`         | 3000 | nginx serves the SPA and proxies `/api/` to `backend:8080`          |
| `sample-service` | `./sample-service`   | 8090 | posts telemetry to `http://backend:8080/api/ingestion/v1`           |

`frontend` and `sample-service` wait for the backend healthcheck, so `docker compose up` brings the demo up in dependency order.

```bash
docker compose config          # validate the file
docker compose up --build -d   # start all four services
docker compose ps              # all services should report healthy
docker compose logs -f backend
docker compose down            # keep data
docker compose down -v         # delete data
```

Images: the backend and sample service use multi-stage Maven builds (`maven:3.9-eclipse-temurin-21`) → slim JRE, running as an unprivileged `opspilot` user. The frontend builds with `VITE_API_BASE_URL=/api/v1` and serves the static bundle with nginx.

To build images directly:

```bash
docker build -t opspilot-api ./backend
docker build -t opspilot-web ./frontend
docker build -t opspilot-sample ./sample-service
```

---

## Deployment

| Component | Platform | Summary                                                                                  |
| --------- | -------- | ---------------------------------------------------------------------------------------- |
| Frontend  | Vercel   | Vite build, SPA rewrite in `frontend/vercel.json`, set `VITE_API_BASE_URL`               |
| Backend   | Render   | Docker service from `render.yaml` or manual Docker deploy, health check `/api/v1/health` |
| Database  | Supabase | Managed PostgreSQL; use the pooler connection string and keep SSL enabled                |

The complete procedure, environment variable matrix and rollback notes are in [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md). No deployment URLs are hardcoded anywhere in the project.

---

## Security notes

- Stateless JWT authentication (HS256, 30-minute expiry) with a secret that must be at least 32 bytes in production.
- BCrypt cost 12; login lockout after 5 failed attempts for 15 minutes.
- Method-level authorization with `@PreAuthorize`; the frontend route guard is a convenience, never the security boundary.
- Approval enforcement is server-side: independent reviewer, ADMIN for HIGH risk, pending/not-expired checks, allowlisted action, one execution per approval.
- DTOs at every API boundary; JPA entities are never serialized.
- CORS uses an explicit origin allowlist; no wildcard.
- Audit records are written for login success/failure, service and incident changes, investigations, tool calls, approval decisions, executions and denied permissions.
- Errors are consistent JSON and never include stack traces or database detail.

Read [docs/SECURITY.md](docs/SECURITY.md) for the threat model and production checklist.

---

## Sample service and telemetry ingestion

### Sample service startup (macOS)

The sample service is a **separate Maven project without a Maven wrapper**, so it needs Maven (`mvn`) on the PATH – or run it through Compose, which builds it inside a container.

```bash
cd sample-service
OPSPILOT_INGESTION_ENDPOINT=http://localhost:8080/api/ingestion/v1 \
OPSPILOT_INGESTION_KEY=<key from service integration screen> \
mvn spring-boot:run
```

The sample service listens on `http://localhost:8090`. Run its tests with
`cd sample-service && mvn test` (9 tests; requires `mvn`, not `./mvnw`).

Inside Compose no local Maven is needed – use `docker compose up -d sample-service`.

### Service registration and ingestion credential

1. Sign in as an admin.
2. Register a service (Services -> Register service).
3. Open the service -> Integration (or `/services/{id}/integration`).
4. Create an ingestion credential and copy the key (shown once).
5. Configure `OPSPILOT_INGESTION_KEY` in the sample service.

### Failure simulation

```bash
curl -X GET  http://localhost:8090/api/simulate/http-500
curl -X GET  http://localhost:8090/api/simulate/db-timeout
curl -X GET  http://localhost:8090/api/simulate/slow-checkout
curl -X POST http://localhost:8090/api/simulate/invalid-checkout -H 'Content-Type: application/json' -d '{}'
```

### Telemetry ingestion endpoints

- `POST /api/ingestion/v1/logs`
- `POST /api/ingestion/v1/events`
- `POST /api/ingestion/v1/metrics`

Authentication uses the `X-Ingestion-Key` header (raw credential). Credentials are stored as BCrypt hashes.

### Correlation rules

A qualifying error event (severity HIGH or above, or an exception) creates or correlates with an incident for its service and organization.

1. **Trace linkage first.** If the signal carries a trace id that is already attached to an active incident for the same service (within the 30-minute correlation window), the signal is attached to that incident and `occurrenceCount` is _not_ incremented. One failed request that emits both an error log and an error span therefore produces one incident, while both records keep their own message, trace/span ids and incident link.
2. **Fingerprint correlation.** Otherwise, a matching failure fingerprint (service + exception class + normalised message) inside the window increments `occurrenceCount` and attaches the record.
3. **New incident.** Otherwise a new `TELEMETRY` incident is opened.

Every attachment is written to the incident timeline (`TELEMETRY_TRACE_CORRELATED` or `TELEMETRY_CORRELATED`), and the confidence of a diagnosis still depends on the investigation rules – correlation never invents a root cause.

## Known limitations

- **Simulated by design.** No real monitoring agents, message queues or infrastructure APIs are contacted; executions are deterministic simulations.
- **No refresh tokens.** Access tokens live 30 minutes and are stored in `sessionStorage`. Logout is client-side; a stolen token remains valid until expiry. A production system should add rotating refresh tokens, revocation and a denylist.
- **Demo credentials.** Seeded accounts use known passwords. They must be disabled for any public deployment.
- **Telemetry ingestion is HTTP-based.** The sample service posts structured logs, events and metrics to `/api/ingestion/v1/*`; there is no OpenTelemetry Collector or OTLP endpoint in this release.
- **Approval expiration is evaluated lazily** when approvals are listed or fetched; expired requests are persisted as `EXPIRED` on those paths.
- **Frontend bundle** is a single ~845 kB chunk (236 kB gzip). Code-splitting routes is a clear next improvement.
- **Playwright specs** require a running stack and installed browser; they are not part of the default `npm run test` command and are not executed by CI.
- **H2 vs PostgreSQL.** Most backend integration tests use H2 in PostgreSQL mode. The migration chain is validated on real PostgreSQL by `PostgresMigrationTest` (and in CI), but H2 may not reproduce every PostgreSQL planner or type nuance.
- **Demo seed is versioned, not replayable.** `V2` is applied once by Flyway before V3/V4; it must not be re-run manually against a post-V3 schema. Use `docker compose down -v` to rebuild a demo database.
- **Ingestion rate limiting is per process** (an in-memory sliding window keyed by credential). Multi-instance deployments need a shared counter.
- **Investigation is manual.** Telemetry creates and correlates incidents; a human still triggers `POST /incidents/{id}/investigate`. Rule thresholds mean a single error log yields "insufficient evidence" rather than a hypothesis.

---

## How to explain OpsPilot AI in an interview

### 1. What problem does it solve?

OpsPilot models the operational loop of an engineering team: detect degradation, investigate with evidence, propose a remediation, require an independent human decision, execute safely and preserve an audit trail. The interesting engineering is not the dashboard — it is the **state machines, authorization boundaries and deterministic decision support** behind it.

### 2. Why a rule engine instead of an LLM?

The brief required a working product without a paid AI API. A rule engine is also the better engineering answer for this domain: investigations must be **reproducible, explainable and testable**. Each rule evaluates persisted evidence, returns a score and cites the exact log rows or dependency edges it used. Identical inputs produce identical outputs, so the engine has meaningful unit tests and a reviewer can challenge the conclusion. An LLM could later be added behind the `InvestigationEngine` interface as a _summarisation_ layer, while the rules remain the source of evidence.

### 3. How is confidence calculated?

The primary rule's score is combined with up to 15 points for additional matching rules, clamped to 25–95. With no matching rule, the result is an explicit 15% inconclusive finding and no recommendation. This avoids the common failure mode of inventing a root cause because the UI expects one.

### 4. Database design

Twenty tables normalise the domain: users, organizations, memberships, invitations, services, dependency edges, incidents, comments, timeline events, logs, telemetry events, metric samples, ingestion credentials, investigations, evidence, recommendations, approvals, executions and audit logs. `investigation_evidence` stores one row per observation (rule key, weight, hypothesis confidence); the incident view deduplicates repeated observations across investigation runs by fact identity and reports `occurrenceCount`, so evidence is queryable without inflating unique facts. `action_executions` has a **unique constraint on `approval_request_id`**, which makes duplicate execution impossible even under concurrent requests. Statuses are `VARCHAR` + CHECK constraints for portable, explicit enums; foreign keys and targeted indexes protect integrity and query performance.

### 5. Security decisions

- Stateless JWT keeps the API horizontally scalable; short expiry limits the blast radius.
- Authorization is enforced at the method level (`@PreAuthorize`) and rechecked in services for business rules that roles alone cannot express.
- Separation of duties is a **domain invariant**, not a UI hint: `ApprovalService` rejects self-approval and self-rejection and audits the denied attempt.
- HIGH risk approvals require ADMIN; rejected/expired approvals are rejected before execution; execution is transactional and unique-constrained.
- DTOs prevent accidental entity exposure and lazy-loading leaks.
- CORS is an explicit allowlist and Actuator exposure is reduced in production.

### 6. Testing strategy

Layered: pure unit tests for rules and JWT; service tests for workflow invariants with Mockito; MockMvc integration tests with H2 for authentication, RBAC, CRUD and the full approval/execution path; Vitest/RTL for form validation, route guards and status rendering; Playwright for the browser journey. Tests assert **behaviour and rejection paths**, not just happy-path status codes.

### 7. Trade-offs I would call out

- H2 tests are fast but not a substitute for PostgreSQL; CI applies the real migrations and verifies the seed is idempotent.
- A single JWT without refresh/revocation is simple and honest for a demo but insufficient for a bank; the README states the limitation rather than hiding it.
- The frontend is intentionally a single bundle for simplicity; route-level `React.lazy` is the next performance step.
- Approval expiry is enforced on decision and evaluated lazily on reads, which is adequate here but would move to a scheduled job at scale.

### 8. What I would build next

Refresh-token rotation and revocation, SSE/WebSocket incident updates, real log ingestion with retention policies, OpenTelemetry traces, per-tenant isolation, and an LLM summariser behind the existing engine abstraction that cannot introduce uncited claims.

---

## License

MIT — see [LICENSE](LICENSE).
