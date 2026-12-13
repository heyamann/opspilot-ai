# OpsPilot AI — Final Acceptance Report

**Date:** 5 December 2026  
**Scope:** Phase 3 acceptance audit — fresh installation, invitation/bootstrap security, migrations, telemetry, role journeys, technical checks  
**Result:** **PASS** (Phase 4 follow-up, 5 December 2026)

All critical workflows, authorization boundaries, migration paths and telemetry paths were verified against running code and PostgreSQL. The single condition from the initial audit — telemetry-created incidents missing from organization-scoped history because their audit row had no organization id — was fixed and verified in Phase 4. See [FINAL_FIX_REPORT.md](FINAL_FIX_REPORT.md) for the root cause, code changes, backfill counts and regression tests. Documentation drift found during the audit was corrected in Phase 3.

---

## 1. Verdict and rationale

| Area                                                                 | Result                                        |
| -------------------------------------------------------------------- | --------------------------------------------- |
| Fresh install on an empty PostgreSQL database                        | Pass                                          |
| Invitation and bootstrap security                                    | Pass                                          |
| Migration integrity V1–V6                                            | Pass                                          |
| Telemetry ingestion, correlation, deduplication, synthetic labelling | Pass                                          |
| ADMIN / ENGINEER / VIEWER journeys (API + UI)                        | Pass                                          |
| Technical checks (tests, build, lint, Docker, Playwright)            | Pass                                          |
| Audit completeness for telemetry-created incidents                   | **Pass — fixed in Phase 4, see §10.1**        |
| Documentation accuracy                                               | Failed initially; corrected during this phase |

The Phase 4 fix derives the tenant from the ingestion credential's service instead of relying on an absent user principal, adds an idempotent startup backfill for historical rows, and introduces regression tests for tenant visibility and ambiguous ownership. The working database was repaired (14 rows corrected; 79 legitimately unresolved at final check, mostly historical AUTH rows and test failed-login attempts), and the live UI now shows the telemetry creation entry for INC-1007.

---

## 2. Method and environment

- Host: macOS, Java 26.0.2 runtime (project targets Java 21), Node 22.23.2, npm 10.9.8, Docker 29.7.2, Compose 5.4.0.
- Existing stack left running and untouched: `opspilot-api` (8080), `opspilot-web` (3000), `opspilot-postgres` (5432), `opspilot-sample` (8090).
- Fresh-install tests used disposable databases inside the existing PostgreSQL container. **The working database was not dropped or reset.**
  - `opspilot_acceptance` — demo seed, API on 8081, Vite UI on 5174, sample service on 8091.
  - `opspilot_bootstrap` — empty production-style install, API on 8082.
  - `opspilot_shorttoken` — startup validation failure test.
  - `opspilot_notoken` — bootstrap-disabled test, API on 8083.
- All temporary processes (8081, 8082, 8083, 8091, 5174) were stopped after the audit. The four-service Compose stack was left healthy.
- No code, UI, migration or test was changed in this phase. Documentation files were corrected where they contradicted verified behaviour (§11).

---

## 3. Fresh installation and reproducibility

### 3.1 Documented prerequisites

| Requirement                   | Documented                         | Verified                                                                            |
| ----------------------------- | ---------------------------------- | ----------------------------------------------------------------------------------- |
| Java 21+                      | `README.md` toolchain table        | `java -version` = 26.0.2; `pom.xml` `java.version=21`; Docker images use Temurin 21 |
| Node 20 LTS+ (22 recommended) | `README.md`                        | Node 22.23.2 / npm 10.9.8                                                           |
| Docker + Compose              | `README.md`, `docs/DEPLOYMENT.md`  | Docker 29.7.2, Compose 5.4.0                                                        |
| PostgreSQL 16                 | `README.md`, `docs/DEPLOYMENT.md`  | container reports PostgreSQL 16                                                     |
| Environment variables         | `.env.example`, README, DEPLOYMENT | complete for local, demo and production; bootstrap/docs variables added to docs     |

No undocumented manual database step was required. Schema creation, demo seeding and the empty production schema are all automatic through Flyway.

### 3.2 Fresh demo install

Commands (representative):

```bash
docker exec opspilot-postgres createdb -U opspilot opspilot_acceptance
java -jar backend/target/opspilot-api.jar \
  --server.port=8081 \
  --spring.datasource.url=jdbc:postgresql://localhost:5432/opspilot_acceptance \
  --spring.datasource.username=opspilot \
  --spring.datasource.password=opspilot-local-only \
  --opspilot.jwt.secret=acceptance-only-jwt-secret-0123456789abcdef \
  --opspilot.seed.demo-data=true \
  --opspilot.bootstrap-token=acceptance-bootstrap-token-0123456789abcdef
```

Result:

- `GET /api/v1/health` → `200`, `status: UP`, `database: UP`.
- Flyway applied `V1, V2, V3, V4, V5, V6`; `flyway_schema_history` has 6 successful rows and no failed row.
- Initial seed (before acceptance test data was added): 4 users, 5 services, 6 incidents, 47 logs, 2 investigations, 4 approvals, 1 execution, 12 audit rows.
- V6 added 1,395 synthetic demo metric samples (279 per demo service) and demo incident timeline/history rows.
- Demo accounts signed in; dashboard, services, incidents, investigations, approvals, audit and settings rendered.
- Empty states still rendered for entities without data (e.g. no pending approvals, no investigations for a new incident).

### 3.3 Fresh production-style install (no seed, no demo users)

```bash
docker exec opspilot-postgres createdb -U opspilot opspilot_bootstrap
java -jar backend/target/opspilot-api.jar \
  --server.port=8082 \
  --spring.datasource.url=jdbc:postgresql://localhost:5432/opspilot_bootstrap \
  --spring.datasource.username=opspilot \
  --spring.datasource.password=opspilot-local-only \
  --opspilot.jwt.secret=acceptance-only-jwt-secret-0123456789abcdef \
  --opspilot.seed.demo-data=false \
  --opspilot.bootstrap-token=acceptance-bootstrap-token-0123456789abcdef
```

Result:

- Flyway applied `V1, V3, V4, V5, V6` — **V2 was not discovered**.
- `users`, `organizations`, `metric_samples` and `incident_events` were all 0.
- `GET /api/v1/auth/registration` → `{"bootstrapAvailable":true,"invitationRequired":true}`.
- No manual schema changes required.

### 3.4 Bootstrap disabled (no token configured)

`opspilot_notoken` started on 8083 without `OPSPILOT_BOOTSTRAP_TOKEN`:

- `GET /api/v1/auth/registration` → `{"bootstrapAvailable":false,"invitationRequired":true}`.
- `POST /api/v1/auth/bootstrap` → `403 BOOTSTRAP_DISABLED` with the message that the server variable must be set.

### 3.5 Short bootstrap token

Starting with a token shorter than 32 characters exited with status 1:

```
java.lang.IllegalStateException: OPSPILOT_BOOTSTRAP_TOKEN must be at least 32 characters when set
```

This is fail-fast validation before the HTTP port opens; no partially started instance was observed.

### 3.6 Frontend and sample service

- Frontend: `npm run dev -- --host 127.0.0.1 --port 5174` → Vite ready, UI loaded against API 8081.
- Sample service: `OPSPILOT_INGESTION_ENDPOINT=http://localhost:8081/api/ingestion/v1 OPSPILOT_INGESTION_KEY=<created-key> SAMPLE_SERVICE_NAME=acceptance-telemetry SAMPLE_SERVICE_PORT=8091 java -jar sample-service/target/sample-service.jar` → started, registered as service id 6, emitted real logs, traces and metrics.
- Docker: `docker compose build` built `opspilot-ai-backend`, `opspilot-ai-frontend` and `opspilot-ai-sample-service`; `docker compose ps` reports all four services **healthy**.

**Test limitation:** a brand-new Compose volume was not created because the project's Compose file maps fixed host ports already used by the working stack. Fresh-database behaviour was instead verified with the same packaged jar against three empty databases, and the Compose stack itself was verified live with four healthy containers.

---

## 4. Invitation and bootstrap security

All checks were executed against the running APIs; expected error codes were asserted from response bodies, not inferred.

### 4.1 Bootstrap

| Scenario                                  | Expected                      | Observed                                                |
| ----------------------------------------- | ----------------------------- | ------------------------------------------------------- |
| Invalid token on empty installation       | 403 `BOOTSTRAP_TOKEN_INVALID` | 403 `BOOTSTRAP_TOKEN_INVALID`                           |
| Missing token field                       | 400 validation                | 400 `VALIDATION_FAILED`                                 |
| Valid token on empty installation         | 201 ADMIN                     | 201, ADMIN, organization created                        |
| Repeated bootstrap after success          | 409                           | 409 `BOOTSTRAP_ALREADY_COMPLETED`                       |
| Token variable absent                     | 403 `BOOTSTRAP_DISABLED`      | 403 `BOOTSTRAP_DISABLED`                                |
| Token shorter than 32 chars               | startup failure               | exit 1 with explicit message                            |
| Demo database already contains users/orgs | bootstrap not offered         | `/auth/registration` reports `bootstrapAvailable:false` |

### 4.2 Invitations

| Scenario                             | Expected                        | Observed                                                                                                            |
| ------------------------------------ | ------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| Valid invitation                     | 201 VIEWER                      | 201, joins inviting organization only                                                                               |
| Wrong email                          | 403 `INVITATION_EMAIL_MISMATCH` | 403                                                                                                                 |
| Invalid token                        | 400 `INVITATION_INVALID`        | 400                                                                                                                 |
| Reused token                         | 409 `INVITATION_ALREADY_USED`   | 409                                                                                                                 |
| Revoked token                        | 400 `INVITATION_REVOKED`        | 400                                                                                                                 |
| Expired token                        | 400 `INVITATION_EXPIRED`        | 400                                                                                                                 |
| Invitation created by VIEWER         | 403                             | 403                                                                                                                 |
| Organization created by VIEWER       | 403                             | 403                                                                                                                 |
| Invitation from another organization | not usable / not listed         | covered by `invitationsAreScopedToTheAdministratorsOrganization`; not re-driven through the live single-session API |
| Token storage                        | hash only                       | stored `token_hash` length 64; raw token absent                                                                     |
| Token logging                        | no raw token                    | `grep -c` of raw token in backend log = 0                                                                           |

Additional verified properties:

- Invitation acceptance cannot choose a role or organization; the server binds both from the invitation.
- Invited VIEWER could not invite or create an organization.
- A member's `organization_members` row is scoped to the invitation's organization; cross-organization access returned 403/404 in the API matrix.
- ADMIN can create a second organization; `users.organization_id` then points at the new organization while previous membership rows remain. This is an active-organization model, not privilege escalation. The UI has no organization switcher (documented limitation).

---

## 5. Database and migration integrity

### 5.1 Chains

`PostgresMigrationTest` was run with a real PostgreSQL 16 server as part of `mvn verify`:

- Demo chain: `V1 → V2 → V3 → V4 → V5 → V6` applied in order; all tables, constraints and seed counts asserted.
- Production chain: `V1 → V3 → V4 → V5 → V6` applied in order; no demo organization, no demo users, no synthetic samples.
- A second `migrate()` is a no-op; no duplicate version rows.
- `metric_samples.synthetic` exists as `boolean NOT NULL DEFAULT false`.
- 2 tests, 0 failures.

### 5.2 Existing database preservation

The working database (8080) already contained users, two organizations, incidents, investigations and telemetry before V5/V6 existed. After applying the current code and restarting:

| Check                                | Result                                                                                                                                                                    |
| ------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Flyway history                       | 6 versions, max rank 6, all success                                                                                                                                       |
| Users / organizations                | 5 / 2 (later 17 incidents / 18 investigations / 22,017 samples after Playwright added test data)                                                                          |
| Existing incident and telemetry rows | preserved; no reset or reseed                                                                                                                                             |
| Restart                              | counts unchanged apart from deliberate test additions                                                                                                                     |
| Constraints present                  | `uk_users_email`, `uk_organizations_slug`, `uk_organization_members_pair`, `uk_organization_invitations_token`, `uk_incidents_reference`, `uk_action_executions_approval` |
| Applied migration files              | not edited                                                                                                                                                                |

The acceptance database's counts grew during testing (users, incidents, investigations, approvals, executions, samples); those additions are test evidence and were intentionally retained.

### 5.3 Rollback / recovery

`docs/DEPLOYMENT.md` §9 documents forward-only migrations, restoring a backup for a bad migration, rotating leaked secrets and removing accidental demo rows. It was reviewed and retained; no down-migrations exist, which is correctly stated.

---

## 6. Telemetry correctness

Using the real sample service (no mocks, no paid AI):

| Check                                             | Observed                                                                                                                          |
| ------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| Ingestion authenticated with a service credential | accepted; credential revocable                                                                                                    |
| Logs and traces stored                            | 3 trace ids, 2 logs each, all linked to the created incident                                                                      |
| Trace correlation                                 | 6 `TELEMETRY_TRACE_CORRELATED` timeline events                                                                                    |
| Incident creation                                 | one `INC-1007`, `source=TELEMETRY`                                                                                                |
| Deduplication                                     | 3 simulated DB timeouts → `occurrenceCount=3`, one incident, not three                                                            |
| Timeline                                          | `TELEMETRY_INCIDENT_CREATED`, `TELEMETRY_CORRELATED`, trace events                                                                |
| Real sample flag                                  | 50 real samples, `syntheticSampleCount=0`                                                                                         |
| Demo history flag                                 | 279 samples for demo service 1, all `synthetic=true`                                                                              |
| UI labelling                                      | demo service shows "synthetic/demo history"; acceptance service does not                                                          |
| Investigation                                     | `RULE_BASED_V1`, 76% confidence, 5 unique evidence facts from 10 stored observations, each fact reported with `occurrenceCount=2` |
| Empty states                                      | services and incidents without telemetry show empty charts/history without errors                                                 |

The investigation engine is deterministic and rule-based (`RULE_BASED_V1`). It was not described or presented as an LLM or machine-learning system.

**Known UX limitation:** trace viewing is per log row, not a span tree; correlation is by trace id.

---

## 7. Role-based journeys

### 7.1 API authorization matrix

| Endpoint / action         | ADMIN                      | ENGINEER                      | VIEWER |
| ------------------------- | -------------------------- | ----------------------------- | ------ |
| Users list / role change  | 200                        | 403                           | 403    |
| Audit logs                | 200                        | 403                           | 403    |
| Approvals list (read)     | 200                        | 200                           | 200    |
| Executions list           | 200                        | 200                           | 403    |
| Create incident           | 201                        | 201                           | 403    |
| Run investigation         | 200                        | 200                           | 403    |
| Invite user               | 201                        | 403                           | 403    |
| Create organization       | 200                        | 403                           | 403    |
| Approve own request       | —                          | 403 `SELF_APPROVAL_FORBIDDEN` | 403    |
| Approve another's request | 200 + execution            | 200 (non-HIGH)                | 403    |
| Repeat decision           | 409 `APPROVAL_NOT_PENDING` | 409                           | —      |

Approval/execution integrity:

- ENGINEER requested an action; self-approval was refused and audited.
- ADMIN approval auto-executed exactly once (`action_executions` row count = 1).
- A second approval returned `409 APPROVAL_NOT_PENDING`.
- Audit rows: request, denied self-decision, approval, execution.

### 7.2 Browser journeys

31/31 scripted browser checks passed against the fresh API and UI, covering:

- Login, logout, invalid-credential message.
- ADMIN dashboard, services, incidents, investigations, approvals, executions, audit, settings.
- ENGINEER cannot see audit/users; can investigate and request approval.
- VIEWER read-only: cannot create incidents, investigate, approve or open restricted routes.
- Invitation-only register screen and first-run setup visibility.
- Organization panel renders name and slug, explicitly read-only.
- Demo data labelled synthetic; evidence wording is "observed" facts under inferred hypotheses.
- Trace detail panel, incident-not-found state, mobile 390 px layout without horizontal overflow.
- Navigation across all routes; no broken links.

The only console/network errors were deliberate probes of `/incidents/999999` (404) used to verify the not-found state.

Test-side changes on the disposable database: one user was temporarily promoted to ADMIN to approve and then restored to ENGINEER; incidents, investigations, approvals, an execution and telemetry were added. No audit evidence or demo rows were deleted.

---

## 8. Technical verification

| Check                                | Command                                                                                                                                                                                                       | Result                                                                                               |
| ------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| Backend clean verify + PostgreSQL IT | `OPSPILOT_POSTGRES_IT=true OPSPILOT_POSTGRES_IT_URL=jdbc:postgresql://localhost:5432/opspilot OPSPILOT_POSTGRES_IT_USER=opspilot OPSPILOT_POSTGRES_IT_PASSWORD=opspilot-local-only ./mvnw -B -o clean verify` | **85 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS** (Phase 4)                               |
| Frontend unit tests                  | `npm test`                                                                                                                                                                                                    | **17 tests in 5 files, all passed**                                                                  |
| ESLint                               | `npm run lint`                                                                                                                                                                                                | **0 errors, 3 `react-refresh/only-export-components` warnings**                                      |
| TypeScript + production build        | `npm run build`                                                                                                                                                                                               | **passed** (Vite chunk-size advisory only)                                                           |
| Sample-service tests                 | `backend/mvnw -B -o -f sample-service/pom.xml test`                                                                                                                                                           | **9 tests, 0 failures**                                                                              |
| Playwright against Compose UI        | `PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000 npx playwright test`                                                                                                                                               | **6 tests passed** (auth, role restriction, invalid login, investigation, approval, execution/audit) |
| Docker images                        | `docker compose build`                                                                                                                                                                                        | backend, frontend, sample-service built                                                              |
| Compose health                       | `docker compose ps`                                                                                                                                                                                           | all four services **healthy**                                                                        |
| Full workflow                        | live API + UI                                                                                                                                                                                                 | telemetry → incident → investigation → approval → execution → audit verified                         |

### 8.1 Source hygiene

- No hardcoded external service URLs in frontend/backend source (only localhost defaults for development).
- `.env.example` contains placeholders, not real secrets.
- Demo passwords appear only in seeded demo data, the demo login helper and Playwright fixtures; this is intentional and documented.
- No `TODO`, `FIXME`, empty click handlers, `href="#"` or fake "coming soon" controls were found in `frontend/src`.
- No unimplemented button is presented as functional.

### 8.2 Log noise

`GET /api/v1/dashboard/summary` and `GET /api/v1/investigations` can log `AsyncRequestNotUsableException: ... Broken pipe` at ERROR when the browser navigates away mid-request (observed during Playwright navigation). The response is already being streamed to a disconnected client; this is harmless but should be logged at DEBUG/ignored for `ClientAbortException`-style failures. It is not an API failure.

---

## 9. Product limitations (unchanged, documented)

1. **Manual invitation delivery** — the API returns a one-time link/token; there is no email provider. The administrator must deliver it.
2. **Evidence identity is semantic** — deduplication compares rule-derived fact identity across runs; two genuinely different observations that normalise to the same fact string would be merged. Counts are exposed so this is visible.
3. **Per-log trace view** — traces are correlated by trace id on log rows; no full span tree or waterfall.
4. **No server-side logout revocation** — logout discards the client token and writes an audit row; a stolen token remains valid until expiry (30 minutes by default).
5. **Organization information is read-only** — name/slug are displayed but cannot be edited; there is no organization switcher when a user belongs to more than one organization.
6. **Single active organization per user** — `users.organization_id` is the active tenant; membership rows retain history. The UI does not expose switching.

---

## 10. Remaining defects

### 10.1 Telemetry incidents missing from incident history — **FIXED in Phase 4**

**Root cause:** `AuditService.record` resolved the organization only from `TenantContext` (the authenticated Spring Security principal). Ingestion is authenticated by `IngestionAuthenticationFilter` with a service credential stored as a request attribute, which deliberately does not create a user principal. The telemetry audit write therefore saw `optionalOrganizationId() == null` and stored `organization_id = NULL`.

**Fix:** `AuditService` now supports an explicit, server-derived organization (`recordForOrganization`) and falls back to the known actor's persisted organization when no principal is present. `IncidentCorrelationService` passes the organization of the credential-owned service; registration and bootstrap pass the invitation/bootstrap organization. No request field can supply an organization.

**Data repair:** `AuditOrganizationBackfillService` fills NULL organization ids from incidents, services, approvals, executions, investigations and organizations, and runs idempotently after startup. It never guesses for AUTH/TOOL/USER rows with no unambiguous entity relationship. On the working database the first run corrected **14** rows (8 incidents, 1 service, 3 approvals, 1 execution, 1 investigation); a second startup corrected **0** and reported **78** unresolved rows (historical AUTH events, tool-key rows and one user row).

**Verification:** INC-1007 now displays "Incident Created From Telemetry" in the incident history, the organization-scoped audit page includes all telemetry incidents, and a fresh telemetry run created INC-1018 with the correct organization. Integration tests cover the scoped write, same-tenant visibility, cross-tenant invisibility, idempotent backfill, metadata preservation and ambiguous ownership. See [FINAL_FIX_REPORT.md](FINAL_FIX_REPORT.md).

### 10.2 Minor items

- Broken-pipe logging described in §8.2.
- README route count and a few descriptive counts are approximate; test and migration counts were corrected in this phase.
- A brand-new Compose volume was not exercised (see §3.6 test limitation).

No critical security, authorization, migration, data-loss or telemetry-correctness defect was found.

---

## 11. Documentation corrections made during this phase

Documentation contradicted verified behaviour and would have misled a deployer, so the following were corrected (no code changed):

| File                      | Correction                                                                                                                                                                                                                                                       |
| ------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `docs/SECURITY.md`        | Registration is invitation-only, not public VIEWER self-registration; documented bootstrap token; API docs are ADMIN-only and disabled by default (not public Swagger); production checklist now uses bootstrap, not SQL role promotion; Flyway versions updated |
| `docs/DEPLOYMENT.md`      | V1–V6 migration list and expected rows; V5/V6 descriptions; bootstrap as the first-admin path; new `OPSPILOT_BOOTSTRAP_TOKEN` / `OPSPILOT_API_DOCS_ENABLED` variables; post-deploy checks corrected                                                              |
| `README.md`               | Spring Boot 3.5.16; V1–V6 chains; 85 tests / 21 classes (after the Phase 4 regression tests); 20 tables; V6 synthetic metric and timeline description; evidence `occurrenceCount` semantics; V5/V6 migration notes; rollback link                                |
| `docs/ARCHITECTURE.md`    | 83-test verification row; `V1→V6`; API docs marked ADMIN-only/off by default                                                                                                                                                                                     |
| `docs/DATABASE_SCHEMA.md` | V3–V6 migration rows; invitation hash storage; synthetic flag and V6 demo scope                                                                                                                                                                                  |
| `docs/DEMO_GUIDE.md`      | 83 backend tests including PostgreSQL IT                                                                                                                                                                                                                         |

Historical reports (`docs/PRODUCT_READINESS_AUDIT.md`, `docs/PRODUCT_READINESS_FIX_REPORT.md`) were left untouched as audit evidence.

---

## 12. Recommended next actions

1. Downgrade or suppress broken-pipe logging for disconnected clients.
2. Exercise a completely fresh `docker compose up --build -d` on a new volume or alternate port mapping and repeat the health/landing checks (current stack was verified, but not a new volume).
3. Optional hardening: server-side token revocation/refresh, organization switcher, email delivery for invitations, full span-tree trace view.
4. Optional data repair: backfill historical AUTH/USER rows from their actor's current organization only if the deployment accepts that historical membership can change; the safe default leaves them unresolved.

---

## 13. Evidence

- Logs: `/tmp/opspilot-fresh-backend.log`, `/tmp/opspilot-bootstrap-backend.log`, `/tmp/opspilot-notoken.log`, `/tmp/opspilot-shorttoken.log`, `/tmp/opspilot-sample-acceptance.log`, `/tmp/opspilot-vite-5174.log`, `/tmp/acceptance-backend-verify.log`, `/tmp/acceptance-docker-build.log`.
- Browser acceptance script output: 31/31 checks (temporary script `/tmp/acceptance-ui.cjs`); existing screenshots remain in `audit-screenshots/`.
- Database evidence: `opspilot_acceptance`, `opspilot_bootstrap`, `opspilot_shorttoken`, `opspilot_notoken`; working database `opspilot` preserved.
- Playwright: 6/6 against `http://127.0.0.1:3000`.

No commit, ZIP, upload or deployment was performed.

### Phase 4 evidence (audit visibility fix)

- Backend verification: 85 tests, 0 failures (`/tmp/phase4-backend-verify.log`).
- Backfill startup logs: 14 corrected / 77 unresolved on first run; 0 corrected / 78 unresolved on the next restart (`docker logs opspilot-api`).
- Live checks: INC-1007 history entry rendered in the UI; INC-1018 created by three repeated telemetry failures with organization 1; organization-scoped audit API returned 8 telemetry creation entries.
- Frontend 17 tests, sample service 9 tests, Playwright 6 tests (fresh disposable seed), all passing; all four Compose services healthy after the API rebuild.
- Bootstrap regression caught during Phase 4: scoping the audit row to an organization created in the same transaction initially caused a foreign-key failure and `500`. The write was moved to an after-commit callback; a fresh production-style bootstrap now returns `201` and writes one correctly scoped `BOOTSTRAP_ADMIN_CREATED` row.
