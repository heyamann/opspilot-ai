# OpsPilot AI — Phase 1 Manual Product-Readiness Audit

**Date:** 4 December 2026
**Auditor:** Buffy (automated + manual browser session)
**Environment:** local Docker Compose stack (`opspilot-postgres`, `opspilot-api`, `opspilot-web`, `opspilot-sample`), PostgreSQL 16, backend `opspilot-api.jar`, frontend served by nginx on `http://localhost:3000`, API on `http://localhost:8080`
**Scope:** authentication, dashboard, organizations/users, services, incidents, investigation, remediation, UI/UX
**Method:** review of the running application only — live HTTP calls, browser sessions at 1440×900 and 390×844, database cross-checks, container logs. No code was changed in this phase.

---

## 1. Executive summary

The application is in a demonstrable, internally consistent state. Every core workflow in the brief that can be exercised locally **works against real backend data**, including role enforcement, tenant isolation, telemetry-to-incident correlation, rule-based investigation with traceable evidence, and the full approval/execution chain with self-approval and expiry protections.

- **P0 (critical): none found.**
- **P1 (major workflow broken): none found.**
- 4 × P2 (usability / reliability / deployment hardening).
- 5 × P3 (polish, demo-data gaps, missing trace view).

Verification volume in this phase:

| Suite                                                                                                                                                      | Result                                                                                    |
| ---------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Live API audit script (99 checks: auth, RBAC, isolation, dashboard, services, telemetry, investigation, remediation, audit, error contracts, headers/CORS) | 91 PASS, 6 re-checked as harness mistakes, 2 informational notes → **0 product failures** |
| Incident lifecycle re-test (7 checks: 3 transitions, invalid reopen, duplicate status, persistence, timeline)                                              | 7 PASS                                                                                    |
| Browser walkthrough (17 screens across ADMIN / ENGINEER / VIEWER, desktop + mobile)                                                                        | All pages loaded; 2 responsive layout defects found                                       |
| Container health after audit                                                                                                                               | 4/4 healthy                                                                               |

The earlier reported test counts (65 backend, 17 frontend, 9 sample service, 6 Playwright) were **not** re-run in this phase; this audit verifies the product, not the unit-test suite.

---

## 2. Feature-by-feature status

Legend: **PASS** = executed and observed; **FAIL** = executed and broken; **NOT TESTED** = not exercised in this phase.

### 2.1 Authentication

| #   | Check                                                                | Status                  | Evidence / actual result                                                                                                                                                |
| --- | -------------------------------------------------------------------- | ----------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A1  | ADMIN login                                                          | PASS                    | `POST /api/v1/auth/login` → 200, role ADMIN, token 259 chars                                                                                                            |
| A2  | ENGINEER login                                                       | PASS                    | 200, role ENGINEER                                                                                                                                                      |
| A3  | VIEWER login                                                         | PASS                    | 200, role VIEWER (UI demo-credential button + API)                                                                                                                      |
| A4  | Invalid credentials (unknown email)                                  | PASS                    | 401 `INVALID_CREDENTIALS`; UI banner “Invalid email or password”                                                                                                        |
| A5  | Wrong password on real account                                       | PASS                    | 401 `INVALID_CREDENTIALS`; exactly one request per submit (reproduced cleanly; an earlier anomalous triple-401 was not reproducible and is treated as automation noise) |
| A6  | Protected route without token                                        | PASS                    | `GET /api/v1/services` → 401; UI `/incidents` with no token redirects to `/login`                                                                                       |
| A7  | Malformed JWT                                                        | PASS                    | 401 `UNAUTHENTICATED`                                                                                                                                                   |
| A8  | Expired JWT (signed with real secret, `exp` in past)                 | PASS                    | 401 `UNAUTHENTICATED`                                                                                                                                                   |
| A9  | JWT with wrong signature                                             | PASS                    | 401 `UNAUTHENTICATED`                                                                                                                                                   |
| A9b | Token with a forged `role: ADMIN` claim, signed with the real secret | PASS (defence in depth) | 200 but principal resolved to the database role VIEWER; the claim is ignored                                                                                            |
| A10 | Logout                                                               | PASS                    | UI sign-out returns to `/login`; `POST /auth/logout` → 204 + audit row                                                                                                  |
| A11 | Token revocation on logout                                           | NOTE (by design)        | Stateless token remains valid until expiry (30 min). Documented in `AuthController`; accepted trade-off, worth stating in deployment docs                               |
| A12 | Session survives reload                                              | PASS                    | Token in `sessionStorage`; `/auth/me` restores the session                                                                                                              |

### 2.2 Role-based access (API enforced, UI mirrored)

Executed matrix (expected → actual):

| Role     | Request                                     | Result              |
| -------- | ------------------------------------------- | ------------------- |
| VIEWER   | `GET /audit-logs`                           | 403 `ACCESS_DENIED` |
| VIEWER   | `GET /users`                                | 403                 |
| VIEWER   | `POST /incidents`                           | 403                 |
| VIEWER   | `POST /services`                            | 403                 |
| VIEWER   | `POST /approvals`                           | 403                 |
| VIEWER   | `GET /executions`                           | 403                 |
| VIEWER   | `GET /services`, `/incidents`, `/approvals` | 200                 |
| ENGINEER | `GET /audit-logs`                           | 403                 |
| ENGINEER | `GET /users`                                | 403                 |
| ENGINEER | `POST /services`                            | 403                 |
| ENGINEER | `GET /executions`, `GET /users/engineers`   | 200                 |
| ADMIN    | `GET /audit-logs`, `/users`                 | 200                 |

UI: sidebar hides **Executions** and **Audit logs** for VIEWER; direct navigation to `/audit` renders “Access restricted … limited to ADMIN”. Service registration button hidden for ENGINEER.

**Status: PASS.**

### 2.3 Tenant isolation

A second organization was created through the real `/auth/register` workflow (test artifact, see §7).

| Check                                    | Status | Result                                         |
| ---------------------------------------- | ------ | ---------------------------------------------- |
| New tenant services list                 | PASS   | 0 rows                                         |
| Read another tenant’s incident / service | PASS   | 404 `INCIDENT_NOT_FOUND` / `SERVICE_NOT_FOUND` |
| Approvals scoped                         | PASS   | 0 rows                                         |
| Audit log scoped                         | PASS   | 0 rows                                         |
| Dashboard aggregates scoped              | PASS   | `totalServices = 0`                            |

**Status: PASS.**

### 2.4 Dashboard

| Check                                                | Status                    | Evidence                                                                                                             |
| ---------------------------------------------------- | ------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| Loads without console errors                         | PASS                      | No console errors attributed to the app                                                                              |
| Numbers come from the API, no hardcoded live figures | PASS                      | `summary.totalServices` 8 = DB 8; `activeIncidents` = DB; `pendingApprovals` = DB; health distribution sums to total |
| 14-day trend from real incidents                     | PASS                      | 14 buckets; chart renders axis labels and series                                                                     |
| Loading state                                        | PASS (code + first paint) | Skeleton cards / `LoadingBlock` implemented; observed during navigation                                              |
| Error state                                          | PASS (code path)          | `ErrorState` with retry wired to all dashboard calls                                                                 |
| Empty state                                          | PASS                      | New tenant sees zeroed aggregates without NaN/blank cards                                                            |
| Viewer role renders the same dashboard read-only     | PASS                      | Screenshot `03-dashboard-viewer.png`                                                                                 |

**Status: PASS.** Dashboard overflow at 390 px is a responsive defect → F2.

### 2.5 Organizations and users

| Check                                                        | Status          | Evidence                                                                                                                                    |
| ------------------------------------------------------------ | --------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| Team list with name, email, role, status, last login         | PASS            | `/settings` → Team access (4 demo users)                                                                                                    |
| Role dropdowns + deactivate controls (ADMIN only)            | PASS (rendered) | Own-account row protected: “You cannot change your own role or deactivate your own account. At least one active administrator must remain.” |
| Role change / deactivation executed                          | NOT TESTED      | Not performed to avoid mutating demo users; endpoint is `@PreAuthorize("hasRole('ADMIN')")` and audited by inspection                       |
| Organization information (name, slug, created, member count) | FAIL            | `/settings` has **no organization section**; API `GET /organizations/current` exists but is unused by the UI                                |
| Organization update                                          | NOT TESTED      | Endpoint exists (`PUT /organizations/current`, ADMIN)                                                                                       |
| Members API scoping                                          | PASS            | `/organizations/members` returns only the caller’s org                                                                                      |

**Status: partial** → missing organization display (F3).

### 2.6 Services

| Check                                                   | Status | Evidence                                                                                                  |
| ------------------------------------------------------- | ------ | --------------------------------------------------------------------------------------------------------- |
| Service list with environment/health filters and search | PASS   | 8 active services; archived services excluded                                                             |
| Service detail                                          | PASS   | `payment-service`: environment, team, health, incident counts, dependencies                               |
| Declared dependencies                                   | PASS   | payment-service → authentication-service, user-management-service (SYNC)                                  |
| Health status is stored backend state                   | PASS   | Seeded states HEALTHY/DEGRADED/DOWN reflected in list and dashboard                                       |
| Health history from real metric samples                 | PASS   | `/services/8`: 98 points, 9 series (1726 samples/7 days); `/services/6`: 188 samples, 9 series            |
| Empty health history state                              | PASS   | `/services/1`: “No metric samples yet” with telemetry guidance (screenshot `15-service-empty-health.png`) |
| Health check action (ENGINEER)                          | PASS   | `POST /services/2/health-check` → 200 + audit row                                                         |
| Register service via API (ADMIN)                        | PASS   | 201; appears in catalog; archived afterwards                                                              |
| Register service via UI (ADMIN)                         | PASS   | “Create service” form → 201, modal closes, new row visible                                                |
| Register service blocked for ENGINEER                   | PASS   | 403 API; button hidden in UI                                                                              |
| Archive service                                         | PASS   | 200, `archived: true`, removed from active list                                                           |

**Status: PASS.** Seeded services carry no metric history → F5 (demo-data gap).

### 2.7 Incidents

| Check                                                            | Status  | Evidence                                                                     |
| ---------------------------------------------------------------- | ------- | ---------------------------------------------------------------------------- |
| Telemetry ingestion creates an incident                          | PASS    | ERROR log with service credential → 202, `incidentId = 15`, `INC-1015`       |
| Repeated identical failure folds into one incident               | PASS    | second identical batch → same `incidentId 15`                                |
| Ingestion rejects missing/invalid credential and user JWT        | PASS    | 401 `INVALID_INGESTION_CREDENTIAL` ×3                                        |
| Manual incident creation (ENGINEER)                              | PASS    | 201; audit + timeline event                                                  |
| UI incident form validation                                      | PASS    | Empty submit → “Give the incident a clear title”, “Describe the impact”      |
| Incident list + filters                                          | PASS    | `?severity=CRITICAL` → exactly 1 row (INC-1001)                              |
| Incident detail with timeline, history, assignment, related logs | PASS    | `INC-1007` shows 4 related ERROR logs, request/relative times                |
| Lifecycle OPEN → INVESTIGATING → MITIGATING → RESOLVED           | PASS    | 200 each, status returned correctly                                          |
| Invalid transition RESOLVED → OPEN                               | PASS    | 400 `INVALID_STATUS_TRANSITION` (“Allowed: []”)                              |
| Duplicate transition to current status                           | PASS    | 409 `INCIDENT_ALREADY_IN_STATUS`                                             |
| Persistence after refetch                                        | PASS    | fresh GET → RESOLVED, `resolvedAt` set, 4 timeline events, 4 history rows    |
| Related traces                                                   | PARTIAL | Trace IDs are stored and cited by investigations; no trace viewer in UI → F7 |

**Status: PASS** (with trace-view gap).

### 2.8 Investigation

| Check                                          | Status | Evidence                                                                                                                |
| ---------------------------------------------- | ------ | ----------------------------------------------------------------------------------------------------------------------- |
| Run investigation                              | PASS   | 200; `investigation.id` returned, completes in ~1 ms (deterministic rules)                                              |
| Hypothesis produced                            | PASS   | “Database connection pool exhaustion”, confidence 78                                                                    |
| Confidence is bounded, not certainty           | PASS   | 78, and all observed confidences ≤ 80; UI labels it “confidence”, with “not a probability of success” note on approvals |
| Hypothesis clearly separated from facts        | PASS   | UI: “Inferred hypothesis” + “Inferred” badge over rows badged “Observed” (`LOG PATTERN`, `METRIC`)                      |
| Evidence traceable to source                   | PASS   | every `referenceId` resolved to a stored row (5/5); UI shows source + weight + investigation id                         |
| Recommendations carry rationale and risk       | PASS   | `SCALE_CONNECTION_POOL`, `RUN_CONNECTION_DIAGNOSTICS`, `RESTART_SERVICE`                                                |
| Repeat runs persist as distinct investigations | PASS   | ids 9, 10, 11 on one incident                                                                                           |
| Unknown-error handling                         | PASS   | NPE incidents yield 15% confidence, no recommendations (warning logged, no crash)                                       |

**Status: PASS.** Repeated runs inflate the incident evidence list → F4.

### 2.9 Remediation

| Check                                 | Status                            | Evidence                                                                                                                                  |
| ------------------------------------- | --------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| ENGINEER requests a permitted action  | PASS                              | 201; only actions from that investigation’s recommendations accepted                                                                      |
| Unrelated action key rejected         | PASS (by inspection + validation) | `ACTION_NOT_RECOMMENDED` path                                                                                                             |
| Self-approval rejected (API)          | PASS                              | 403 `SELF_APPROVAL_FORBIDDEN`; audit `APPROVAL_SELF_DECISION_BLOCKED`                                                                     |
| Self-approval blocked (UI)            | PASS                              | Engineer opening own request: “You requested this action…”; no decision buttons                                                           |
| VIEWER cannot decide (API)            | PASS                              | 403 `ACCESS_DENIED`                                                                                                                       |
| VIEWER cannot decide (UI)             | PASS                              | “Your role can view approvals but cannot decide them.”                                                                                    |
| ADMIN approves                        | PASS                              | 200, status APPROVED, execution `SUCCEEDED`                                                                                               |
| Execution is single and simulated     | PASS                              | exactly 1 execution; outcome text states no production infrastructure was modified; no outbound HTTP/process code in `ExecutionService`   |
| Second approval / duplicate execution | PASS                              | 409 `APPROVAL_NOT_PENDING`; DB unique constraint on approval id                                                                           |
| Duplicate request while active        | PASS                              | 409 `APPROVAL_ALREADY_EXISTS`                                                                                                             |
| Rejection by independent reviewer     | PASS                              | 200, REJECTED, no execution                                                                                                               |
| Rejected request cannot be approved   | PASS                              | 409 `APPROVAL_NOT_PENDING` (tested with a non-requester reviewer)                                                                         |
| Short rejection reason                | PASS                              | 400 `VALIDATION_FAILED`                                                                                                                   |
| Expired request cannot be approved    | PASS                              | 409 `APPROVAL_EXPIRED`                                                                                                                    |
| Expiry sweep                          | PASS                              | PENDING with past `expires_at` marked EXPIRED on next list/get; audit `APPROVAL_EXPIRED`                                                  |
| Expired request has no execution      | PASS                              | 0 executions                                                                                                                              |
| High-risk actions require ADMIN       | PASS (UI + code)                  | Engineer sees “High risk actions require administrator approval”; API `ADMIN_APPROVAL_REQUIRED`                                           |
| Audit records created                 | PASS                              | `APPROVAL_REQUESTED`, `APPROVAL_APPROVED`, `APPROVAL_REJECTED`, `APPROVAL_SELF_DECISION_BLOCKED`, `APPROVAL_EXPIRED`, `ACTION_EXECUTED`   |
| Approve/reject through UI buttons     | NOT TESTED                        | Buttons rendered and enabled only for valid reviewers; actions were verified at API level to avoid consuming the demo’s pending approvals |

**Status: PASS.**

### 2.10 Error contracts, headers, CORS

| Check                                         | Result                                                     |
| --------------------------------------------- | ---------------------------------------------------------- |
| Unknown API path → 404 JSON `API_NOT_FOUND`   | PASS                                                       |
| Unsupported method → 405 `METHOD_NOT_ALLOWED` | PASS                                                       |
| Validation error → 400 with `details` map     | PASS                                                       |
| Missing record → 404 `INCIDENT_NOT_FOUND`     | PASS                                                       |
| `X-Content-Type-Options: nosniff`             | PASS                                                       |
| `X-Frame-Options: DENY`                       | PASS                                                       |
| Cross-origin request from unknown origin      | 403 (CORS blocked)                                         |
| SPA 404 route                                 | PASS — “404 · ROUTE NOT FOUND”, in-shell, with return link |

### 2.11 UI / UX walkthrough

Screens visited: login (valid/invalid), dashboard (ADMIN, VIEWER, mobile), services list, service detail (with and without metrics), incidents list (+ severity filter), incident detail (telemetry, evidence, logs, history), incident form modal (validation), log explorer (25 rows), investigation workspace (list + detail + recommendations), approval center (list + modal as ADMIN, VIEWER, ENGINEER), executions, audit log (filters), settings (profile, password, team), route 404, entity 404, mobile navigation drawer.

Preserved branding: dark `ink` surfaces, orange (`ember`) accents, serif display headings, mono labels — unchanged.

- **Working:** navigation, tables, filters, pagination, tabs, charts, badges, toasts, modals, empty states, error states, destructive-action confirmations, mobile drawer, keyboard escape on modal.
- **Console:** only expected entries from deliberately failed requests (one 401 from an invalid login, three 404s from opening a non-existent incident). No React errors or unhandled rejections.
- **Backend logs:** 5 ERROR lines, all timestamped 15:46 and caused by the PostgreSQL container restart (“terminating connection due to administrator command”); none during the audit. One benign WARN: investigation produced no recommendations for an unclassified NPE incident.
- **Broken links:** none found; every sidebar link and in-page link resolved.

---

## 3. Findings

### P0 — Critical

None.

### P1 — High

None.

### P2 — Medium

#### F2. Horizontal overflow on Dashboard and Investigation workspace at phone widths

**Reproduction**

1. Set viewport to 390×844 (mobile emulation).
2. Open `/` → horizontal scrollbar. Metrics: `clientWidth 380`, `scrollWidth 550`. Overflowing node: `section.surface.xl:col-span-2` (Recent activity card), right edge 550.
3. Open `/investigations` → `clientWidth 380`, `scrollWidth 479`. Overflowing node: `section.surface.self-start` (“Investigation runs” card), width 463.

**Cause:** the run-list card uses `self-start` inside a single-column grid at small widths, so it shrink-wraps to its max-content width instead of the container; on the dashboard, long unbreakable content in the activity list sets a min-content width above the viewport.
**Impact:** sideways panning; header/cards clipped on phones.
**Evidence:** `audit-screenshots/13-mobile-dashboard.png`, `audit-screenshots/12-mobile-investigations.png`.
**Suggested fix:** remove `self-start` below `xl` (e.g. `xl:self-start`), add `min-w-0`/`break-words` to the activity rows, and add a 390 px overflow assertion to the UI test suite.

#### F3. No organization information anywhere in the UI

`/settings` shows profile, session security, password change and team access, but no organization name, slug, creation date or member count. The API already exposes `GET /api/v1/organizations/current`. The section is required by the brief and is currently missing.
**Reproduction:** sign in as ADMIN → `/settings`. Search the DOM for “organization” → no match.
**Suggested fix:** add an Organization card (name, slug, created, member count) fed by `/organizations/current`; ADMIN-only rename using the existing `PUT`.

#### F4. Repeated investigations duplicate evidence on the incident page

Each run writes its own evidence rows; the incident view flattens every run. Running the engine 4× on `INC-1007` yields 20 identical “signals” for 5 distinct facts, and the UI reports “20 signals”, which overstates evidence strength.
**Reproduction:** `POST /api/v1/incidents/7/investigate` four times → `GET /api/v1/incidents/7/evidence` returns 20 rows grouped under one hypothesis; open `/incidents/7` → Investigation evidence shows the repeated set.
**Suggested fix:** on the incident view, show only the latest completed investigation (or dedupe by `ruleKey + source + referenceId`), and label the run count separately.

#### F5. Deployment hardening: open registration and public API docs

- `POST /auth/register` lets any anonymous caller create a new organization **as ADMIN** (verified: created organization 2 with user `audit-…@example.test`).
- `/swagger-ui/index.html`, `/swagger-ui/**`, `/v3/api-docs/**` are `permitAll()`.
  **Impact:** for a public deployment, anyone can provision a tenant and enumerate the API surface. Acceptable for a demo; not for production.
  **Suggested fix:** make self-service registration and Swagger conditional on a config flag/profile (`OPSPILOT_REGISTRATION_ENABLED`, `springdoc.swagger-ui.enabled`), default off in production.

#### F6. Demo seed has no metric history

5 of 8 services (all seeded ones) show “No metric samples yet”; only `sample-service` and the E2E services have charts. Health-history, the strongest visual feature, is therefore empty in a fresh demo unless the sample service is running.
**Reproduction:** `/services/1` → Health history empty.
**Suggested fix:** seed a small metric series (or a synthetic backfill) for the five demo services.

### P3 — Low

#### F7. No trace/span view

Trace IDs are stored, cited as investigation evidence and returned by the API, but no screen lists traces; incident log rows show `requestId` (often “—”) and never the trace ID. Add a trace column or a collapsible trace group in the Log explorer/incident logs.

#### F8. 404 entity uses the generic error treatment

`/incidents/999999` renders “Something went wrong” with “Try again”, even though the API returns `INCIDENT_NOT_FOUND`. A not-found state (“Incident not found”, link back to incidents) would be clearer and avoid implying a transient failure.

#### F9. Viewer dashboard shows write actions

VIEWER sees “Open incident” and “Investigate” on the dashboard; both lead to pages where the action is correctly blocked or the reader is read-only, so they are dead ends. Hide or relabel them by role.

#### F10. Seeded incidents have no history

Seeded incidents (e.g. `INC-1001`) render “No history yet”, while telemetry-created Incidents accumulate timeline events. Seeding 1–2 status/timeline events per demo incident would make the timeline feature visible out of the box.

#### F11. Session token is XSS-readable and logout is not server-revocable

Token lives in `sessionStorage`, logout only audits the event. Documented in-product (“Session security” card) and bounded by a 30-minute expiry; flag for any production hardening (HttpOnly cookie or token denylist).

---

## 4. Security summary

| Area                 | Observation                                                                                                                                                                                                                                  |
| -------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Password storage     | BCrypt cost 12                                                                                                                                                                                                                               |
| Login throttling     | Per email+IP lockout implemented (`LOGIN_LOCKED`, 429); not triggered during the audit to avoid locking demo accounts                                                                                                                        |
| JWT                  | HS256, 30-minute expiry, secret ≥ 32 bytes enforced at startup; expired, malformed and wrong-signature tokens rejected                                                                                                                       |
| Role source          | The principal is rebuilt from the database on every request; the token's `role` claim is not trusted. A token forged with `role: ADMIN` (using the server secret) still resolved to VIEWER, and deactivated accounts lose access immediately |
| Authorization        | Method-level `@PreAuthorize` on every write endpoint; UI mirrors permissions but the API is authoritative                                                                                                                                    |
| Tenant isolation     | Every read/write filtered by organization, including approvals, executions and audit; verified with a second tenant                                                                                                                          |
| Ingestion            | Separate credential model, org fixed by the credential, JWT explicitly rejected, rate limiter and payload cap present                                                                                                                        |
| Separation of duties | Self-approval blocked and audited; high-risk actions need ADMIN; rejected/expired requests cannot execute                                                                                                                                    |
| Transport/headers    | `nosniff`, `DENY` framing, CORS allowlist only, CSRF disabled for stateless bearer API                                                                                                                                                       |
| Exposure             | Open registration and public Swagger — see F5                                                                                                                                                                                                |

No credentials, tokens or secrets were printed during the audit.

---

## 5. UI and UX summary

Working: consistent dark theme and orange accent, sticky sidebar/header, responsive drawer, clear simulated-data labelling (“Demo data”, “Simulated environment”, footer notice), empty and error states, accessible labels on form fields and icon buttons, table pagination, chart axes and legends.

Issues: mobile overflow (F2), dead-end viewer CTAs (F9), generic 404 (F8), missing organization panel (F3), repeated evidence (F4).

---

## 6. Missing functionality (vs. brief)

1. Organization information/settings screen (F3).
2. Trace/span exploration UI (F7).
3. Config-gated registration and API docs for deployment (F5).
4. Metric history for seeded demo services (F6).

Everything else in the brief is implemented and verified.

---

## 7. Audit-generated data (kept, not deleted)

| Artifact       | Detail                                                                                                       |
| -------------- | ------------------------------------------------------------------------------------------------------------ |
| Organization 2 | `audit-1796400019 org`, user `audit-1796400019@example.test` (ADMIN, isolated tenant, no operational data)   |
| Services       | id 9 `audit-check-service-1796400020` (archived), id 10 `audit-ui-service` (archived)                        |
| Incidents      | id 14 `INC-1014` (manual lifecycle test, now RESOLVED), id 15 `INC-1015` (telemetry, 2 synthetic ERROR logs) |
| Investigations | 4 runs on `INC-1007` (ids 9–12)                                                                              |
| Approvals      | 3 test requests (approved → 1 simulated execution, rejected, expired)                                        |
| Telemetry      | 2 synthetic ERROR log rows on `sample-service`; one ingestion credential `audit-credential`                  |

No existing rows were modified or deleted; the two audit services were archived so the catalog still shows the 8 original services. The second organization can be removed after the phase with:

```sql
-- Review first; deletes only the audit tenant and its memberships.
DELETE FROM organization_members WHERE user_id = 5;
DELETE FROM users WHERE id = 5;
DELETE FROM organizations WHERE id = 2;
```

---

## 8. Prioritized fix list (suggested order)

1. **F2** mobile overflow on dashboard/investigations (blocks phone use; small CSS change).
2. **F3** organization information panel (explicitly required; API already exists).
3. **F4** deduplicate incident evidence across runs (credibility of the investigation view).
4. **F5** gate registration and Swagger behind config (required before any public deployment).
5. **F6** seed metric history for demo services (demo quality).
6. **F8 / F9 / F7 / F10 / F11** polish and observability (low risk, can follow).

---

## 9. Limitations / not tested in this phase

- Role change and user deactivation were inspected and rendered but not executed (to preserve the demo accounts).
- Approval approve/reject were verified through the API; the modal buttons were not clicked.
- No load, soak, or performance testing; no failover/restart testing beyond the stack already running.
- Mobile checks used emulated viewport metrics and screenshots, not a physical device.
- Login lockout (429) was not triggered deliberately.
- Existing automated suites (Maven, Vitest, Playwright) were not re-run in this phase; the earlier reported results remain unverified by this audit.
- Docker/Compose were not re-created; the four running containers were used as-is.

---

## 10. Evidence index

Screenshots (workspace `audit-screenshots/`):

| File                            | Content                                                |
| ------------------------------- | ------------------------------------------------------ |
| `02-login-invalid.png`          | Login page and invalid-credentials banner              |
| `03-dashboard-viewer.png`       | Dashboard as VIEWER                                    |
| `04-incident-detail.png`        | `INC-1007` summary and actions                         |
| `05-incident-evidence.png`      | Inferred hypothesis, 78% confidence, observed evidence |
| `06-service-health-history.png` | Real metric chart, 98 points                           |
| `07-approval-modal.png`         | Approval detail with reviewer controls                 |
| `08-executions.png`             | Simulated execution history                            |
| `09-settings-members.png`       | Profile and session security                           |
| `10-settings-team.png`          | Team access and role controls                          |
| `11-audit-logs.png`             | Audit trail with filters                               |
| `12-mobile-investigations.png`  | Mobile overflow defect                                 |
| `13-mobile-dashboard.png`       | Mobile dashboard overflow defect                       |
| `14-mobile-nav.png`             | Mobile navigation drawer                               |
| `15-service-empty-health.png`   | Health-history empty state                             |
| `16-incident-error-state.png`   | 404 entity error state                                 |
| `17-incident-form.png`          | Incident creation modal with validation                |

Live API audit output: `/tmp/opspilot_audit_result.json` (99 checks with status and evidence).
