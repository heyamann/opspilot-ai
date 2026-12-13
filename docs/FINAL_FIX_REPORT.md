# OpsPilot AI — Audit Visibility Fix Report

**Date:** 5 December 2026  
**Scope:** Phase 4 — fix the audit-visibility condition from the final acceptance report  
**Result:** Fixed and verified. The project now meets the acceptance criteria for organization-scoped audit history.

---

## 1. Root cause

The write path was:

```
IngestionAuthenticationFilter (service credential, request attribute only)
  → TelemetryIngestionService
  → IncidentCorrelationService.correlate(...)
  → AuditService.record(...)
  → audit_logs.organization_id
```

`IngestionAuthenticationFilter` deliberately authenticates `/api/ingestion/**` with a service credential and stores the authenticated service in a request attribute; it does **not** create a Spring Security `Authentication` principal. `AuditService.record` resolved the tenant only through `TenantContext` → `CurrentUser` → `SecurityContextHolder`. With no principal, `optionalOrganizationId()` returned `null`, so every telemetry-created incident audit row was written with `organization_id = NULL`.

`AuditService.entityHistory` and `AuditService.search` are organization-scoped. A `NULL` row therefore:

- did not appear in the incident's “Incident history” panel (INC-1007 showed “No history yet”);
- did not appear in the ADMIN audit page;
- was not exposed to another tenant, because the row was hidden rather than shown to the wrong organization.

The same gap affected registration/bootstrap audit rows (written before a principal exists) and login audit rows. Historical rows from before the V3 organization migration also had `NULL` organization ids because V3 added the column but never backfilled `audit_logs`.

---

## 2. Code fix

### 2.1 Explicit, trusted organization for system writes

`backend/src/main/java/com/opspilot/service/AuditService.java`

- Added `recordForOrganization(Long organizationId, …)` for internal workflows with no user principal.
- `record(…)` now falls back to the known actor's persisted organization when the security context has no tenant. This covers login, logout and password audit rows without trusting any request field.
- Both paths share one persistence routine; action names, actor snapshot, details and timestamps are unchanged.
- The organization is never read from a request body, query parameter or header.

`backend/src/main/java/com/opspilot/repository/UserRepository.java`

- Added `findOrganizationIdById` for the actor fallback.

`backend/src/main/java/com/opspilot/service/IncidentCorrelationService.java`

- The telemetry creation audit now calls `recordForOrganization(service.getOrganizationId(), …)`.
- The organization comes from the authenticated ingestion credential's service, which `TelemetryIngestionService.requireService` already scopes to the credential's organization.
- Existing audit action `INCIDENT_CREATED_FROM_TELEMETRY`, actor `telemetry:<service>`, details format and IP marker `ingestion` are unchanged.

`backend/src/main/java/com/opspilot/service/AuthService.java`

- Invitation acceptance passes the invitation's organization explicitly.
- First-run bootstrap registers a `TransactionSynchronization.afterCommit` callback: the organization and user must commit before the separate audit transaction inserts its foreign-key reference. Without this, bootstrap returned `500` because the audit transaction could not see the uncommitted organization. The callback keeps the existing “audit failures never crash the caller” behaviour and leaves the bootstrap transaction boundaries unchanged.

No schema change was required: `audit_logs.organization_id` already existed and is nullable.

### 2.2 Transactional behaviour

Audit writes remain `REQUIRES_NEW`, as before: a failed audit never crashes the business operation, and a later rollback of the incident transaction does not erase the audit attempt. Incident creation and its audit record therefore remain consistent in normal operation but are intentionally not one atomic transaction; this is the pre-existing audit design and was not changed.

Bootstrap is the one case where the referenced organization is created in the same request. Its audit write is deferred until after commit, so the organization foreign key exists and the endpoint still returns `201` with a correctly scoped audit row.

---

## 3. Backfill

New files:

- `backend/src/main/java/com/opspilot/service/AuditOrganizationBackfillService.java`
- `backend/src/main/java/com/opspilot/service/AuditOrganizationBackfillRunner.java`

The repair updates only rows where `organization_id IS NULL` and ownership is unambiguous from a row relationship:

| Entity type     | Derived from                                                                                        |
| --------------- | --------------------------------------------------------------------------------------------------- |
| `INCIDENT`      | `incidents.organization_id`                                                                         |
| `SERVICE`       | `services.organization_id`                                                                          |
| `APPROVAL`      | `approval_requests.incident_id → incidents.organization_id`                                         |
| `EXECUTION`     | `action_executions.approval_request_id → approval_requests.incident_id → incidents.organization_id` |
| `INVESTIGATION` | `investigations.incident_id → incidents.organization_id`                                            |
| `ORGANIZATION`  | `organizations.id`                                                                                  |

Deliberately **not** modified:

- `AUTH` rows where the user/tenant at event time cannot be reconstructed safely (including failed logins for unknown emails and blocked attempts).
- `TOOL` rows, whose `entity_id` is a tool key, not a row id.
- `USER` rows, where the user's active organization may have changed since the event.
- Any row whose entity id does not resolve to exactly one organization.

Running the repair is idempotent because every statement is guarded by `organization_id IS NULL` and an `EXISTS` check. It runs after startup via `ApplicationRunner` and can be disabled with `opspilot.audit.backfill-on-startup=false`. A failure is logged and does not prevent startup.

### 3.1 Working-database result

First run after the fixed API started:

```
Audit organization backfill: corrected 8 incident, 1 service, 3 approval,
1 execution, 1 investigation and 0 organization row(s); 77 row(s) remain unresolved
```

- **14 records corrected.**
- **77 records unresolved** at that point, all without an unambiguous incident/service relationship.
- A subsequent restart reported **0 corrected / 78 unresolved**; the extra unresolved row was an intentionally unscoped failed-login audit created by later testing.
- The final query after all verification reported **79 unresolved** (76 `AUTH`, 2 `TOOL`, 1 `USER`), all intentionally left untouched; every additional unresolved row came from failed-login or unknown-actor test traffic.

No audit row was deleted, no timestamp/action/details were rewritten, and explicitly scoped rows were left untouched.

---

## 4. Regression tests

`backend/src/test/java/com/opspilot/api/TelemetryCorrelationIntegrationTest.java`

- `telemetryIncidentAuditIsOrganizationScopedAndVisibleOnlyToItsTenant`
  - telemetry-created incident audit has the service's organization id;
  - same-tenant ADMIN sees `INCIDENT_CREATED_FROM_TELEMETRY` in incident history;
  - another organization's ADMIN receives `404` for the incident and `0` results for the audit action.

`backend/src/test/java/com/opspilot/api/RegistrationSecurityIntegrationTest.java`

- Bootstrap asserts `BOOTSTRAP_ADMIN_CREATED` carries the new organization id.
- Invitation acceptance asserts `USER_REGISTERED` carries the inviting organization id.

`backend/src/test/java/com/opspilot/service/AuditOrganizationBackfillIntegrationTest.java`

- `backfillFillsUnambiguousRowsPreservesMetadataAndIsIdempotent`
  - incident and service audit rows are repaired;
  - action, actor, details and timestamp are unchanged;
  - a missing incident and a tool-key row remain `NULL`;
  - an explicitly scoped row in another organization is not rewritten;
  - a second run corrects zero rows and leaves the same unresolved count.

---

## 5. Verification executed

| Check                                | Command                                                                                                                                                                                                       | Result                                                                                                                                   |
| ------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| Backend clean verify + PostgreSQL IT | `OPSPILOT_POSTGRES_IT=true OPSPILOT_POSTGRES_IT_URL=jdbc:postgresql://localhost:5432/opspilot OPSPILOT_POSTGRES_IT_USER=opspilot OPSPILOT_POSTGRES_IT_PASSWORD=opspilot-local-only ./mvnw -B -o clean verify` | **85 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**                                                                             |
| Frontend unit tests                  | `npm test`                                                                                                                                                                                                    | **17 tests passed**                                                                                                                      |
| ESLint                               | `npm run lint`                                                                                                                                                                                                | **0 errors** (3 existing react-refresh warnings)                                                                                         |
| Frontend build                       | `npm run build`                                                                                                                                                                                               | **passed**                                                                                                                               |
| Sample-service tests                 | `backend/mvnw -B -o -f sample-service/pom.xml test`                                                                                                                                                           | **9 tests passed**                                                                                                                       |
| Playwright                           | fresh seeded API on `8087` + Vite on `5175`; `PLAYWRIGHT_BASE_URL=http://127.0.0.1:5175 npx playwright test`                                                                                                  | **6 tests passed** (the suite mutates its seed, so it was run against a disposable fresh database rather than resetting the working one) |
| Bootstrap on fresh database          | disposable `opspilot_phase4`, empty install                                                                                                                                                                   | `201`, one `BOOTSTRAP_ADMIN_CREATED` audit row with `organization_id` equal to the new organization                                      |
| Docker API rebuild                   | `docker compose build backend && docker compose up -d --no-deps backend`                                                                                                                                      | image built, container healthy                                                                                                           |
| Compose health                       | `docker compose ps`                                                                                                                                                                                           | all four services healthy                                                                                                                |
| Live UI                              | `http://127.0.0.1:3000/incidents/7` signed in as ADMIN                                                                                                                                                        | “Incident History” shows `Incident Created From Telemetry`, actor `telemetry:sample-service`, details `INC-1007 HIGH on sample-service`  |
| Live telemetry                       | three `GET http://localhost:8090/api/simulate/http-500`                                                                                                                                                       | one new incident `INC-1018`, `occurrenceCount=3`, audit `organization_id=1`                                                              |
| Live audit API                       | `GET /api/v1/audit-logs?action=INCIDENT_CREATED_FROM_TELEMETRY`                                                                                                                                               | 8 entries, including INC-1018                                                                                                            |
| Backfill rerun                       | second `docker compose restart backend`                                                                                                                                                                       | **0 corrected**, unresolved unchanged                                                                                                    |

One intermediate `clean verify` run reported Flyway “No migrations found” for `PostgresMigrationTest`. The same test passed standalone and in three subsequent `clean verify` runs, and no migration file was changed; it was not reproducible and is recorded here rather than omitted.

A first re-run of Playwright against the already-used working database failed the seeded-approval test because that suite had already created a pending request; the test file itself documents that it requires a fresh seed. It passed 6/6 against a disposable fresh seed, and no product behaviour was changed to make it pass.

---

## 6. Files changed

| File                                                                                       | Change                                                                                            |
| ------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------- |
| `backend/src/main/java/com/opspilot/service/AuditService.java`                             | Explicit organization overload + actor-organization fallback                                      |
| `backend/src/main/java/com/opspilot/service/IncidentCorrelationService.java`               | Telemetry audit uses the credential-owned service's organization                                  |
| `backend/src/main/java/com/opspilot/service/AuthService.java`                              | Registration audit scoped to invitation organization; bootstrap audit deferred until after commit |
| `backend/src/main/java/com/opspilot/repository/UserRepository.java`                        | Organization lookup for the actor fallback                                                        |
| `backend/src/main/java/com/opspilot/service/AuditOrganizationBackfillService.java`         | Idempotent, relationship-based repair                                                             |
| `backend/src/main/java/com/opspilot/service/AuditOrganizationBackfillRunner.java`          | Startup invocation and logging                                                                    |
| `backend/src/test/java/com/opspilot/api/TelemetryCorrelationIntegrationTest.java`          | Scoped-write and tenant-isolation regression test                                                 |
| `backend/src/test/java/com/opspilot/service/AuditOrganizationBackfillIntegrationTest.java` | Backfill/idempotency/ambiguity test                                                               |
| `docs/FINAL_ACCEPTANCE_REPORT.md`                                                          | Verdict raised to PASS; defect resolution, evidence and test counts updated                       |
| `README.md`, `docs/ARCHITECTURE.md`, `docs/DEMO_GUIDE.md`                                  | Backend test counts updated to 85 tests / 21 classes                                              |
| `docs/FINAL_FIX_REPORT.md`                                                                 | This report                                                                                       |

---

## 7. Remaining limitations

1. **Historical AUTH/TOOL/USER rows stay unresolved.** Their ownership cannot be reconstructed without guessing (unknown email, tool key, or a user who may have changed organizations). They remain in the table and visible to unrestricted/legacy queries, but not to tenant-scoped audit views.
2. **Audit and incident writes are separate transactions.** An audit persistence failure does not roll back a created incident; this is the existing “auditing must never crash the caller” design.
3. **No organization switcher/backfill for moved users.** New audit rows use the actor's current persisted organization; historical authentication events are not re-attributed.
4. **Manual backfill logging only.** Corrected/unresolved counts are written to application logs at startup; there is no admin UI or endpoint for audit repair, by design.

No GitHub upload, deployment, commit or ZIP was performed.
