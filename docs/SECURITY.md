# OpsPilot AI — Security

## 1. Scope and threat model

OpsPilot is a demonstration application, but it is built with production-shaped security boundaries. The assets worth protecting are:

| Asset                | Why it matters                                        |
| -------------------- | ----------------------------------------------------- |
| User credentials     | Password reuse makes leaks damaging beyond this app   |
| Session tokens       | A valid JWT grants API access until expiry            |
| Approval integrity   | A compromised approval path defeats the human control |
| Audit trail          | The record of who did what must remain trustworthy    |
| Database credentials | Full data access if leaked                            |
| JWT signing secret   | Allows forging any identity                           |

The primary threats considered are credential stuffing, horizontal/vertical privilege escalation, self-approval, replay of an already-executed approval, SQL injection, CORS misuse, secret leakage and excessive error disclosure. The system is not hardened against a compromised host or a malicious database administrator; those are out of scope.

## 2. Authentication

### 2.1 Passwords

- BCrypt with cost factor **12** (`BCryptPasswordEncoder(12)`).
- Password policy: 12–72 characters, at least one lowercase, one uppercase, one digit and one symbol.
- The backend enforces the same constraints with Jakarta Validation; the frontend mirrors them with Zod for immediate feedback.
- Passwords are never logged, returned or stored in plaintext.
- Password change requires the current password and rejects reuse of the same password.
- The seeded demo hashes use the `$2y$` prefix, which Spring Security's BCrypt implementation accepts.

### 2.2 Login abuse protection

`LoginAttemptService` throttles by `email|clientIp`:

- maximum **5** failed attempts,
- **15-minute** lock,
- failure counters reset on success,
- a locked attempt returns HTTP `429` with `LOGIN_LOCKED` and an audit row.

A dummy BCrypt hash is verified when the email does not exist, reducing the timing difference between an unknown account and a wrong password. The error message is deliberately identical: `Invalid email or password`.

This is in-memory throttling per instance. A multi-instance deployment should move the counter to Redis or a database table and add a global IP-based limiter.

### 2.3 JWT lifecycle

| Property       | Value                                                                           |
| -------------- | ------------------------------------------------------------------------------- |
| Algorithm      | HS256                                                                           |
| Expiry         | 30 minutes (`OPSPILOT_JWT_EXPIRATION_MINUTES`)                                  |
| Secret         | `OPSPILOT_JWT_SECRET`, minimum 32 bytes, required with no default in production |
| Transport      | `Authorization: Bearer <token>`                                                 |
| Storage        | `sessionStorage` in the SPA                                                     |
| Refresh tokens | None                                                                            |
| Revocation     | None; short expiry bounds the window                                            |
| Logout         | Client discards the token; an audit record is written                           |

The authentication filter verifies the signature and expiry, then loads the user from the database **on every request**. Deactivated or deleted accounts are rejected even if the token has not expired. The filter never trusts a role claim alone for method authorization; the principal is built from the current persisted role.

**Trade-off:** a stolen token remains usable until expiry, and logout cannot invalidate it server-side. A production system should add refresh-token rotation with hashed storage, revocation on logout/password change, and a denylist or token-version claim. This limitation is stated in the README and should be mentioned in an interview.

### 2.4 Registration and onboarding

- Registration is **invitation-only**. An ADMIN creates a single-use invitation bound to one email address and one role; the token is stored only as a SHA-256 hash, expires after 72 hours and is returned once.
- `POST /auth/register` requires the invitation token. It cannot choose an organization or a role, so it cannot escalate privileges or join an unintended tenant.
- Duplicate emails return `409 EMAIL_ALREADY_REGISTERED`; wrong email, revocation, expiry and reuse are rejected with distinct error codes.
- A one-time first-run bootstrap (`POST /auth/bootstrap`) creates the first administrator only when the installation has no users or organizations. It requires `OPSPILOT_BOOTSTRAP_TOKEN` from the environment (at least 32 characters, no default) and is refused after the first account exists.
- `POST /organizations` is ADMIN-only, so an invited member cannot provision a second tenant.
- Administrators can still add a member directly with a temporary password in **Settings → Team access**.
- There is no public endpoint to change roles or status.

## 3. Authorization

### 3.1 Role matrix

| Capability                                  | ADMIN | ENGINEER | VIEWER |
| ------------------------------------------- | :---: | :------: | :----: |
| Sign in, view own profile, change password  |   ✓   |    ✓     |   ✓    |
| Dashboard, services, incidents, logs (read) |   ✓   |    ✓     |   ✓    |
| Investigations and approvals (read)         |   ✓   |    ✓     |   ✓    |
| Create/update/archive services              |   ✓   |    —     |   —    |
| Run simulated service health check          |   ✓   |    ✓     |   —    |
| Create/update incidents, status, assignment |   ✓   |    ✓     |   —    |
| Run an investigation                        |   ✓   |    ✓     |   —    |
| Execute agent tools                         |   ✓   |    ✓     |   —    |
| Request an approval                         |   ✓   |    ✓     |   —    |
| Approve/reject an approval                  |   ✓   |    ✓     |   —    |
| Approve a HIGH risk request                 |   ✓   |    —     |   —    |
| View executions                             |   ✓   |    ✓     |   —    |
| Manage users (list, role, status)           |   ✓   |    —     |   —    |
| View audit logs                             |   ✓   |    —     |   —    |

Authorization is enforced in three places:

1. `SecurityConfig`: only auth, health and actuator health/info are public; API documentation requires ADMIN; everything else requires a valid token.
2. `@PreAuthorize` on controller methods for coarse role checks.
3. Domain services for rules that roles cannot express — self-decision, HIGH risk, terminal incident states, duplicate approvals and execution preconditions.

The React route guard is a UX convenience only. Removing it does not bypass the API.

### 3.2 Incident immutability

Resolved incidents cannot be updated or transitioned further. The allowed transitions are:

```
OPEN → INVESTIGATING | MITIGATING | RESOLVED
INVESTIGATING → MITIGATING | RESOLVED
MITIGATING → RESOLVED
RESOLVED → terminal
```

Invalid transitions return `409 INVALID_INCIDENT_TRANSITION`.

## 4. Human approval integrity

The approval workflow is the most security-sensitive feature. The following rules are enforced **server-side**:

| Rule                                                 | Enforcement                                                                              |
| ---------------------------------------------------- | ---------------------------------------------------------------------------------------- |
| Only recommended actions can be requested            | Action must be present in the investigation's persisted recommendations                  |
| Only catalogued actions can execute                  | `ActionCatalog.require` before execution                                                 |
| Requester cannot approve or reject their own request | `ApprovalService.requireIndependentApprover`; attempted violation is audited as `DENIED` |
| Only ADMIN/ENGINEER can decide                       | Method security + service role check                                                     |
| HIGH risk requires ADMIN                             | Explicit check before approval                                                           |
| Only PENDING can be decided                          | Status check; `409 APPROVAL_NOT_PENDING`                                                 |
| Expired cannot execute                               | Expiry check at decision and again at execution                                          |
| Rejection needs a reason                             | Bean Validation + service                                                                |
| One execution per approval                           | Service check + `UNIQUE (approval_request_id)`                                           |
| Approval and execution are atomic                    | Single transaction; failure rolls back both                                              |

The approval window is **24 hours**. Expiry is evaluated when approvals are listed or fetched, and again immediately before approval and execution.

## 5. Input validation and injection

- All request bodies use DTOs with Jakarta Validation annotations (`@NotBlank`, `@Size`, `@Email`, `@Pattern`, ranges, enums).
- JPA repositories and Criteria specifications use bound parameters; there is no string-concatenated SQL in application code.
- Flyway migrations are static SQL.
- Sort parameters are checked against an allowlist per endpoint before building a `Sort`, preventing property-injection errors.
- Pagination size is bounded by the shared pagination utility before a `Pageable` is built.
- JSON request bodies are parsed by Jackson with default typing disabled.
- Error responses do not echo stack traces, SQL or internal class names.

## 6. Transport, CORS and headers

- CORS uses an explicit origin list from `OPSPILOT_CORS_ALLOWED_ORIGINS`; wildcards are not used in code.
- Allowed methods: GET, POST, PUT, PATCH, DELETE, OPTIONS.
- Allowed headers: Authorization, Content-Type, Accept, X-Request-Id.
- Credentials are disabled (`allowCredentials(false)`) because authentication uses a bearer header, not cookies.
- CSRF is disabled because the API is stateless and does not use cookie-based sessions. This is safe only while tokens are sent explicitly in the Authorization header.
- Session creation is `STATELESS`.
- Response headers set by Spring Security include `X-Content-Type-Options: nosniff` and `X-Frame-Options: DENY`.
- HTTPS is terminated by the platform (Render/Vercel). The backend trusts forwarded headers to build correct URLs.

Do not widen CORS to `*` for convenience. In production set exactly the Vercel origin, for example `https://your-frontend.vercel.app`.

## 7. Secrets management

| Secret                | Where                                                          |
| --------------------- | -------------------------------------------------------------- |
| `OPSPILOT_JWT_SECRET` | Environment variable / platform secret store; required in prod |
| `SPRING_DATASOURCE_*` | Environment variable / platform secret store                   |
| API keys              | None; the application does not call paid services              |

- `.env` is ignored by git; only `.env.example` is committed.
- The production profile has **no default** for the JWT secret, so startup fails if it is missing.
- Never log the secret or echo it in a deployment command.
- Rotate the JWT secret if it is exposed; all existing sessions immediately become invalid.
- Render can generate the JWT secret via `render.yaml`; Supabase credentials must be pasted into Render's secret settings.

## 8. Audit logging

Every sensitive action is appended to `audit_logs` with actor, action, entity, outcome, timestamp and IP.

Notable events:

- `LOGIN_SUCCEEDED`, `LOGIN_FAILED`, `LOGIN_BLOCKED`, `LOGOUT`
- `USER_REGISTERED`, `PASSWORD_CHANGED`, `PASSWORD_CHANGE_FAILED`
- `SERVICE_CREATED/UPDATED/ARCHIVED`, `SERVICE_HEALTH_CHECKED`
- `INCIDENT_CREATED/UPDATED/STATUS_CHANGED/ASSIGNED`
- `INVESTIGATION_STARTED/COMPLETED/FAILED`
- `TOOL_EXECUTED`, `TOOL_CALL_DENIED`, `TOOL_EXECUTION_FAILED`
- `APPROVAL_REQUESTED`, `APPROVAL_APPROVED`, `APPROVAL_REJECTED`, `APPROVAL_SELF_DECISION_BLOCKED`, `APPROVAL_EXPIRED`
- `ACTION_EXECUTED`
- permission failures handled by the access-denied handler

Audit details are safe summaries, not request bodies. Passwords and tokens are never written. The audit table is append-only through the application; there is no update or delete API. Database-level deletion protection is not implemented and would require restricted credentials or a trigger in a higher-assurance deployment.

## 9. Actuator and documentation exposure

Development (`application.yml`):

- exposes `health`, `info`, `metrics`,
- health is public; info and metrics require authentication,
- API documentation is **disabled by default**; when `OPSPILOT_API_DOCS_ENABLED=true` it requires an ADMIN session.

Production (`application-prod.yml`):

- exposes only `health`,
- hides health details,
- reduces the Actuator surface so `info`, `metrics` and `env` are not available.

Springdoc paths (`/v3/api-docs`, `/swagger-ui/**`) are ADMIN-only and disabled unless `OPSPILOT_API_DOCS_ENABLED=true`. Enabling them with a `prod`/`production` profile makes the application fail at startup (`ApiDocsGuard`), so a production deployment cannot expose anonymous API documentation. Developers who opt in locally still need an ADMIN token.

No database credentials or environment values are exposed by `/actuator/info` (`env` endpoint is not exposed).

## 10. Error handling

Errors use a consistent JSON envelope:

```json
{
  "timestamp": "2026-11-30T12:34:56Z",
  "status": 403,
  "code": "SELF_APPROVAL_FORBIDDEN",
  "message": "You cannot approve or reject your own request",
  "path": "/api/v1/approvals/1/approve",
  "details": {},
  "requestId": "..."
}
```

- Validation errors return `400` with field details.
- Authentication failures return `401` without revealing whether the account exists.
- Authorization failures return `403`.
- Conflicts (invalid state, duplicate) return `409`.
- Lockout returns `429`.
- Unexpected exceptions return a generic `500` and are logged server-side without exposing internals.

## 11. Production checklist

- [ ] Set a unique `OPSPILOT_JWT_SECRET` of at least 32 random bytes.
- [ ] Set `SPRING_PROFILES_ACTIVE=prod`.
- [ ] Use a dedicated database user; grant only the required schema privileges.
- [ ] Use SSL for the database connection (`sslmode=require` or the Supabase pooler default).
- [ ] Confirm Flyway applied V1, V3, V4, V5 and V6 (no V2) in production.
- [ ] Set `OPSPILOT_CORS_ALLOWED_ORIGINS` to the exact Vercel domain.
- [ ] Set a random `OPSPILOT_BOOTSTRAP_TOKEN` (≥32 characters) before first start, create the first administrator through `POST /auth/bootstrap` (or the First-run setup form), then remove the variable and restart.
- [ ] Leave `OPSPILOT_API_DOCS_ENABLED=false` in production.
- [ ] Remove the seeded demo accounts if a database was copied from development.
- [ ] Rotate all demonstration passwords.
- [ ] Confirm `/actuator/health` is public and `/actuator/env` is not.
- [ ] Put the API behind HTTPS only.
- [ ] Add refresh-token rotation/revocation before handling real credentials.
- [ ] Add centralised log aggregation and alerting on `LOGIN_BLOCKED`, `APPROVAL_SELF_DECISION_BLOCKED` and repeated `403`s.
- [ ] Back up the database and test a restore.

Create the first production administrator with the one-time bootstrap:

```bash
curl -X POST https://<api>/api/v1/auth/bootstrap \
  -H 'Content-Type: application/json' \
  -d '{"email":"you@example.com","fullName":"Your Name","password":"<strong-password>","organizationName":"Your Organization","bootstrapToken":"<OPSPILOT_BOOTSTRAP_TOKEN>"}'
```

Bootstrap returns `409 BOOTSTRAP_ALREADY_COMPLETED` once any organization or user exists. Remove `OPSPILOT_BOOTSTRAP_TOKEN` from the environment immediately after the first administrator is created; subsequent accounts join through invitations or the admin team panel. No SQL role promotion is required.

## 12. Known gaps and hardening roadmap

| Gap                              | Risk                            | Mitigation                                                         |
| -------------------------------- | ------------------------------- | ------------------------------------------------------------------ |
| No refresh/revocation            | Stolen token valid up to 30 min | Short expiry; add rotation + denylist                              |
| In-memory login throttle         | Per-instance only               | Move to Redis/database                                             |
| Tokens in `sessionStorage`       | XSS could read them             | CSP, output encoding, consider HttpOnly cookies + CSRF tokens      |
| API docs enabled accidentally    | API schema disclosure           | Disabled by default; ADMIN-only; startup fails with a prod profile |
| Audit rows deletable by DB owner | Trail tampering                 | Restricted DB role, append-only storage/WORM                       |
| No MFA                           | Credential compromise           | Add TOTP/WebAuthn for ADMIN                                        |
| No per-tenant isolation          | Single tenant by design         | Add tenant id and row-level security if multi-tenant               |
| Demo data in dev                 | Known credentials               | Flyway location separation prevents production seeding             |
