# OpsPilot AI — Architecture

## 1. Goals

OpsPilot AI is a demonstration of a production-shaped incident-response system. The architecture optimises for:

1. **Evidence over assertion** — every investigation conclusion is traceable to persisted data.
2. **Separation of duties** — no requester can approve their own action; high-risk actions need an administrator.
3. **Deterministic behaviour** — identical evidence produces identical findings, so the engine is unit-testable.
4. **Explicit security boundaries** — authorization is enforced in the API and again in domain services.
5. **Operability** — health checks, metrics, audit records and structured errors are first-class.

The system is intentionally a modular monolith. A single Spring Boot deployable keeps transactions and the approval invariants simple; the package boundaries make later service extraction possible.

## 2. System context

```mermaid
flowchart LR
    User[Engineer / Admin / Viewer] -->|HTTPS| SPA[React SPA<br/>Vercel]
    SPA -->|Bearer JWT<br/>/api/v1| API[Spring Boot API<br/>Render / Docker]
    API -->|JPA + Flyway| DB[(PostgreSQL<br/>Supabase or local)]
    API -->|rules + evidence| Engine[RuleBasedInvestigationEngine]
    Engine --> API
    API -->|allowlisted calls| Tools[Agent Tool Registry]
    API -->|records| Audit[(audit_logs)]
    Operator[Operator] -->|health / metrics| Actuator[Actuator]
    Actuator --> API
```

There are no outbound calls to monitoring systems, LLM providers or infrastructure APIs. The only network dependency is PostgreSQL.

## 3. Runtime topology

| Environment         | Frontend              | Backend                         | Database                |
| ------------------- | --------------------- | ------------------------------- | ----------------------- |
| Local (recommended) | Vite `127.0.0.1:5173` | Docker Compose `localhost:8080` | PostgreSQL 16 container |
| Local (native)      | Vite                  | `./mvnw spring-boot:run`        | Native PostgreSQL 16    |
| Tests               | Vitest/jsdom          | JUnit + MockMvc                 | H2 in PostgreSQL mode   |
| Production          | Vercel static build   | Render Docker service           | Supabase PostgreSQL     |

The browser calls the API cross-origin in development. `OPSPILOT_CORS_ALLOWED_ORIGINS` must contain the exact Vite origin (`http://localhost:5173` and `http://127.0.0.1:5173` by default). In production, set it to the Vercel domain.

## 4. Backend structure

```
com.opspilot
├── agent/           ToolRegistry, AgentTool contract, six allowlisted tools
├── api/             REST controllers, request/response DTOs, error advice
├── config/          SecurityConfig, OpenAPI config, web config
├── domain/          JPA entities and enums
├── investigation/   Engine abstraction, rule catalog, evidence model, action catalog
├── repository/      Spring Data JPA repositories and specifications
├── security/        JWT filter/service, SecurityUser, CurrentUser, login throttling
├── service/         Transactional business services and mappers
├── telemetry/       Micrometer-backed duration metrics
└── util/            Pagination, client IP, request-id helpers
```

### Layering rules

- Controllers validate requests and delegate; they never touch repositories.
- Services own transactions and business invariants.
- DTOs are the only serialized API types. JPA entities stay inside the persistence boundary.
- Repositories use derived queries, `Specification` for optional filters and pagination.
- `ApiException` carries an HTTP status, a stable machine-readable code and a safe message. A single advice converts it into the JSON error contract.

## 5. Request lifecycle

```mermaid
sequenceDiagram
    participant B as Browser
    participant F as JwtAuthenticationFilter
    participant C as Controller
    participant S as Service
    participant R as Repository
    participant A as AuditService

    B->>F: Authorization: Bearer <JWT>
    F->>F: verify signature + expiry, load active user
    F->>C: authenticated SecurityUser
    C->>C: @Valid DTO + @PreAuthorize role check
    C->>S: command/query
    S->>S: enforce domain invariants
    S->>R: JPA operation (transaction)
    R-->>S: entities
    S->>A: append audit record (success/denied/failure)
    S-->>C: DTO
    C-->>B: JSON + correct status code
```

Key points:

- The security filter builds the principal from **both** the token and the current database user. A deactivated or deleted user is rejected even with an unexpired token.
- Method security (`@PreAuthorize`) is the coarse role gate. Services add fine-grained rules (self-approval, HIGH risk, terminal states, duplicate execution).
- Audit writes occur on both success and rejection paths, so a denied attempt is visible to administrators.
- The API is stateless: no HTTP session is created.

## 6. Investigation engine

### 6.1 Contract

`InvestigationEngine` is the abstraction:

```java
InvestigationResult investigate(InvestigationContext context);
String key();
```

`RuleBasedInvestigationEngine` is the only implementation. `RULE_BASED_V1` is persisted on each investigation so results remain attributable if the rule set evolves.

### 6.2 Context assembly

`InvestigationService` loads:

| Input                | Source                                         | Window/limit                  |
| -------------------- | ---------------------------------------------- | ----------------------------- |
| Incident             | `incidents` + service                          | single row                    |
| Affected service     | `services`                                     | single row                    |
| Logs                 | `application_logs`                             | last 72 hours, max 400 events |
| Dependencies         | `service_dependencies` + target service health | all declared edges            |
| Historical incidents | prior incidents for the same service           | recent history                |

No random sampling is used.

### 6.3 Rule evaluation

Each `DiagnosticRule` independently returns `Optional<RuleFinding>`. A finding contains a key, title, explanation, integer score, evidence drafts and recommended action keys.

```mermaid
flowchart TD
    C[InvestigationContext] --> R1[Database connection rule]
    C --> R2[HTTP 5xx rule]
    C --> R3[Latency rule]
    C --> R4[Auth failure rule]
    C --> R5[Dependency rule]
    C --> R6[Memory pressure rule]
    R1 & R2 & R3 & R4 & R5 & R6 --> S[Sort by score desc, then rule key]
    S --> E{Any finding?}
    E -- No --> I[Inconclusive: 15%, no recommendations]
    E -- Yes --> P[Primary score + min 15, (n-1)*5]
    P --> K[Clamp 25–95]
    K --> Persist[Persist investigation, evidence, ranked recommendations]
```

The final confidence is:

```text
confidence = clamp(primaryRuleScore + min(15, (matchingRules - 1) * 5), 25, 95)
```

This rewards corroborating signals without allowing many weak rules to manufacture certainty. With no match the result is explicitly inconclusive and has no recommendations.

### 6.4 Rule summary

| Rule key                         | Trigger (minimum)                                            | Score                                           | Recommended actions                                    |
| -------------------------------- | ------------------------------------------------------------ | ----------------------------------------------- | ------------------------------------------------------ |
| `DATABASE_CONNECTION_EXHAUSTION` | 2 connection/pool signals                                    | 70 + 2×matches, capped 85                       | scale pool, connection diagnostics, restart            |
| `HTTP_500_SPIKE`                 | 4 HTTP 5xx responses                                         | 55 + 2×matches, capped 82                       | rollback, restart, circuit breaker                     |
| `HIGH_LATENCY`                   | 3 timed non-5xx requests and (avg ≥ 800 ms or p95 ≥ 1500 ms) | 50 + avg/200, capped 75                         | circuit breaker, scale out, restart                    |
| `AUTHENTICATION_FAILURES`        | 3 auth failures                                              | 55 + 2×matches, capped 82                       | rate limit, credential rotation (HIGH)                 |
| `DEPENDENCY_FAILURE`             | unhealthy dependency or 2 dependency signals                 | 65 + 10×unhealthy + min(10, signals), capped 85 | dependency health check, circuit breaker, drain (HIGH) |
| `MEMORY_PRESSURE`                | 2 memory/GC events                                           | 65 + 3×matches, capped 82                       | increase memory limit, restart                         |

Every finding includes at least one aggregate evidence row and typically samples of the exact log messages or dependency edges that triggered it. Latency intentionally excludes 5xx responses because their duration is dominated by timeouts already attributed by error rules.

### 6.5 Action allowlist

`ActionCatalog` is the single source of truth for remediation. It defines eleven actions with label, risk level and a deterministic simulated effect. An action that is not in the catalog:

- cannot be attached to a recommendation,
- cannot be requested for approval,
- cannot execute.

## 7. Approval and execution

### 7.1 State machine

```mermaid
stateDiagram-v2
    [*] --> PENDING: engineer requests recommended action
    PENDING --> APPROVED: independent reviewer, role authorized
    PENDING --> REJECTED: independent reviewer with reason
    PENDING --> EXPIRED: 24h window elapsed
    APPROVED --> EXECUTED: exactly one simulated execution
    REJECTED --> [*]
    EXPIRED --> [*]
```

`APPROVED` is a status on the approval. The execution is a separate row and is not another approval status; the UI shows the execution status alongside.

### 7.2 Invariants enforced in `ApprovalService`

1. The action must belong to the investigation's persisted recommendations.
2. A PENDING or APPROVED request for the same investigation/action cannot be duplicated.
3. Only ADMIN and ENGINEER may decide, and only when the request is PENDING.
4. The requester cannot approve or reject their own request. The attempt is audited as `APPROVAL_SELF_DECISION_BLOCKED` with outcome `DENIED`.
5. HIGH risk requires ADMIN.
6. An expired request cannot be approved.
7. Rejection requires a reason (validation + service).
8. The approval window is 24 hours.

`ExecutionService.executeApproved` adds:

- status must be `APPROVED`,
- not expired,
- action must still be in the allowlist,
- no execution may already exist,
- persistence relies on `UNIQUE (approval_request_id)` as the final concurrency guard.

The whole approve-and-execute flow is one transaction. If execution fails, the approval update rolls back.

## 8. Agent tools

`ToolRegistry` discovers all `AgentTool` beans. Each tool exposes:

- a stable key and description,
- allowed roles,
- a JSON-schema-shaped input descriptor (type, required, properties, minimum/maximum),
- a simulation flag,
- an execute method returning a structured `Map`.

Execution pipeline:

1. Unknown tool → 404, no execution.
2. Role not allowed → audit `TOOL_CALL_DENIED` (DENIED) and 403.
3. Missing/unknown/ill-typed argument → 400; integer coercion and range checks.
4. Execute against persisted data only.
5. Record duration and audit `TOOL_EXECUTED` (SUCCESS) or `TOOL_EXECUTION_FAILED` (FAILURE).
6. Return `{toolKey, executedAt, durationMs, output}`.

No tool resolves a shell, evaluates user code or performs writes.

## 9. Audit design

`audit_logs` records actor id/email, action, entity type/id, outcome, safe details, IP and timestamp.

Recorded events include:

- login success, failure and lockout, logout, registration, password change
- service create/update/archive/health check
- incident create/update/status/assignment
- investigation start/completion
- tool execution and denial
- approval request, approval, rejection, self-decision denial, expiration
- execution
- permission failures

Details are deliberately human-readable but exclude passwords, tokens, secrets and full request bodies. The audit API is ADMIN-only and supports filtering and pagination.

## 10. Frontend architecture

```
src/
├── components/   design system, layout, status badges, charts, modals, route guard
├── context/      AuthProvider, ToastProvider
├── lib/          axios client, types, Zod schemas, formatters, useApi hook
├── pages/        14 routes
└── test/         Vitest + RTL suites
```

### Data flow

- A single Axios instance owns `baseURL`, timeout and the bearer header.
- A response interceptor clears the token and emits an unauthorized event on 401 (except login/register).
- `AuthProvider` restores the session by calling `/auth/me` when a token exists, and listens for the unauthorized event.
- `useApi(loader, key)` provides `data`, `loading`, `error` and `reload`; the key is the dependency signature. Loaders are stored in a ref to avoid render loops.
- Every page implements loading, empty and error states.

### Routing and access

| Route                                                 | Access                                        |
| ----------------------------------------------------- | --------------------------------------------- |
| `/login`, `/register`                                 | public; signed-in users are redirected to `/` |
| `/`                                                   | any authenticated user                        |
| `/services`, `/services/:id`                          | authenticated                                 |
| `/incidents`, `/incidents/:id`                        | authenticated                                 |
| `/logs`, `/investigations`, `/approvals`, `/settings` | authenticated                                 |
| `/executions`                                         | ADMIN, ENGINEER                               |
| `/audit`                                              | ADMIN                                         |
| `*`                                                   | in-app Not Found page                         |

`ProtectedRoute` handles authentication and role gating for convenience. The API repeats every check; removing the frontend guard does not grant access.

### Design system

- Charcoal scale (`ink-950`…`ink-500`), `paper` text, `mist` secondary text, `line` borders, electric `ember` accent.
- Inter for UI, a serif display face for editorial headings, monospaced type for telemetry.
- Reusable `Button`, `Field`, `Input`, `Select`, `Textarea`, `Card`, `Badge`, `Modal`, `Pagination`, `Tabs`, `ConfidenceBar` and state components.
- Minimal animation: a single modal rise and loading pulses.
- The UI labels the environment as simulated; it never claims real infrastructure access.

## 11. Cross-cutting concerns

| Concern    | Implementation                                                                         |
| ---------- | -------------------------------------------------------------------------------------- |
| Validation | Jakarta Validation on DTOs; Zod on forms; both layers report field errors              |
| Errors     | `ApiException` + global advice; consistent JSON with code, message, details, requestId |
| Pagination | `PageResponse<T>` with content, page, size, totals, last                               |
| Sorting    | Allowlisted sort properties per endpoint, default direction                            |
| Time       | `Instant`/`TIMESTAMPTZ`, UTC                                                           |
| Logging    | Request id in MDC; no secrets or bodies logged                                         |
| Metrics    | Micrometer counters/timers for investigations and tools; Actuator health/info/metrics  |
| OpenAPI    | springdoc annotations and generated docs at `/v3/api-docs`                             |

## 12. Deployment view

```mermaid
flowchart LR
    V[Vercel<br/>static SPA] -->|HTTPS + CORS| R[Render<br/>Docker / Java 21]
    R -->|TLS JDBC| S[(Supabase PostgreSQL)]
    R --> H[/api/v1/health/]
    R -.->|ADMIN only, off by default| O[/v3/api-docs/]
```

Flyway runs during backend startup. Production sets `SPRING_PROFILES_ACTIVE=prod`, which requires the JWT secret and database credentials, disables demo seeding and exposes only the health actuator endpoint.

See [DEPLOYMENT.md](DEPLOYMENT.md) for exact variables and steps.

## 13. Trade-offs and extension points

- **Modular monolith over microservices** — the invariants span users, investigations, approvals and executions; a single ACID transaction is simpler and safer at this scale.
- **Rules over an LLM** — deterministic and auditable. An LLM summariser can sit behind `InvestigationEngine` later, but must not be allowed to add uncited claims.
- **Stateless JWT without refresh** — simple and horizontally scalable, with a documented revocation gap. Add rotating refresh tokens and a denylist for production hardening.
- **Lazy expiry evaluation** — adequate for a demo; a scheduled expiry job would make expiry deterministic regardless of traffic.
- **Single frontend bundle** — route-level lazy loading is the next performance improvement.
- **H2 tests** — fast feedback, but real PostgreSQL migration validation is performed in CI and should be repeated for every migration.

## 14. Verification status

At build time the following were executed on the development machine:

| Check                                                    | Result                                                                                                                                                                                                                                |
| -------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `./mvnw clean verify` (with `OPSPILOT_POSTGRES_IT=true`) | 85 tests, 0 failures, 0 skipped                                                                                                                                                                                                       |
| `npm run build`                                          | TypeScript + Vite build passed                                                                                                                                                                                                        |
| `npm run lint`                                           | 0 errors (3 fast-refresh warnings)                                                                                                                                                                                                    |
| `npm run test`                                           | 17 tests passed                                                                                                                                                                                                                       |
| Sample service `mvn test`                                | 9 tests passed                                                                                                                                                                                                                        |
| Flyway `V1→V6` on PostgreSQL 16                          | seeded chain and production chain applied in order; tables, constraints, seed counts, synthetic flags and empty production schema asserted                                                                                            |
| Docker images                                            | `backend`, `frontend` and `sample-service` built successfully                                                                                                                                                                         |
| `docker compose up --build -d`                           | four services healthy; nginx proxy served `/api/v1` from the browser origin                                                                                                                                                           |
| API error contract                                       | unknown path → 404 `API_NOT_FOUND`; wrong method → 405 with `Allow` header (verified in a real container)                                                                                                                             |
| Live API invariants                                      | 401/403 envelopes, self-approval blocked (403), admin approval created exactly one execution, repeat decision 409, audit entries recorded                                                                                             |
| PostgreSQL workflow                                      | sample service telemetry → 2 distinct incidents (4 repeated DB timeouts folded into one with `occurrenceCount=4`) → investigation 78% → 5 evidence rows → engineer request refused, admin approval, execution `SUCCEEDED`, audit rows |
| Browser                                                  | signed in at `http://localhost:3000`; health history rendered 294 real samples / 9 series; evidence view rendered 5 observed facts under one inferred hypothesis                                                                      |
| Playwright suite                                         | 6 tests passed against the Compose frontend                                                                                                                                                                                           |
