# OpsPilot AI — Phase 2 Product Readiness Fix Report

Date: 5 December 2026
Scope: fix the findings in [PRODUCT_READINESS_AUDIT.md](PRODUCT_READINESS_AUDIT.md) without changing the product architecture, UI identity, or demo data.
Audit evidence under `audit-screenshots/` and the audit dataset were preserved.

All checks below were executed on this machine against the local Docker Compose stack (PostgreSQL, API, web, sample service) and the H2 test profile.

---

## F5A — Open registration could create an ADMIN tenant (Priority 0)

**Original problem.** `POST /api/v1/auth/register` was public. Any anonymous caller could create a new organization and receive the ADMIN role. The audit created organization 2 and `audit-…@example.test` this way.

**Root cause.** `AuthService.register` treated self-service sign-up as tenant provisioning: it created an organization and assigned `Role.ADMIN` to the first account, with no invitation, approval or installation check. The endpoint was in the `permitAll` list.

**Files changed**

- `backend/src/main/resources/db/migration/V5__organization_invitations.sql`
- `backend/src/main/java/com/opspilot/domain/OrganizationInvitation.java`
- `backend/src/main/java/com/opspilot/repository/OrganizationInvitationRepository.java`
- `backend/src/main/java/com/opspilot/service/InvitationTokenService.java`
- `backend/src/main/java/com/opspilot/service/AuthService.java`
- `backend/src/main/java/com/opspilot/service/OrganizationService.java`
- `backend/src/main/java/com/opspilot/api/AuthController.java`
- `backend/src/main/java/com/opspilot/api/OrganizationController.java`
- `backend/src/main/java/com/opspilot/api/dto/AuthDtos.java`
- `backend/src/main/java/com/opspilot/api/dto/OrganizationDtos.java`
- `backend/src/main/java/com/opspilot/config/SecurityConfig.java`
- `backend/src/main/resources/application.yml`, `backend/src/test/resources/application-test.yml`
- `frontend/src/pages/RegisterPage.tsx`, `frontend/src/pages/SettingsPage.tsx`
- `frontend/src/lib/api.ts`, `frontend/src/lib/types.ts`, `frontend/src/context/AuthContext.tsx`
- `docker-compose.yml`, `.env.example`, `README.md`

**What changed**

- Registration is now invitation-only. `POST /auth/register` requires an invitation token; the invitation fixes both the organization and the role, so a new account cannot choose either.
- Invitations are created by an ADMIN (`POST /organizations/invitations`), are single-use, bound to one email address, expire after 72 hours, and store only a SHA-256 hash of a 32-byte URL-safe token. Tokens are returned once at creation and are never persisted in plaintext. ADMINs can list recent invitations and revoke pending ones; accepted invitations cannot be revoked.
- `POST /organizations` (create tenant) is now ADMIN-only, so an invited VIEWER/ENGINEER cannot bootstrap a second tenant or elevate themselves.
- A one-time bootstrap (`POST /auth/bootstrap`) creates the first administrator of an empty installation. It requires `OPSPILOT_BOOTSTRAP_TOKEN` (environment only, minimum 32 characters, no default), compares it in constant time, and is refused with `BOOTSTRAP_ALREADY_COMPLETED` as soon as any organization or user exists. Bootstrap is disabled when the variable is unset.
- `GET /auth/registration` publicly reports only `bootstrapAvailable` and `invitationRequired`, which the sign-up screen uses to choose invitation vs first-run setup. No account or tenant data is exposed.
- Legitimate onboarding is preserved: invitation sign-up, the existing ADMIN “add member with temporary password” path, and the admin bootstrap.
- The register screen now accepts an invitation link (`/register?invite=…`), validates the token, and switches to a first-run setup form only when the API says bootstrap is available. The Settings page gained an Invitations card with role selection, a one-time copyable link, statuses and revocation.

**Tests executed**

- `RegistrationSecurityIntegrationTest` (new, 10 tests): anonymous registration refused and no tenant/user created; bootstrap refused after the first account; invalid bootstrap token refused on an empty install; bootstrap creates exactly one ADMIN and is then refused; registration-status reporting; invited user gets exactly the invited role and cannot create a tenant or invite; invitation is single-use and email-bound; revoked and expired invitations refused; duplicate pending invitations refused and listing does not expose the token; invitations are scoped to the administrator’s organization.
- `ApiRoutingTest` and `ApiRoutingContainerTest`: fixtures now use bootstrap / direct fixture creation instead of open registration.
- `TelemetryIngestionIntegrationTest`: the old “registration creates a tenant” assertion now asserts refusal (`REGISTRATION_REQUIRES_INVITATION`, `INVITATION_INVALID`) and unchanged organization/user counts.
- `PostgresMigrationTest`: V5 applied and `organization_invitations` exists.

**Results**

- Full backend suite: **83 tests, 0 failures, 0 errors** (`./mvnw -B -o clean verify`, PostgreSQL IT enabled).
- Live API: anonymous register → `403 REGISTRATION_REQUIRES_INVITATION`; bogus token → `400 INVITATION_INVALID`; bootstrap on the populated demo install → `403 BOOTSTRAP_DISABLED` (token unset, as intended); VIEWER inviting → `403`; ADMIN invitation created (43-character token) and revoked successfully.
- Live database unchanged by the refused attempts (no new users or organizations).

**Remaining limitation.** Invitations are delivered by the administrator copying the link; the product does not send email. A token that is copied into an insecure channel is exposed until it is used, revoked or expires (72 h). Accounts are global across organizations, so an email that already has an account cannot be invited.

---

## F5B — API documentation was anonymous (Priority 0)

**Original problem.** `/v3/api-docs/**` and `/swagger-ui/**` were `permitAll()`, so the full API surface was public.

**Root cause.** The documentation paths were listed in the security allowlist and springdoc was always enabled.

**Files changed**

- `backend/src/main/java/com/opspilot/config/SecurityConfig.java`
- `backend/src/main/java/com/opspilot/config/ApiDocsGuard.java` (new)
- `backend/src/main/resources/application.yml`
- `backend/src/test/resources/application-test.yml`
- `docker-compose.yml`, `.env.example`, `README.md`

**What changed**

- springdoc API docs and Swagger UI are disabled by default; `OPSPILOT_API_DOCS_ENABLED=true` is required to serve them.
- Even when enabled, `/v3/api-docs/**`, `/swagger-ui/**` and `/swagger-ui.html` require `ROLE_ADMIN`. Anonymous callers receive 401; authenticated non-admins receive 403.
- `ApiDocsGuard` fails application startup if API docs are enabled while a `prod`/`production` profile is active, so production cannot accidentally expose them.
- Docker Compose and `.env.example` expose the flag defaulting to `false`.

**Tests executed**

- `ApiDocsDisabledTest` (default configuration).
- `ApiDocsEnabledTest` (docs explicitly enabled): anonymous 401, VIEWER 403, ADMIN 200 with a valid OpenAPI document containing `/api/v1/auth/login`; Swagger UI also forbidden to VIEWER.
- `ApiDocsGuardTest`: disabled docs pass in prod; enabled docs pass in dev; enabled docs fail fast in prod.

**Results.** All three test classes pass in the 83-test backend run. Live: `/swagger-ui/index.html` → 401, `/v3/api-docs` → 401 with defaults.

**Remaining limitation.** Local developers must opt in explicitly; there is no public documentation endpoint by design.

---

## F2 — Horizontal overflow at phone widths (Priority 1)

**Original problem.** Dashboard `scrollWidth 550` vs `clientWidth 380`; Investigations `scrollWidth 479` vs 380 at 390×844.

**Root cause.** The Investigations run-list card used `self-start` at every breakpoint, so in the single-column mobile grid it shrink-wrapped to its max-content width. On the dashboard, a grid item kept `min-width: auto` and the activity row used `truncate` (white-space: nowrap), so its min-content width pushed the document wider than the viewport. The page header also had an unbreakable long incident title (`java.sql.SQLTimeoutException…`) inside a non-shrinkable flex child.

**Files changed**

- `frontend/src/pages/InvestigationsPage.tsx`
- `frontend/src/pages/DashboardPage.tsx`
- `frontend/src/components/ui.tsx` (`PageHeader`)

**What changed**

- Run-list card: `self-start` → `min-w-0 xl:self-start` (desktop sidebar layout unchanged).
- Dashboard activity card: `min-w-0` on the grid item, `min-w-0 flex-1 break-words` on rows, and the nowrap truncation replaced with wrapping text; severity card also `min-w-0`.
- `PageHeader` title container is `min-w-0` and the title/description use `break-words`.
- No global `overflow-x: hidden` and no font shrinking.

**Tests executed.** Chromium measurement of `document.documentElement.scrollWidth` vs `clientWidth` after admin sign-in, at 390×844 and 1440×900, on `/`, `/investigations`, `/settings` and `/incidents/7`.

**Results.** At both widths every page reports `scrollWidth === clientWidth` (390/390 and 1440/1440). Before the header fix the incident page measured 404 at 390px; after it, 390.

**Remaining limitation.** Measurements cover the four main pages; wide tables inside their own scroll containers are intentionally unchanged.

---

## F3 — No organization information in the UI (Priority 2)

**Original problem.** Settings showed profile, session, password and team, but no organization name, identifier, creation date or counts, although `GET /organizations/current` existed.

**Root cause.** No API client method or UI card consumed the endpoint.

**Files changed**

- `frontend/src/lib/api.ts` (`organizationsApi.current`)
- `frontend/src/lib/types.ts` (`OrganizationView`)
- `frontend/src/pages/SettingsPage.tsx`

**What changed**

- New “Organization” card reads `GET /organizations/current` and displays only returned fields: name, slug, created, member count, service count, archived flag and description when present.
- Loading (`LoadingBlock`), error (`ErrorState` with retry) and empty states are handled. No values are invented.
- The card is visible to every signed-in role (the endpoint is tenant-scoped); invitation management is ADMIN-only, matching the API.
- The existing Settings layout and dark/orange styling are preserved.

**Tests executed.** Frontend build/typecheck, ESLint, Vitest suite, Playwright navigation, and a live `GET /organizations/current` check (returns OpsPilot Demo Organization, slug `opspilot-demo`, 4 members, 8 services). Mobile/desktop measurement on `/settings` shows no overflow.

**Remaining limitation.** Organization rename/update is not exposed in the UI (not required by this phase); the panel is read-only.

---

## F4 — Repeated investigations inflated evidence (Priority 3)

**Original problem.** Four runs on INC-1007 produced “20 signals” for 5 real facts.

**Root cause.** `InvestigationService.evidenceForIncident` returned every evidence row from every run, with no identity key. Each run re-observed the same stored logs/metrics and inserted new rows.

**Files changed**

- `backend/src/main/java/com/opspilot/api/dto/InvestigationDtos.java` (`occurrenceCount`)
- `backend/src/main/java/com/opspilot/service/InvestigationService.java`
- `frontend/src/lib/types.ts`, `frontend/src/pages/IncidentDetailPage.tsx`
- `backend/src/test/java/com/opspilot/api/RepeatedInvestigationEvidenceTest.java` (new)

**What changed**

- The incident evidence view collapses rows by the identity of the fact: rule key + evidence type + source + (`referenceId` when present, otherwise the description). The most recent observation is shown, with `occurrenceCount` reporting how many runs saw it.
- All investigation rows remain stored; nothing is deleted and each run stays visible in the investigation workspace.
- The incident page now shows “N unique facts” and, when repeats exist, “M observations across runs”, plus a “seen in N runs” badge per fact.
- Fresh evidence rows for distinct facts are not collapsed (same rule, different source/reference/description stays separate).

**Tests executed**

- `RepeatedInvestigationEvidenceTest`: two runs sharing five referenced facts + one null-reference log pattern (same description) + one new fact → 7 unique rows, repeated facts `occurrenceCount = 2`, new fact 1; 2 investigations and 13 evidence rows still stored. Second test: two distinct facts under the same rule stay separate with count 1.
- Live check on the audit dataset (4 existing runs on INC-1007).

**Results.** Automated tests pass. Live endpoint after the fix returns **5 unique facts with 20 total observations** (each fact seen in all 4 runs) instead of 20 separate “signals”; the 4 investigation runs and all evidence rows are preserved.

**Remaining limitation.** Identity is semantic (source + description when no reference id). Two genuinely different log lines with identical source and identical message would be reported as one fact; the investigation evidence model does not store a stable log-row id, so this is the closest available identity.

---

## F6 — Demo services had no metric history (Priority 4)

**Original problem.** Five of eight services (all seeded demo services) showed “No metric samples yet”.

**Root cause.** The demo seed created services, logs and incidents but no `metric_samples` rows. Health history is built solely from ingested samples.

**Files changed**

- `backend/src/main/resources/db/migration/V6__demo_metric_history_and_incident_timeline.sql`
- `backend/src/main/java/com/opspilot/domain/MetricSample.java` (`synthetic`)
- `backend/src/main/java/com/opspilot/api/dto/ServiceDtos.java` (`syntheticSampleCount`)
- `backend/src/main/java/com/opspilot/service/ServiceCatalogService.java`
- `frontend/src/lib/types.ts`, `frontend/src/pages/ServiceDetailPage.tsx`

**What changed**

- `metric_samples.synthetic` marks seeded demo points. Real ingestion never sets it (database default `false`), so live telemetry is never labelled as simulated.
- V6 seeds a bounded 23-hour series (15-minute resolution) of three metrics for each of the five demo services in the `opspilot-demo` organization, only when that service has no real samples. Other organizations and real ingestion are untouched.
- The health-history API reports `syntheticSampleCount`; the service page says how many seeded demo points are included and shows a “Demo data” chip. Empty states are unchanged for services without samples.
- Nothing about ingestion, validation or correlation logic changed.

**Tests executed**

- `PostgresMigrationTest` in a real PostgreSQL schema: demo seed produces samples for 5 services, more than 1000 rows, all flagged synthetic; the migration-only schema produces zero samples/events.
- Live SQL after migration and live API.

**Results.** Live: 1,395 synthetic samples across exactly the 5 demo services (279 each = 3 metrics × 93 points); each demo service now has 3 series. `/services/1/health-history` returns `sampleCount 279, syntheticSampleCount 279, series 3`. Services with genuinely no samples (e.g. `audit-check-service-…`) still return empty history.

**Remaining limitation.** The seeded series is a sine-shaped demonstration, not a replay of real traffic; it is labelled in the UI and in the database. New demo services created after migration have no seeded history.

---

## F7 — No trace/span view (Priority 5)

**Original problem.** Trace ids were stored but never shown; incident log rows only showed `requestId` (often “—”).
**Root cause.** `LogEntry` in the frontend omitted `traceId`, and incident log rows had no detail surface.

**Files changed.** `frontend/src/lib/types.ts`, `frontend/src/pages/IncidentDetailPage.tsx`.

**What changed.** Log rows have a collapsible “Trace detail” panel showing trace id, request/span id, logger, HTTP status and latency, event type and error code (all already returned by the API), with wrapping for long values. No API change.

**Tests executed.** Frontend typecheck/build, ESLint, Vitest, Playwright; visual layout measured at 390px (no overflow).
**Result.** Panel renders from live incident logs.
**Remaining limitation.** There is no cross-service span tree or trace search page; the panel exposes the trace metadata already stored per log row.

---

## F8 — Generic error treatment for missing incidents (Priority 5)

**Original problem.** `/incidents/999999` showed “Something went wrong / Try again” for a genuine 404.

**Root cause.** `IncidentDetailPage` rendered `ErrorState` for every failure, including `INCIDENT_NOT_FOUND`.

**Files changed.** `frontend/src/pages/IncidentDetailPage.tsx`.

**What changed.** A not-found response now renders a dedicated empty state: “Incident not found” with the id, an explanation about another organization or an out-of-date link, and a “Back to incidents” action. Other failures still use the retryable error state. The global 404 page already had a dedicated not-found design and was left intact.

**Tests executed.** Frontend build/lint/tests; Playwright sign-in/navigation.
**Result.** Build and tests pass; the not-found branch is code-inspected, not exercised end-to-end in Playwright.
**Remaining limitation.** Detection uses the API error text (“not found”).

---

## F9 — Dead-end VIEWER actions on the dashboard (Priority 5)

**Original problem.** VIEWER saw “Open incident” and “Investigate”, both leading to pages where the action is blocked.

**Root cause.** Dashboard header actions were rendered without a role check.

**Files changed.** `frontend/src/pages/DashboardPage.tsx`.

**What changed.** ADMIN/ENGINEER keep “Open incident” and “Investigate”; VIEWER sees a single “View incidents” action to a page they can read. No API or permission change.

**Tests executed.** Frontend build/lint/tests; Playwright viewer role checks.
**Remaining limitation.** Other read-only pages may still show disabled form controls (they explain read-only access), which is intentional.

---

## F10 — Seeded incidents had no history/timeline (Priority 5)

**Original problem.** Seeded incidents showed “No history yet” while telemetry incidents had events.

**Root cause.** The demo seed inserted incidents without `incident_events` or matching audit history.

**Files changed.** `V6__demo_metric_history_and_incident_timeline.sql`.

**What changed.** V6 adds, once per demo incident, an `INCIDENT_CREATED` event and audit entry, an assignment event where an assignee exists, and a status-change event/audit entry for non-open incidents, with timestamps derived from the incident. It is guarded by `NOT EXISTS`, so it never duplicates rows and never touches non-demo organizations.

**Tests executed.** PostgreSQL migration test; live SQL.
**Results.** INC-1001/1004 have 1–2 events; INC-1002/1003/1005/1006 have 3; matching `INCIDENT` audit history exists. Migration test confirms `incident_events` and audit history are non-empty for the demo seed and empty for a production-only schema.

---

## F11 — sessionStorage token and stateless logout (documented only)

**Original problem.** The bearer token is readable by JavaScript and logout is not server-revocable.

**Assessment.** This is an accepted trade-off for the local portfolio product: HS256 JWT, 30-minute expiry, token in `sessionStorage` (not `localStorage`), every request revalidates the user from the database, and deactivated users lose access immediately. Logout clears the client token and audits the event. Moving to HttpOnly cookies or a server-side denylist would change the authentication architecture (CSRF handling, CORS, ingress) and is out of scope for this phase; the in-product “Session security” card documents the trade-off.

**Files changed.** None (documentation already present in Settings).
**Remaining limitation.** A stolen token remains valid until it expires (≤30 minutes); logout does not revoke it server-side.

---

## Verification summary

| Check                                   | Command / method                                                                     | Result                                                                                                                   |
| --------------------------------------- | ------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------ |
| Backend tests + PostgreSQL migration IT | `OPSPILOT_POSTGRES_IT=true … ./mvnw -B -o clean verify`                              | **83 tests, 0 failures, 0 errors**, BUILD SUCCESS                                                                        |
| Frontend unit tests                     | `npm test` (Vitest)                                                                  | **17 tests, 5 files, all passed**                                                                                        |
| Frontend typecheck + production build   | `npm run build`                                                                      | passed (tsc + vite, 2276 modules)                                                                                        |
| Frontend lint                           | `npm run lint`                                                                       | 0 errors (3 pre-existing fast-refresh warnings)                                                                          |
| Sample service tests                    | `backend/mvnw -f sample-service/pom.xml test`                                        | **9 tests, 0 failures**                                                                                                  |
| Playwright end-to-end                   | `PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000 npx playwright test`                      | **6 tests passed** (auth, viewer restrictions, invalid login, incident→investigation, approval lifecycle)                |
| Live authorization                      | curl against `localhost:8080`                                                        | register 403, bad invitation 400, docs 401, bootstrap refused, VIEWER invite 403, ADMIN invite/revoke OK, org current OK |
| Mobile responsiveness                   | Chromium 390×844 and 1440×900 on `/`, `/investigations`, `/settings`, `/incidents/7` | `scrollWidth === clientWidth` on all                                                                                     |
| Repeated-investigation evidence         | API + SQL on INC-1007                                                                | 5 unique facts / 20 observations, 4 runs preserved                                                                       |
| Demo metric history                     | SQL + `/services/1/health-history`                                                   | 1,395 synthetic samples, 279 per demo service, 3 series                                                                  |
| Full workflow                           | Playwright workflow spec + backend integration tests                                 | telemetry → incident → investigation → approval → execution covered                                                      |

Not run: no GitHub upload, no deployment, no ZIP, no external AI integration. No audit evidence, audit screenshots or audit-created records were deleted; the only new demo rows are the V6 seeded metric/timeline rows and two revoked/expired test invitations created during live verification.

## Unresolved / accepted items

1. Invitation delivery is manual (no email integration) — product scope, documented.
2. Evidence identity for log patterns without a reference id relies on source + description (see F4).
3. Trace view is a per-log detail panel, not a span tree (see F7).
4. Token revocation on logout is not implemented; trade-off documented (see F11).
5. Organization panel is read-only.
6. Seeded metric history is sine-shaped demonstration data, explicitly flagged `synthetic`/“Demo data”.
