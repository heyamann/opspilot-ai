# OpsPilot AI — Demonstration Guide

This guide walks through the complete product workflow using the seeded demonstration data and the instrumented sample service.

## Prerequisites

- Docker Desktop or Colima running.
- No local Node/Java needed for the Compose path (the frontend and sample service are built in containers).
- A freshly seeded database: `docker compose down -v && docker compose up --build -d`.

## 1. Start OpsPilot

```bash
cd /Users/aman/Desktop/OpsPilot
cp .env.example .env
# edit OPSPILOT_JWT_SECRET
openssl rand -base64 48
docker compose up --build -d
docker compose ps
curl http://localhost:8080/api/v1/health
curl http://localhost:3000/
```

Open http://localhost:3000 and sign in as `admin@opspilot.dev` / `Admin!Demo2026`. The
frontend is served by nginx, which proxies `/api/` to the `backend` container.

For frontend development with hot reload, run `cd frontend && npm run dev` instead and
open http://127.0.0.1:5173 (the Vite dev server talks to `http://localhost:8080`).

## 2. Start the sample service

Register a service in OpsPilot (Services -> Register service, environment DEVELOPMENT), open it -> Integration, create an ingestion credential and copy the key (shown once).

**Compose (recommended):** add the key to `.env` and recreate just the sample service – it
posts to `http://backend:8080/api/ingestion/v1` on the Compose network.

```bash
echo "OPSPILOT_INGESTION_KEY=<paste key>" >> .env
docker compose up -d sample-service
docker compose logs -f sample-service
```

**Native:** the sample service has no Maven wrapper, so it needs `mvn` installed.

```bash
cd /Users/aman/Desktop/OpsPilot/sample-service
OPSPILOT_INGESTION_ENDPOINT=http://localhost:8080/api/ingestion/v1 \
OPSPILOT_INGESTION_KEY=<paste key> \
mvn spring-boot:run
```

Verify http://localhost:8090/health returns UP.

## 3. Generate a failure

```bash
curl -s http://localhost:8090/api/simulate/db-timeout
curl -s http://localhost:8090/api/simulate/http-500
```

## 4. Verify telemetry reached OpsPilot

Sign in, open Logs, filter by the registered service. Confirm new log rows with trace IDs. Open Incidents; a telemetry-created incident (INC-xxxx) should appear with source TELEMETRY.

## 5. Run an investigation

Open the incident, click Run investigation. Review the hypotheses, cited evidence, related logs, metrics and recommended actions. Inspect investigation history under Investigations.

## 6. Request approval

From an investigation, click Request approval on a recommended action, choose a justification. Sign in as a different engineer (jordan@opspilot.dev) or admin to approve. The original requester cannot approve their own request; a VIEWER cannot approve.

## 7. Execute and audit

After approval, execute the simulated action. View Executions and Audit logs. Confirm a single execution row and an audit entry. Repeating the decision returns 409.

## Verification

- Backend: `cd backend && OPSPILOT_POSTGRES_IT=true ./mvnw clean verify` (85 tests, including the 2 real-PostgreSQL migration tests).
- Sample service: `cd sample-service && mvn clean verify` (9 tests).
- Frontend: `cd frontend && npm run build && npm run test` (17 tests).
- E2E: `cd frontend && npx playwright install chromium && npm run e2e`.

## Known limitations

See README.md "Known limitations". All executions are simulations; no real infrastructure is modified.
