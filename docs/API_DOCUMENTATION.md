# OpsPilot AI — API Documentation

## 1. Basics

| Property | Value |
| --- | --- |
| Base path | `/api/v1` |
| Local base URL | `http://localhost:8080/api/v1` |
| Content type | `application/json` |
| Authentication | `Authorization: Bearer <JWT>` |
| Token lifetime | 30 minutes |
| OpenAPI JSON | `/v3/api-docs` |
| Swagger UI | `/swagger-ui.html` |
| Health | `/api/v1/health` (public) |

All timestamps are ISO-8601 UTC instants. IDs are numeric. Enum values are upper case.

### Error envelope

Every handled error has the same shape:

```json
{
  "timestamp": "2026-12-01T04:09:19.364957Z",
  "status": 403,
  "code": "ACCESS_DENIED",
  "message": "You do not have permission to perform this action",
  "path": "/api/v1/audit-logs",
  "details": {},
  "requestId": "4524dd2f-2928-4fd1-afc1-29dcf79dc411"
}
```

`details` is a map of field → message for validation failures and may be empty otherwise. `requestId` appears in server logs and is the value to quote when reporting a problem.

Unmapped paths under `/api/**` are rejected with `404 API_NOT_FOUND` by a filter that runs
*before* the security chain, so a malformed route never becomes a misleading `401`. Wrong
methods on an existing route return `405 METHOD_NOT_ALLOWED` with an `Allow` header.

| Status | Typical codes |
| --- | --- |
| 400 | `VALIDATION_FAILED`, `MALFORMED_REQUEST`, `UNKNOWN_ACTION`, `INVALID_PASSWORD`, `PASSWORD_REUSED`, `TOOL_ARGUMENT_*` |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS` |
| 403 | `ACCESS_DENIED`, `SELF_APPROVAL_FORBIDDEN`, `ADMIN_APPROVAL_REQUIRED`, `NOT_AN_APPROVER`, `ACCOUNT_DISABLED`, `TOOL_FORBIDDEN` |
| 404 | `*_NOT_FOUND`, `UNKNOWN_TOOL`, `API_NOT_FOUND` (unmapped path under `/api/**`) |
| 405 | `METHOD_NOT_ALLOWED` (response includes an `Allow` header) |
| 409 | `APPROVAL_NOT_PENDING`, `APPROVAL_EXPIRED`, `APPROVAL_ALREADY_EXISTS`, `EXECUTION_ALREADY_EXISTS`, `INVALID_INCIDENT_TRANSITION`, `EMAIL_ALREADY_REGISTERED`, `DATA_CONFLICT` |
| 429 | `LOGIN_LOCKED` |
| 500 | `INTERNAL_ERROR` (no stack trace or database detail is returned) |

### Pagination

Paginated responses:

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0,
  "last": true
}
```

Common query parameters: `page` (0-based, default 0), `size` (default 20 or 25), `sort=property,asc|desc`. Sort properties are allowlisted per endpoint; an unsupported property is rejected rather than interpolated.

### Authentication quick start

```bash
TOKEN=$(curl -s http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@opspilot.dev","password":"Admin!Demo2026"}' \
  | jq -r .accessToken)

curl -s http://localhost:8080/api/v1/dashboard/summary \
  -H "Authorization: Bearer $TOKEN" | jq
```

---

## 2. Authentication

### `POST /auth/register` — public

Creates a **VIEWER** account and returns a token.

```json
{
  "email": "new.user@example.com",
  "fullName": "New User",
  "password": "ValidPassword123!"
}
```

Password rules: 12–72 characters, upper case, lower case, digit, symbol. Returns `201` with an auth response, or `409 EMAIL_ALREADY_REGISTERED`.

### `POST /auth/login` — public

```json
{ "email": "engineer@opspilot.dev", "password": "Engineer!Demo2026" }
```

Response:

```json
{
  "accessToken": "<jwt>",
  "tokenType": "Bearer",
  "expiresAt": "2026-12-01T04:39:17.605999Z",
  "user": {
    "id": 2,
    "email": "engineer@opspilot.dev",
    "fullName": "Maya Rodriguez",
    "role": "ENGINEER",
    "active": true,
    "lastLoginAt": "2026-12-01T04:09:17.589Z",
    "createdAt": "2026-08-28T..."
  }
}
```

Five failed attempts for the same `email|IP` lock the pair for 15 minutes (`429 LOGIN_LOCKED`). Unknown accounts and wrong passwords return the same `401 INVALID_CREDENTIALS`.

### `GET /auth/me` — authenticated

Returns the current persisted user. Requires a valid token; a deactivated user is rejected.

### `POST /auth/change-password` — authenticated

```json
{
  "currentPassword": "Engineer!Demo2026",
  "newPassword": "AnotherValidPassword123!"
}
```

Returns `204`. Rejects a wrong current password (`INVALID_PASSWORD`) or reuse (`PASSWORD_REUSED`).

### `POST /auth/logout` — authenticated

Writes a `LOGOUT` audit record and returns `204`. The token is stateless; the client removes it. The token remains cryptographically valid until expiry, so clients must discard it.

---

## 3. Services

### `GET /services` — authenticated

| Parameter | Type | Notes |
| --- | --- | --- |
| `q` | string | Name/description search |
| `environment` | enum | PRODUCTION, STAGING, DEVELOPMENT |
| `healthStatus` | enum | HEALTHY, DEGRADED, DOWN, MAINTENANCE |
| `includeArchived` | boolean | default false |
| `page`, `size` | int | pagination |
| `sort` | string | `name`, `createdAt`, `updatedAt`, `healthStatus`, `environment` |

`ServiceSummary`:

```json
{
  "id": 1,
  "name": "payment-service",
  "description": "Authorisation, capture and refund orchestration for card payments.",
  "environment": "PRODUCTION",
  "owningTeam": "Payments Platform",
  "healthStatus": "DEGRADED",
  "lastHealthCheckAt": "2026-12-01T03:57:00Z",
  "archived": false,
  "activeIncidents": 2,
  "createdAt": "2026-08-13T...",
  "updatedAt": "2026-12-01T03:57:00Z"
}
```

### `GET /services/{id}`

Returns `ServiceDetail`: `service`, `dependencies`, `recentIncidents`, `recentLogs`, `totalIncidents`, `resolvedIncidents`.

### `GET /services/{id}/dependencies`

Returns a list of `{serviceId, name, healthStatus, dependencyType}`.

### `POST /services` — ADMIN

```json
{
  "name": "search-service",
  "description": "Product search and ranking.",
  "environment": "STAGING",
  "owningTeam": "Discovery",
  "healthStatus": "HEALTHY",
  "dependencyIds": [1, 4]
}
```

Name rules: lowercase letters, digits and hyphens; 2–120 characters. Returns `201`.

### `PUT /services/{id}` — ADMIN

Same body as create. Updating an archived service is rejected.

### `POST /services/{id}/archive` — ADMIN

Sets `archived=true`; historical incidents and logs remain.

### `POST /services/{id}/health-check` — ADMIN, ENGINEER

Derives health from the last 24 hours of stored logs and returns:

```json
{
  "serviceId": 1,
  "previousStatus": "HEALTHY",
  "currentStatus": "DEGRADED",
  "rationale": "3 error events and elevated error ratio in the last 24 hours.",
  "checkedAt": "...",
  "errorCount24h": 3,
  "totalCount24h": 17
}
```

This is a simulation over stored data; no external probe is made.

### `GET /services/{id}/health-history` — authenticated

Returns stored metric samples for one service, grouped by metric name in
occurrence order. Never contacts the service.

| Parameter | Type | Default |
| --- | --- | --- |
| `hours` | int, clamped to 1–720 | 24 |

```json
{
  "serviceId": 1,
  "serviceName": "payment-service",
  "healthStatus": "DEGRADED",
  "from": "...",
  "to": "...",
  "windowHours": 24,
  "sampleCount": 3,
  "series": [
    {
      "metricName": "cpu.usage",
      "unit": "percent",
      "points": [{ "occurredAt": "...", "value": 62.5 }]
    }
  ]
}
```

---

## 4. Incidents

### `GET /incidents` — authenticated

| Parameter | Type |
| --- | --- |
| `q` | string (reference, title, description) |
| `status` | OPEN, INVESTIGATING, MITIGATING, RESOLVED |
| `severity` | LOW, MEDIUM, HIGH, CRITICAL |
| `serviceId`, `assigneeId` | long |
| `page`, `size` | int |
| `sort` | `createdAt`, `updatedAt`, `severity`, `status`, `reference`, `title` |

`IncidentSummary` includes `id`, `reference`, `title`, `severity`, `status`, `serviceId`, `serviceName`, `assignedTo` (user summary or null), `createdAt`, `updatedAt`, `resolvedAt`.

### `GET /incidents/{id}`

Returns:

```json
{
  "incident": { "...": "IncidentSummary" },
  "description": "Full incident description",
  "allowedNextStatuses": ["INVESTIGATING", "MITIGATING", "RESOLVED"],
  "history": [
    {
      "action": "INCIDENT_CREATED",
      "actorEmail": "engineer@opspilot.dev",
      "outcome": "SUCCESS",
      "details": "INC-1001 CRITICAL on payment-service",
      "occurredAt": "..."
    }
  ],
  "investigationCount": 1
}
```

### `GET /incidents/{id}/logs`

Returns up to the most recent related log events for the incident.

### `GET /incidents/{id}/evidence` — authenticated

Flattens the evidence from every investigation run on the incident, highest
weight first, so the timeline can be read without opening each run. Each row keeps
the investigation it came from, the rule key, the observed fact (type, source,
description, weight, timestamp) and the confidence of the hypothesis it supports –
the UI renders facts and inferences separately:

```json
[
  {
    "id": 12,
    "investigationId": 4,
    "ruleKey": "database_connection_exhaustion",
    "type": "LOG",
    "source": "application_logs",
    "description": "7 connection-pool timeout errors in the last 30 minutes.",
    "weight": 90,
    "hypothesisConfidence": 82,
    "referenceId": "req-db-0",
    "observedAt": "..."
  }
]
```

Incidents with no investigation yet return an empty array.

### `POST /incidents` — ADMIN, ENGINEER

```json
{
  "title": "Checkout latency spike",
  "description": "p95 latency exceeded 4 seconds after the last release.",
  "severity": "HIGH",
  "serviceId": 1,
  "assigneeId": 2
}
```

`assigneeId` is optional. Returns `201` with `IncidentDetail`. A temporary reference is generated as `INC-` plus an 8-character UUID prefix.

### `PUT /incidents/{id}` — ADMIN, ENGINEER

```json
{ "title": "...", "description": "...", "severity": "CRITICAL" }
```

Resolved incidents cannot be edited.

### `PATCH /incidents/{id}/status` — ADMIN, ENGINEER

```json
{ "status": "MITIGATING", "note": "Pool increased and traffic shifted." }
```

Only transitions returned by `allowedNextStatuses` are accepted. `RESOLVED` sets `resolvedAt`; later updates are rejected.

### `PATCH /incidents/{id}/assign` — ADMIN, ENGINEER

```json
{ "assigneeId": 3 }
```

`null` unassigns. The assignee must be an active ADMIN or ENGINEER.

### `POST /incidents/{id}/investigate` — ADMIN, ENGINEER

Runs the deterministic engine synchronously and returns `InvestigationDetail`. This is the only supported way to create an investigation; it is also audited. See section 6.

---

## 5. Logs

### `GET /logs` and `GET /logs/search` — authenticated

Both endpoints accept identical parameters and behave the same:

| Parameter | Type | Notes |
| --- | --- | --- |
| `q` | string | Message, event type, request id, error code, logger |
| `serviceId` | long | |
| `incidentId` | long | |
| `severity` | enum | DEBUG, INFO, WARN, ERROR, FATAL |
| `from`, `to` | ISO instant | inclusive range on `occurredAt` |
| `page`, `size` | int | default 25 |
| `sort` | string | `occurredAt`, `severity`, `httpStatus`, `latencyMs`, `id` |

`LogEntry`:

```json
{
  "id": 1,
  "serviceId": 1,
  "serviceName": "payment-service",
  "incidentId": 1,
  "incidentReference": "INC-1001",
  "occurredAt": "2026-11-30T23:49:21Z",
  "severity": "ERROR",
  "message": "HikariPool-1 - Connection is not available, request timed out after 30001ms",
  "eventType": "DATABASE_CONNECTION_TIMEOUT",
  "httpStatus": 500,
  "latencyMs": 30012,
  "requestId": "req-pay-1001",
  "logger": "com.opspilot.payment.LedgerClient",
  "errorCode": "POOL_TIMEOUT"
}
```

Logs are read-only; there is no ingestion endpoint.

---

## 6. Investigations

### `GET /investigations` — authenticated

| Parameter | Type |
| --- | --- |
| `incidentId` | long, optional |
| `page`, `size` | int |
| `sort` | `createdAt`, `confidence`, `status`, `durationMs` |

### `GET /investigations/{id}` — authenticated

```json
{
  "investigation": {
    "id": 1,
    "incidentId": 1,
    "incidentReference": "INC-1001",
    "incidentTitle": "Payment authorisation failures under load",
    "status": "COMPLETED",
    "engine": "RULE_BASED_V1",
    "confidence": 78,
    "summary": "Primary hypothesis: Database connection pool exhaustion (rule score 78)...",
    "initiatedBy": "engineer@opspilot.dev",
    "startedAt": "...",
    "completedAt": "...",
    "durationMs": 42,
    "createdAt": "..."
  },
  "hypotheses": [
    {
      "ruleKey": "DATABASE_CONNECTION_EXHAUSTION",
      "title": "Database connection pool exhaustion",
      "explanation": "Repeated connection timeouts or pool saturation means...",
      "confidence": 78,
      "evidence": [
        {
          "id": 1,
          "type": "LOG_PATTERN",
          "source": "application_logs",
          "description": "4 database connection failures were recorded in the last 72 hours.",
          "weight": 25,
          "referenceId": null
        }
      ]
    }
  ],
  "recommendations": [
    {
      "actionKey": "SCALE_CONNECTION_POOL",
      "actionLabel": "Increase database connection pool size",
      "riskLevel": "MEDIUM",
      "rationale": "Raises the maximum pool size...",
      "approvalId": 1,
      "approvalStatus": "PENDING"
    }
  ],
  "approvals": [ { "...": "ApprovalSummary" } ]
}
```

Notes:

- `confidence` is the derived rule score plus supporting-rule bonus, not a probability.
- Evidence `weight` is explanatory; it does not feed the final formula.
- If no rule matches, `confidence` is 15 and both hypotheses and recommendations are empty. The summary says so explicitly.

### `POST /incidents/{id}/investigate`

No body. Returns the same `InvestigationDetail` and persists:

- the investigation (engine, confidence, summary, timing),
- every evidence row,
- ranked recommendations,
- audit `INVESTIGATION_COMPLETED` with duration and confidence.

---

## 7. Approvals

### `GET /approvals` — authenticated

| Parameter | Type |
| --- | --- |
| `status` | PENDING, APPROVED, REJECTED, EXPIRED |
| `incidentId` | long |
| `page`, `size` | int |
| `sort` | `requestedAt`, `decidedAt`, `status`, `riskLevel` |

Listing triggers lazy expiry of due requests.

`ApprovalSummary` includes `id`, `incidentId`, `incidentReference`, `investigationId`, `actionKey`, `actionLabel`, `riskLevel`, `status`, `requestedById`, `requestedBy`, `requestedAt`, `expiresAt`, `reviewedById`, `reviewedBy`, `decidedAt`, `decisionReason`, `executionId`, `executionStatus`.

### `GET /approvals/{id}`

Returns `ApprovalDetail`:

```json
{
  "approval": { "...": "ApprovalSummary" },
  "parameters": {
    "serviceId": 1,
    "serviceName": "payment-service",
    "incidentId": 1,
    "investigationId": 1,
    "mode": "SIMULATED",
    "justification": "Pool waiters are exhausting the authorisation path."
  },
  "investigationConfidence": 78,
  "executions": []
}
```

### `POST /approvals` — ADMIN, ENGINEER

```json
{
  "investigationId": 1,
  "actionKey": "SCALE_CONNECTION_POOL",
  "justification": "Pool waiters are exhausting the authorisation path."
}
```

Rules:

- action must be in that investigation's recommendations (`ACTION_NOT_RECOMMENDED`),
- no existing PENDING/APPROVED request for the same investigation/action (`APPROVAL_ALREADY_EXISTS`),
- the requester becomes `requestedById`,
- expiry is 24 hours,
- parameters are built server-side; the client cannot inject arbitrary execution parameters.

Returns `201 ApprovalSummary`.

### `POST /approvals/{id}/approve` — ADMIN, ENGINEER

```json
{ "note": "Approved after reviewing the cited evidence." }
```

Enforcement:

- not the requester (`SELF_APPROVAL_FORBIDDEN`, audited as DENIED),
- status PENDING (`APPROVAL_NOT_PENDING`),
- not expired (`APPROVAL_EXPIRED`),
- HIGH risk requires ADMIN (`ADMIN_APPROVAL_REQUIRED`),
- action still in the allowlist,
- no existing execution (`EXECUTION_ALREADY_EXISTS`).

On success the approval becomes APPROVED, one simulated execution row is created, toggle audit rows `APPROVAL_APPROVED` and `ACTION_EXECUTED` are written, and `ApprovalDetail` is returned.

### `POST /approvals/{id}/reject` — ADMIN, ENGINEER

```json
{ "reason": "Draining traffic would remove the only healthy capacity." }
```

Reason is required (max 500). Rejection creates no execution. Returns `ApprovalDetail`.

---

## 8. Executions

### `GET /executions` — ADMIN, ENGINEER

| Parameter | Default |
| --- | --- |
| `page` | 0 |
| `size` | 20 |
| `sort` | `startedAt,desc` (`startedAt`, `completedAt`, `status`) |

`ExecutionSummary` includes the approval id, incident reference, action key/label, status (`SUCCEEDED`/`FAILED`), outcome, executor, start/completion times and duration.

### `GET /executions/{id}` — ADMIN, ENGINEER

Returns one execution. Executions cannot be created through this API; they exist only as the result of an approved request.

---

## 9. Audit logs

### `GET /audit-logs` — ADMIN only

| Parameter | Type |
| --- | --- |
| `action` | partial, case-insensitive |
| `actorEmail` | partial, case-insensitive |
| `entityType` | exact, case-insensitive |
| `outcome` | SUCCESS, FAILURE, DENIED |
| `from`, `to` | ISO instant |
| `page`, `size` | default 25 |
| `sort` | `createdAt`, `action`, `actorEmail`, `outcome` |

```json
{
  "id": 13,
  "actorId": 2,
  "actorEmail": "engineer@opspilot.dev",
  "action": "APPROVAL_SELF_DECISION_BLOCKED",
  "entityType": "APPROVAL",
  "entityId": "1",
  "outcome": "DENIED",
  "details": "Attempted to decide their own approval request",
  "ipAddress": "127.0.0.1",
  "createdAt": "2026-12-01T04:09:19Z"
}
```

Audit records are append-only through the API.

---

## 10. Dashboard

### `GET /dashboard/summary` — authenticated

```json
{
  "totalServices": 5,
  "healthyServices": 2,
  "degradedServices": 2,
  "downServices": 1,
  "activeIncidents": 4,
  "criticalIncidents": 1,
  "resolvedIncidents": 2,
  "averageResolutionMinutes": 143,
  "pendingApprovals": 2,
  "recentActivity": [ { "...": "AuditEntry" } ]
}
```

### `GET /dashboard/metrics` — authenticated

```json
{
  "healthDistribution": [
    { "status": "HEALTHY", "count": 2 },
    { "status": "DEGRADED", "count": 2 },
    { "status": "DOWN", "count": 1 }
  ],
  "severityBreakdown": [
    { "severity": "CRITICAL", "count": 1 },
    { "severity": "HIGH", "count": 2 }
  ],
  "incidentTrend": [
    { "date": "2026-11-18", "created": 0, "resolved": 0 }
  ],
  "averageResolutionMinutes": 143,
  "investigationsLast7Days": 2
}
```

The trend is a continuous 14-day series; missing days are filled with zero.

---

## 11. Users

| Endpoint | Role | Purpose |
| --- | --- | --- |
| `GET /users` | ADMIN | List all users |
| `GET /users/engineers` | ADMIN, ENGINEER | Assignable active ADMIN/ENGINEER users |
| `PATCH /users/{id}/role` | ADMIN | `{ "role": "ENGINEER" }` |
| `PATCH /users/{id}/status` | ADMIN | `{ "active": false }` |

Self-protection: an administrator cannot change their own role or deactivate their own account, and the service prevents removing the last active administrator.

---

## 12. Agent tools

### `GET /agent/tools` — authenticated

Returns descriptors:

```json
{
  "key": "inspect_database_connections",
  "name": "Inspect database connections",
  "description": "Read-only pool and connection diagnostics for a simulated service.",
  "allowedRoles": ["ADMIN", "ENGINEER"],
  "inputSchema": {
    "type": "object",
    "required": ["serviceId"],
    "properties": {
      "serviceId": {
        "type": "integer",
        "minimum": 1,
        "description": "Service id"
      }
    }
  },
  "simulation": true
}
```

Registered tools:

| Key | Purpose |
| --- | --- |
| `get_service_health` | Health summary for a service |
| `search_application_logs` | Filtered log search |
| `get_recent_incidents` | Recent incidents, optionally by service |
| `inspect_database_connections` | Simulated pool diagnostics |
| `get_service_dependencies` | Declared dependency edges |
| `run_connection_diagnostics` | Simulated dependency connectivity probe |

### `POST /agent/tools/{key}/execute` — ADMIN, ENGINEER

```json
{ "arguments": { "serviceId": 1 } }
```

Response:

```json
{
  "toolKey": "inspect_database_connections",
  "executedAt": "2026-12-01T04:10:00Z",
  "durationMs": 3,
  "output": { "service": "payment-service", "mode": "SIMULATED" }
}
```

Validation: unknown key → 404; role denied → 403 + audit; missing/unknown/ill-typed argument or out-of-range integer → 400. Every call is audited.

---

## 13. Health

### `GET /health` — public

```json
{
  "status": "UP",
  "application": "opspilot-ai",
  "version": "1.0.0",
  "database": "UP",
  "timestamp": "2026-12-01T04:09:16.872870Z"
}
```

Returns `503` with `status: DOWN` when the database is unreachable. This endpoint performs a real JDBC validation with a 2-second timeout.

### Actuator

| Path | Access | Profiled |
| --- | --- | --- |
| `/actuator/health` | public | all |
| `/actuator/info` | authenticated (not exposed in prod) | dev |
| `/actuator/metrics` | authenticated (not exposed in prod) | dev |

---

## 14. Endpoint summary

| Method | Path | Roles |
| --- | --- | --- |
| POST | `/auth/register` | public |
| POST | `/auth/login` | public |
| GET | `/auth/me` | any authenticated |
| POST | `/auth/change-password` | any authenticated |
| POST | `/auth/logout` | any authenticated |
| GET | `/services` | any authenticated |
| GET | `/services/{id}` | any authenticated |
| GET | `/services/{id}/dependencies` | any authenticated |
| POST | `/services` | ADMIN |
| PUT | `/services/{id}` | ADMIN |
| POST | `/services/{id}/archive` | ADMIN |
| POST | `/services/{id}/health-check` | ADMIN, ENGINEER |
| GET | `/services/{id}/health-history` | any authenticated |
| GET | `/incidents` | any authenticated |
| GET | `/incidents/{id}` | any authenticated |
| GET | `/incidents/{id}/logs` | any authenticated |
| GET | `/incidents/{id}/evidence` | any authenticated |
| POST | `/incidents` | ADMIN, ENGINEER |
| PUT | `/incidents/{id}` | ADMIN, ENGINEER |
| PATCH | `/incidents/{id}/status` | ADMIN, ENGINEER |
| PATCH | `/incidents/{id}/assign` | ADMIN, ENGINEER |
| POST | `/incidents/{id}/investigate` | ADMIN, ENGINEER |
| GET | `/logs` | any authenticated |
| GET | `/logs/search` | any authenticated |
| GET | `/investigations` | any authenticated |
| GET | `/investigations/{id}` | any authenticated |
| GET | `/approvals` | any authenticated |
| GET | `/approvals/{id}` | any authenticated |
| POST | `/approvals` | ADMIN, ENGINEER |
| POST | `/approvals/{id}/approve` | ADMIN, ENGINEER |
| POST | `/approvals/{id}/reject` | ADMIN, ENGINEER |
| GET | `/executions` | ADMIN, ENGINEER |
| GET | `/executions/{id}` | ADMIN, ENGINEER |
| GET | `/audit-logs` | ADMIN |
| GET | `/dashboard/summary` | any authenticated |
| GET | `/dashboard/metrics` | any authenticated |
| GET | `/users` | ADMIN |
| GET | `/users/engineers` | ADMIN, ENGINEER |
| PATCH | `/users/{id}/role` | ADMIN |
| PATCH | `/users/{id}/status` | ADMIN |
| GET | `/agent/tools` | any authenticated |
| POST | `/agent/tools/{key}/execute` | ADMIN, ENGINEER |
| GET | `/health` | public |

---

## 15. End-to-end curl walkthrough

```bash
BASE=http://localhost:8080/api/v1

# 1. Sign in as an engineer.
ENG=$(curl -s $BASE/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"engineer@opspilot.dev","password":"Engineer!Demo2026"}' | jq -r .accessToken)

# 2. Find an incident.
curl -s "$BASE/incidents?status=OPEN&size=5" -H "Authorization: Bearer $ENG" | jq '.content[] | {id,reference,title}'

# 3. Run the investigation engine.
curl -s -X POST $BASE/incidents/1/investigate -H "Authorization: Bearer $ENG" | jq '{confidence:.investigation.confidence, hypotheses:[.hypotheses[].title], recommendations:[.recommendations[].actionKey]}'

# 4. Request approval for a recommended action.
curl -s -X POST $BASE/approvals -H "Authorization: Bearer $ENG" -H 'Content-Type: application/json' \
  -d '{"investigationId":1,"actionKey":"RUN_CONNECTION_DIAGNOSTICS","justification":"Collect pool metrics."}' | jq

# 5. Sign in as an administrator and decide it.
ADMIN=$(curl -s $BASE/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@opspilot.dev","password":"Admin!Demo2026"}' | jq -r .accessToken)

curl -s -X POST $BASE/approvals/1/approve -H "Authorization: Bearer $ADMIN" \
  -H 'Content-Type: application/json' -d '{"note":"Evidence reviewed."}' | jq '.approval.status, .executions'

# 6. Inspect the audit trail.
curl -s "$BASE/audit-logs?size=10" -H "Authorization: Bearer $ADMIN" | jq '.content[] | {action,outcome,details}'
```

IDs differ per database; use the ids returned by your own requests.

---

## 16. Versioning

The path is versioned (`/api/v1`). Breaking changes should introduce `/api/v2`; additive fields are safe because clients ignore unknown JSON properties. The OpenAPI document is generated from the controllers and DTOs at runtime and is the source of truth for exact schemas.
