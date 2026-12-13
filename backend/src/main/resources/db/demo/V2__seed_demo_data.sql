-- Demo data for a fresh installation.
--
-- Every statement is guarded: rows are inserted only when they do not already
-- exist, and the log/audit blocks are skipped entirely when those tables already
-- contain data. Running this migration against a populated database never
-- overwrites production records.
--
-- The accounts below are DEMONSTRATION CREDENTIALS. Production deployments must
-- set OPSPILOT_SEED_DEMO_DATA=false, and any seeded account must be removed or
-- have its password rotated before the application is exposed publicly.

-- ---------------------------------------------------------------------------
-- Users
-- ---------------------------------------------------------------------------
INSERT INTO users (email, full_name, password_hash, role, active, last_login_at, created_at, updated_at) VALUES
    ('admin@opspilot.dev', 'Avery Chen', '$2y$12$iaSArDaR5N8W7neT22F5kOZkd46pXQgrkQHcHqSLMk244jqalT9nO',
     'ADMIN', TRUE, now() - interval '2 hours', now() - interval '120 days', now() - interval '120 days'),
    ('engineer@opspilot.dev', 'Maya Rodriguez', '$2y$12$teAdUFaYpWlPumgXaTIyfedixxtZlqC1d0GZ83wGWExjZZWR2EALm',
     'ENGINEER', TRUE, now() - interval '45 minutes', now() - interval '95 days', now() - interval '95 days'),
    ('viewer@opspilot.dev', 'Sam Okafor', '$2y$12$DESYe4RwsX.xksXfMq2Mke1l8x9SMkwJ453VARrr4powBK9TlCyKa',
     'VIEWER', TRUE, now() - interval '1 day', now() - interval '80 days', now() - interval '80 days'),
    ('jordan@opspilot.dev', 'Jordan Patel', '$2y$12$teAdUFaYpWlPumgXaTIyfedixxtZlqC1d0GZ83wGWExjZZWR2EALm',
     'ENGINEER', TRUE, now() - interval '26 hours', now() - interval '60 days', now() - interval '60 days')
ON CONFLICT (email) DO NOTHING;

-- ---------------------------------------------------------------------------
-- Simulated services
-- ---------------------------------------------------------------------------
INSERT INTO services (name, description, environment, owning_team, health_status, last_health_check_at, archived, created_at, updated_at) VALUES
    ('payment-service',
     'Authorisation, capture and refund orchestration for card payments.',
     'PRODUCTION', 'Payments Platform', 'DEGRADED', now() - interval '12 minutes', FALSE,
     now() - interval '110 days', now() - interval '12 minutes'),
    ('authentication-service',
     'OIDC login, session issuance and access token validation.',
     'PRODUCTION', 'Identity and Access', 'HEALTHY', now() - interval '9 minutes', FALSE,
     now() - interval '110 days', now() - interval '9 minutes'),
    ('notification-service',
     'Email, SMS and push delivery pipeline with retry handling.',
     'PRODUCTION', 'Customer Messaging', 'DEGRADED', now() - interval '14 minutes', FALSE,
     now() - interval '104 days', now() - interval '14 minutes'),
    ('user-management-service',
     'Customer profile, preferences and account lifecycle management.',
     'PRODUCTION', 'Identity and Access', 'HEALTHY', now() - interval '11 minutes', FALSE,
     now() - interval '98 days', now() - interval '11 minutes'),
    ('order-processing-service',
     'Order intake, inventory reservation and fulfilment handoff.',
     'PRODUCTION', 'Commerce Core', 'DOWN', now() - interval '8 minutes', FALSE,
     now() - interval '92 days', now() - interval '8 minutes')
ON CONFLICT (name) DO NOTHING;

-- ---------------------------------------------------------------------------
-- Declared service dependencies
-- ---------------------------------------------------------------------------
INSERT INTO service_dependencies (service_id, depends_on_service_id, dependency_type, created_at, updated_at)
SELECT service.id, dependency.id, link.dependency_type, now(), now()
FROM (VALUES
    ('payment-service', 'authentication-service', 'SYNC'),
    ('payment-service', 'user-management-service', 'SYNC'),
    ('order-processing-service', 'payment-service', 'SYNC'),
    ('order-processing-service', 'notification-service', 'ASYNC'),
    ('notification-service', 'user-management-service', 'SYNC')
) AS link(service_name, dependency_name, dependency_type)
JOIN services service ON service.name = link.service_name
JOIN services dependency ON dependency.name = link.dependency_name
WHERE NOT EXISTS (
    SELECT 1 FROM service_dependencies existing
    WHERE existing.service_id = service.id AND existing.depends_on_service_id = dependency.id
);

-- ---------------------------------------------------------------------------
-- Incidents
-- ---------------------------------------------------------------------------
INSERT INTO incidents (reference, title, description, severity, status, service_id, assigned_to, resolved_at, created_at, updated_at)
SELECT
    seed.reference,
    seed.title,
    seed.description,
    seed.severity,
    seed.status,
    service.id,
    assignee.id,
    CASE WHEN seed.resolved_age_minutes IS NULL THEN NULL
         ELSE now() - make_interval(mins => seed.resolved_age_minutes) END,
    now() - make_interval(mins => seed.created_age_minutes),
    COALESCE(
        now() - make_interval(mins => seed.resolved_age_minutes),
        now() - interval '2 minutes')
FROM (VALUES
    ('INC-1001', 'Payment authorisation failures under load',
     'Card authorisation success rate dropped to 71% after the ledger connection pool saturated. Customers see intermittent 500 responses on checkout.',
     'CRITICAL', 'OPEN', 'payment-service', 'engineer@opspilot.dev', 180, NULL::integer),
    ('INC-1002', 'Elevated 5xx on order submission',
     'Order submissions are failing with 502 and 503 responses. Circuit breakers opened against payment-service and retry queues are growing.',
     'HIGH', 'INVESTIGATING', 'order-processing-service', 'jordan@opspilot.dev', 1560, NULL),
    ('INC-1003', 'Database connection timeouts on payment ledger',
     'Ledger writes are timing out after 30 seconds. Pool waiters are queued and the checkout path is degraded.',
     'HIGH', 'MITIGATING', 'payment-service', 'engineer@opspilot.dev', 2880, NULL),
    ('INC-1004', 'Notification delivery backlog',
     'Delivery queue depth passed ten thousand messages after the SMTP relay started timing out.',
     'MEDIUM', 'OPEN', 'notification-service', NULL, 300, NULL),
    ('INC-1005', 'Intermittent login latency',
     'A small number of clients experienced login latency above four seconds during a token validation rollout.',
     'LOW', 'RESOLVED', 'authentication-service', 'engineer@opspilot.dev', 8640, 8400),
    ('INC-1006', 'Order fulfilment retries exhausted',
     'Fulfilment retries were exhausted for a batch of orders. Manually reconciled and resolved.',
     'MEDIUM', 'RESOLVED', 'order-processing-service', 'jordan@opspilot.dev', 12960, 12780)
) AS seed(reference, title, description, severity, status, service_name, assignee_email, created_age_minutes, resolved_age_minutes)
JOIN services service ON service.name = seed.service_name
LEFT JOIN users assignee ON assignee.email = seed.assignee_email
ON CONFLICT (reference) DO NOTHING;

-- ---------------------------------------------------------------------------
-- Application logs (skipped entirely when logs already exist)
-- ---------------------------------------------------------------------------
INSERT INTO application_logs (
    service_id, incident_id, occurred_at, severity, message, event_type,
    http_status, latency_ms, request_id, logger, error_code, created_at, updated_at)
SELECT
    service.id,
    incident.id,
    now() - make_interval(secs => seed.age_seconds),
    seed.severity,
    seed.message,
    seed.event_type,
    seed.http_status,
    seed.latency_ms,
    seed.request_id,
    seed.logger,
    seed.error_code,
    now(),
    now()
FROM (VALUES
    ('payment-service', 'INC-1001', 900, 'ERROR',
     'HikariPool-1 - Connection is not available, request timed out after 30001ms (active=20, idle=0, waiting=14)',
     'DATABASE_CONNECTION_TIMEOUT', 500, 30012, 'req-pay-1001', 'com.opspilot.payment.LedgerClient', 'POOL_TIMEOUT'),
    ('payment-service', 'INC-1001', 780, 'ERROR',
     'Failed to acquire database connection: connection pool exhausted',
     'DATABASE_CONNECTION_TIMEOUT', 500, 30040, 'req-pay-1002', 'com.opspilot.payment.LedgerClient', 'POOL_EXHAUSTED'),
    ('payment-service', 'INC-1001', 640, 'ERROR',
     'Connection is not available, request timed out after 30000ms',
     'DATABASE_CONNECTION_TIMEOUT', 500, 30025, 'req-pay-1003', 'com.opspilot.payment.PoolMonitor', 'POOL_TIMEOUT'),
    ('payment-service', 'INC-1001', 300, 'ERROR',
     'Database connection timeout while writing payment intent',
     'DATABASE_CONNECTION_TIMEOUT', 503, 30060, 'req-pay-1004', 'com.opspilot.payment.PaymentWriter', 'POOL_TIMEOUT'),
    ('payment-service', 'INC-1001', 520, 'ERROR',
     'POST /api/v1/payments/authorize failed: unhandled server error',
     'HTTP_5XX', 500, 2450, 'req-pay-1005', 'com.opspilot.payment.PaymentController', 'HTTP_500'),
    ('payment-service', 'INC-1001', 210, 'ERROR',
     'POST /api/v1/payments/capture returned 500',
     'HTTP_5XX', 500, 1180, 'req-pay-1006', 'com.opspilot.payment.PaymentController', 'HTTP_500'),
    ('payment-service', 'INC-1001', 120, 'ERROR',
     'GET /api/v1/payments/9f2c returned 500',
     'HTTP_5XX', 500, 2100, 'req-pay-1007', 'com.opspilot.payment.PaymentController', 'HTTP_500'),
    ('payment-service', 'INC-1001', 850, 'ERROR',
     'Authorize request exceeded 2000ms latency budget',
     'HIGH_LATENCY', 200, 3400, 'req-pay-1008', 'com.opspilot.payment.PaymentController', 'LATENCY_BUDGET'),
    ('payment-service', 'INC-1001', 600, 'WARN',
     'Slow query: payment_intent lookup took 4800ms',
     'HIGH_LATENCY', 200, 5200, 'req-pay-1009', 'com.opspilot.payment.LedgerClient', 'SLOW_QUERY'),
    ('payment-service', 'INC-1001', 240, 'WARN',
     'Latency budget exceeded for card authorisation',
     'HIGH_LATENCY', 200, 4100, 'req-pay-1010', 'com.opspilot.payment.PaymentController', 'LATENCY_BUDGET'),
    ('payment-service', 'INC-1001', 480, 'INFO',
     'Authorisation completed after one retry',
     'INFO', 200, 1800, 'req-pay-1011', 'com.opspilot.payment.PaymentController', NULL),
    ('payment-service', 'INC-1001', 360, 'INFO',
     'Authorisation completed after one retry',
     'INFO', 200, 2100, 'req-pay-1012', 'com.opspilot.payment.PaymentController', NULL),
    ('payment-service', 'INC-1001', 650, 'ERROR',
     'Upstream user-management-service returned 503 during cardholder lookup',
     'DEPENDENCY_FAILURE', 503, 5000, 'req-pay-1013', 'com.opspilot.payment.CardholderClient', 'UPSTREAM_503'),
    ('payment-service', 'INC-1001', 320, 'ERROR',
     'Upstream dependency unavailable: authentication-service',
     'DEPENDENCY_FAILURE', 503, 4200, 'req-pay-1014', 'com.opspilot.payment.TokenValidator', 'UPSTREAM_503'),
    ('payment-service', 'INC-1003', 1000, 'INFO',
     'Payment authorisation completed',
     'INFO', 201, 320, 'req-pay-1015', 'com.opspilot.payment.PaymentController', NULL),
    ('payment-service', 'INC-1003', 400, 'INFO',
     'Refund accepted for settlement batch',
     'INFO', 202, 280, 'req-pay-1016', 'com.opspilot.payment.RefundService', NULL),
    ('payment-service', 'INC-1003', 60, 'INFO',
     'Health probe succeeded',
     'INFO', 200, 18, 'req-pay-1017', 'com.opspilot.payment.HealthProbe', NULL),
    ('order-processing-service', 'INC-1002', 7200, 'ERROR',
     'order-processing could not reach payment-service: upstream connect timeout',
     'DEPENDENCY_FAILURE', 503, 5000, 'req-ord-2001', 'com.opspilot.order.PaymentClient', 'UPSTREAM_TIMEOUT'),
    ('order-processing-service', 'INC-1002', 6800, 'ERROR',
     'Circuit open for payment-service after 12 consecutive failures',
     'DEPENDENCY_FAILURE', 503, 30, 'req-ord-2002', 'com.opspilot.order.CircuitBreaker', 'CIRCUIT_OPEN'),
    ('order-processing-service', 'INC-1002', 5400, 'ERROR',
     'POST /api/v1/orders returned 500',
     'HTTP_5XX', 500, 1800, 'req-ord-2003', 'com.opspilot.order.OrderController', 'HTTP_500'),
    ('order-processing-service', 'INC-1002', 4800, 'ERROR',
     'Order submission failed: downstream timeout',
     'HTTP_5XX', 502, 8000, 'req-ord-2004', 'com.opspilot.order.OrderController', 'BAD_GATEWAY'),
    ('order-processing-service', 'INC-1002', 3600, 'ERROR',
     'Upstream payment-service unavailable',
     'DEPENDENCY_FAILURE', 503, 30000, 'req-ord-2005', 'com.opspilot.order.PaymentClient', 'UPSTREAM_TIMEOUT'),
    ('order-processing-service', 'INC-1002', 2400, 'ERROR',
     'Order fulfilment retry exhausted',
     'HTTP_5XX', 500, 1200, 'req-ord-2006', 'com.opspilot.order.FulfilmentWorker', 'RETRY_EXHAUSTED'),
    ('order-processing-service', 'INC-1002', 1800, 'ERROR',
     'dependency unavailable: inventory-service',
     'DEPENDENCY_FAILURE', 503, 4100, 'req-ord-2007', 'com.opspilot.order.InventoryClient', 'UPSTREAM_503'),
    ('order-processing-service', 'INC-1002', 30000, 'WARN',
     'Heap usage at 91 percent of container limit; GC overhead elevated',
     'MEMORY_PRESSURE', 200, 900, 'req-ord-2008', 'com.opspilot.order.OrderWorker', 'HEAP_PRESSURE'),
    ('order-processing-service', 'INC-1002', 28000, 'ERROR',
     'OutOfMemory risk: tenured heap allocation failure',
     'MEMORY_PRESSURE', 500, 1200, 'req-ord-2009', 'com.opspilot.order.OrderWorker', 'HEAP_PRESSURE'),
    ('order-processing-service', 'INC-1002', 26000, 'WARN',
     'GC overhead high: 41 percent of CPU spent in collection',
     'MEMORY_PRESSURE', 200, 2100, 'req-ord-2010', 'com.opspilot.order.OrderWorker', 'GC_OVERHEAD'),
    ('order-processing-service', 'INC-1002', 600, 'INFO',
     'Order accepted',
     'INFO', 201, 410, 'req-ord-2011', 'com.opspilot.order.OrderController', NULL),
    ('order-processing-service', 'INC-1002', 1200, 'INFO',
     'Order fulfilled',
     'INFO', 200, 520, 'req-ord-2012', 'com.opspilot.order.FulfilmentWorker', NULL),
    ('notification-service', 'INC-1004', 900, 'ERROR',
     'SMTP relay timeout while sending receipt email',
     'DEPENDENCY_FAILURE', 503, 15000, 'req-not-3001', 'com.opspilot.notification.EmailSender', 'SMTP_TIMEOUT'),
    ('notification-service', 'INC-1004', 1800, 'ERROR',
     'Push gateway returned 503',
     'DEPENDENCY_FAILURE', 503, 2400, 'req-not-3002', 'com.opspilot.notification.PushGateway', 'UPSTREAM_503'),
    ('notification-service', 'INC-1004', 3600, 'WARN',
     'Delivery queue depth above 10000 messages',
     'QUEUE_BACKLOG', 200, 900, 'req-not-3003', 'com.opspilot.notification.QueueMonitor', 'BACKLOG'),
    ('notification-service', 'INC-1004', 2400, 'INFO',
     'Email batch delivered',
     'INFO', 202, 120, 'req-not-3004', 'com.opspilot.notification.EmailSender', NULL),
    ('notification-service', 'INC-1004', 1800, 'INFO',
     'Push notification delivered',
     'INFO', 200, 85, 'req-not-3005', 'com.opspilot.notification.PushGateway', NULL),
    ('authentication-service', 'INC-1005', 518400, 'WARN',
     'JWT validation failed: token expired',
     'AUTHENTICATION_FAILURE', 401, 42, 'req-auth-4001', 'com.opspilot.auth.TokenValidator', 'TOKEN_EXPIRED'),
    ('authentication-service', 'INC-1005', 518700, 'WARN',
     'Authentication failed for client portal',
     'AUTHENTICATION_FAILURE', 401, 55, 'req-auth-4002', 'com.opspilot.auth.LoginController', 'AUTH_FAILED'),
    ('authentication-service', 'INC-1005', 519000, 'ERROR',
     'Invalid credentials for user session',
     'AUTHENTICATION_FAILURE', 401, 61, 'req-auth-4003', 'com.opspilot.auth.LoginController', 'AUTH_FAILED'),
    ('authentication-service', 'INC-1005', 519300, 'INFO',
     'Login succeeded',
     'INFO', 200, 42, 'req-auth-4004', 'com.opspilot.auth.LoginController', NULL),
    ('authentication-service', NULL, 600, 'INFO',
     'Session refreshed',
     'INFO', 200, 38, 'req-auth-4005', 'com.opspilot.auth.SessionService', NULL),
    ('user-management-service', NULL, 3000, 'INFO',
     'Profile updated',
     'INFO', 200, 64, 'req-usr-5001', 'com.opspilot.users.ProfileController', NULL),
    ('user-management-service', NULL, 7200, 'INFO',
     'Account created',
     'INFO', 201, 85, 'req-usr-5002', 'com.opspilot.users.AccountController', NULL),
    ('user-management-service', NULL, 900, 'INFO',
     'Login succeeded',
     'INFO', 200, 40, 'req-usr-5003', 'com.opspilot.users.ProfileController', NULL),
    ('user-management-service', NULL, 500, 'INFO',
     'Preferences saved',
     'INFO', 200, 38, 'req-usr-5004', 'com.opspilot.users.PreferencesController', NULL),
    ('payment-service', NULL, 950400, 'ERROR',
     'Connection pool utilisation above 90 percent',
     'DATABASE_CONNECTION_TIMEOUT', 200, 900, 'req-pay-9001', 'com.opspilot.payment.PoolMonitor', 'POOL_PRESSURE'),
    ('payment-service', NULL, 864000, 'INFO',
     'Nightly reconciliation completed',
     'INFO', 200, 1200, 'req-pay-9002', 'com.opspilot.payment.ReconciliationJob', NULL),
    ('payment-service', NULL, 345600, 'WARN',
     'Slow query detected: payment_intent aggregation',
     'HIGH_LATENCY', 200, 6200, 'req-pay-9003', 'com.opspilot.payment.LedgerClient', 'SLOW_QUERY'),
    ('payment-service', NULL, 345900, 'INFO',
     'Deployment completed',
     'INFO', 200, 75, 'req-pay-9004', 'com.opspilot.payment.DeploymentHook', NULL)
) AS seed(service_name, incident_ref, age_seconds, severity, message, event_type, http_status, latency_ms, request_id, logger, error_code)
JOIN services service ON service.name = seed.service_name
LEFT JOIN incidents incident ON incident.reference = seed.incident_ref
WHERE NOT EXISTS (SELECT 1 FROM application_logs);

-- ---------------------------------------------------------------------------
-- Completed investigations
-- ---------------------------------------------------------------------------
INSERT INTO investigations (incident_id, initiated_by, status, engine, confidence, summary, started_at, completed_at, duration_ms, created_at, updated_at)
SELECT incident.id, analyst.id, 'COMPLETED', 'RULE_BASED_V1', 78,
       'Primary hypothesis: Database connection pool exhaustion (rule score 78). 4 diagnostic rules matched across 17 log events and 3 historical incidents for payment-service. Confidence 78 is computed as the primary rule score plus a supporting-rule bonus (max 15). Every conclusion below cites the evidence used; review it before requesting remediation.',
       now() - interval '170 minutes',
       now() - interval '170 minutes' + interval '42 milliseconds',
       42, now() - interval '170 minutes', now() - interval '170 minutes'
FROM incidents incident
JOIN users analyst ON analyst.email = 'engineer@opspilot.dev'
WHERE incident.reference = 'INC-1001'
  AND NOT EXISTS (SELECT 1 FROM investigations existing WHERE existing.incident_id = incident.id);

INSERT INTO investigations (incident_id, initiated_by, status, engine, confidence, summary, started_at, completed_at, duration_ms, created_at, updated_at)
SELECT incident.id, analyst.id, 'COMPLETED', 'RULE_BASED_V1', 80,
       'Primary hypothesis: Upstream dependency degradation (rule score 80). 4 diagnostic rules matched across 30 log events and 2 historical incidents for order-processing-service. Confidence 80 is computed as the primary rule score plus a supporting-rule bonus (max 15). Every conclusion below cites the evidence used; review it before requesting remediation.',
       now() - interval '1450 minutes',
       now() - interval '1450 minutes' + interval '51 milliseconds',
       51, now() - interval '1450 minutes', now() - interval '1450 minutes'
FROM incidents incident
JOIN users analyst ON analyst.email = 'jordan@opspilot.dev'
WHERE incident.reference = 'INC-1002'
  AND NOT EXISTS (SELECT 1 FROM investigations existing WHERE existing.incident_id = incident.id);

-- Evidence for the payment investigation
WITH target AS (
    SELECT investigation.id
    FROM investigations investigation
    JOIN incidents incident ON incident.id = investigation.incident_id
    WHERE incident.reference = 'INC-1001'
    ORDER BY investigation.id DESC
    LIMIT 1
)
INSERT INTO investigation_evidence (investigation_id, rule_key, evidence_type, source, description, weight, hypothesis_confidence, reference_id, created_at, updated_at)
SELECT target.id, seed.rule_key, seed.evidence_type, seed.source, seed.description, seed.weight, seed.hypothesis_confidence, seed.reference_id, now(), now()
FROM target
CROSS JOIN (VALUES
    ('DATABASE_CONNECTION_EXHAUSTION', 'LOG_PATTERN', 'application_logs',
     '4 database connection failures were recorded in the last 72 hours.', 25, 78, NULL),
    ('DATABASE_CONNECTION_EXHAUSTION', 'LOG_PATTERN', 'log req-pay-1001',
     'HikariPool-1 - Connection is not available, request timed out after 30001ms (active=20, idle=0, waiting=14)', 15, 78, 'req-pay-1001'),
    ('DATABASE_CONNECTION_EXHAUSTION', 'LOG_PATTERN', 'log req-pay-1002',
     'Failed to acquire database connection: connection pool exhausted', 15, 78, 'req-pay-1002'),
    ('DATABASE_CONNECTION_EXHAUSTION', 'METRIC', 'log aggregation',
     '4 of 17 collected events (23.5 percent) match database connection failure signals.', 10, 78, NULL),
    ('HTTP_500_SPIKE', 'LOG_PATTERN', 'application_logs',
     '6 responses with HTTP status 5xx were recorded in the last 72 hours.', 25, 67, NULL),
    ('HTTP_500_SPIKE', 'METRIC', 'log aggregation',
     '35.3 percent of HTTP requests in the window failed with a 5xx status.', 10, 67, NULL),
    ('HIGH_LATENCY', 'METRIC', 'log timing fields',
     'Latency across 8 timed successful requests: average 2127 ms, p95 5200 ms, maximum 5200 ms.', 25, 60, NULL),
    ('HIGH_LATENCY', 'METRIC', 'log aggregation',
     '4 requests exceeded 1500 ms in the observed window.', 15, 60, NULL),
    ('DEPENDENCY_FAILURE', 'SERVICE_DEPENDENCY', 'dependency user-management-service',
     'Declared SYNC dependency is currently HEALTHY, but upstream 503 responses were logged.', 10, 75, 'req-pay-1013')
) AS seed(rule_key, evidence_type, source, description, weight, hypothesis_confidence, reference_id)
WHERE NOT EXISTS (SELECT 1 FROM investigation_evidence existing WHERE existing.investigation_id = target.id);

-- Evidence for the order investigation
WITH target AS (
    SELECT investigation.id
    FROM investigations investigation
    JOIN incidents incident ON incident.id = investigation.incident_id
    WHERE incident.reference = 'INC-1002'
    ORDER BY investigation.id DESC
    LIMIT 1
)
INSERT INTO investigation_evidence (investigation_id, rule_key, evidence_type, source, description, weight, hypothesis_confidence, reference_id, created_at, updated_at)
SELECT target.id, seed.rule_key, seed.evidence_type, seed.source, seed.description, seed.weight, seed.hypothesis_confidence, seed.reference_id, now(), now()
FROM target
CROSS JOIN (VALUES
    ('DEPENDENCY_FAILURE', 'SERVICE_DEPENDENCY', 'dependency payment-service',
     'Declared SYNC dependency is currently DEGRADED.', 20, 80, '1'),
    ('DEPENDENCY_FAILURE', 'LOG_PATTERN', 'application_logs',
     '5 log events reference an upstream or dependency failure.', 15, 80, NULL),
    ('MEMORY_PRESSURE', 'LOG_PATTERN', 'application_logs',
     '3 memory pressure events recorded in the last 72 hours.', 25, 71, NULL),
    ('HTTP_500_SPIKE', 'LOG_PATTERN', 'application_logs',
     '5 responses with HTTP status 5xx were recorded in the last 72 hours.', 25, 65, NULL),
    ('HIGH_LATENCY', 'METRIC', 'log timing fields',
     'Latency across 6 timed successful requests: average 792 ms, p95 2100 ms, maximum 2100 ms.', 15, 53, NULL)
) AS seed(rule_key, evidence_type, source, description, weight, hypothesis_confidence, reference_id)
WHERE NOT EXISTS (SELECT 1 FROM investigation_evidence existing WHERE existing.investigation_id = target.id);

-- Recommendations for the payment investigation
WITH target AS (
    SELECT investigation.id
    FROM investigations investigation
    JOIN incidents incident ON incident.id = investigation.incident_id
    WHERE incident.reference = 'INC-1001'
    ORDER BY investigation.id DESC
    LIMIT 1
)
INSERT INTO investigation_recommendations (investigation_id, action_key, action_label, risk_level, rationale, rank_order, created_at, updated_at)
SELECT target.id, seed.action_key, seed.action_label, seed.risk_level, seed.rationale, seed.rank_order, now(), now()
FROM target
CROSS JOIN (VALUES
    ('SCALE_CONNECTION_POOL', 'Increase database connection pool size', 'MEDIUM',
     'Raises the maximum pool size and rebalances idle connections for the affected service. Proposed because: Database connection pool exhaustion.', 1),
    ('RUN_CONNECTION_DIAGNOSTICS', 'Run database connection diagnostics', 'LOW',
     'Executes read-only pool diagnostics and collects saturation metrics. Proposed because: Database connection pool exhaustion.', 2),
    ('RESTART_SERVICE', 'Rolling restart of the affected service', 'MEDIUM',
     'Recycles application processes one instance at a time and reinitialises outbound connection pools. Proposed because: Database connection pool exhaustion.', 3),
    ('ROLLBACK_DEPLOYMENT', 'Roll back the latest deployment', 'HIGH',
     'Restores the previous release. This is a high risk action and requires administrator approval. Proposed because: Server error spike (HTTP 5xx).', 4),
    ('ENABLE_CIRCUIT_BREAKER', 'Enable circuit breaker on upstream calls', 'LOW',
     'Stops cascading failures by short-circuiting calls to an unhealthy dependency. Proposed because: Server error spike (HTTP 5xx).', 5),
    ('SCALE_SERVICE', 'Add service replicas', 'MEDIUM',
     'Horizontally scales the service to absorb elevated latency or load. Proposed because: Elevated request latency.', 6)
) AS seed(action_key, action_label, risk_level, rationale, rank_order)
WHERE NOT EXISTS (SELECT 1 FROM investigation_recommendations existing WHERE existing.investigation_id = target.id);

-- Recommendations for the order investigation
WITH target AS (
    SELECT investigation.id
    FROM investigations investigation
    JOIN incidents incident ON incident.id = investigation.incident_id
    WHERE incident.reference = 'INC-1002'
    ORDER BY investigation.id DESC
    LIMIT 1
)
INSERT INTO investigation_recommendations (investigation_id, action_key, action_label, risk_level, rationale, rank_order, created_at, updated_at)
SELECT target.id, seed.action_key, seed.action_label, seed.risk_level, seed.rationale, seed.rank_order, now(), now()
FROM target
CROSS JOIN (VALUES
    ('RUN_DEPENDENCY_HEALTHCHECK', 'Run dependency health check', 'LOW',
     'Probes each declared dependency and reports reachability and latency. Proposed because: Upstream dependency degradation.', 1),
    ('ENABLE_CIRCUIT_BREAKER', 'Enable circuit breaker on upstream calls', 'LOW',
     'Stops cascading failures by short-circuiting calls to an unhealthy dependency. Proposed because: Upstream dependency degradation.', 2),
    ('DRAIN_TRAFFIC', 'Drain traffic from affected instances', 'HIGH',
     'Removes instances from the load balancer so operators can investigate safely. Proposed because: Upstream dependency degradation.', 3),
    ('INCREASE_MEMORY_LIMIT', 'Increase container memory limit', 'MEDIUM',
     'Raises the memory limit and restarts the workload with the new resource profile. Proposed because: Memory pressure or garbage collection thrash.', 4),
    ('RESTART_SERVICE', 'Rolling restart of the affected service', 'MEDIUM',
     'Recycles application processes one instance at a time and reinitialises outbound connection pools. Proposed because: Memory pressure or garbage collection thrash.', 5)
) AS seed(action_key, action_label, risk_level, rationale, rank_order)
WHERE NOT EXISTS (SELECT 1 FROM investigation_recommendations existing WHERE existing.investigation_id = target.id);

-- ---------------------------------------------------------------------------
-- Approval requests and one completed simulated execution
-- ---------------------------------------------------------------------------
INSERT INTO approval_requests (investigation_id, incident_id, requested_by, reviewed_by, action_key, action_label, risk_level,
                               parameters, status, decision_reason, requested_at, decided_at, expires_at, created_at, updated_at)
SELECT investigation.id, incident.id, requester.id, NULL, 'SCALE_CONNECTION_POOL',
       'Increase database connection pool size', 'MEDIUM',
       '{"serviceId":1,"serviceName":"payment-service","mode":"SIMULATED","justification":"Pool waiters are exhausting the authorisation path."}',
       'PENDING', NULL, now() - interval '2 hours', NULL, now() + interval '22 hours',
       now() - interval '2 hours', now() - interval '2 hours'
FROM investigations investigation
JOIN incidents incident ON incident.id = investigation.incident_id
JOIN users requester ON requester.email = 'engineer@opspilot.dev'
WHERE incident.reference = 'INC-1001'
  AND NOT EXISTS (
      SELECT 1 FROM approval_requests existing
      WHERE existing.investigation_id = investigation.id AND existing.action_key = 'SCALE_CONNECTION_POOL'
  );

INSERT INTO approval_requests (investigation_id, incident_id, requested_by, reviewed_by, action_key, action_label, risk_level,
                               parameters, status, decision_reason, requested_at, decided_at, expires_at, created_at, updated_at)
SELECT investigation.id, incident.id, requester.id, reviewer.id, 'RUN_DEPENDENCY_HEALTHCHECK',
       'Run dependency health check', 'LOW',
       '{"serviceId":5,"serviceName":"order-processing-service","mode":"SIMULATED","justification":"Confirm which upstream dependency is degraded."}',
       'APPROVED', 'Low risk probe approved to confirm the upstream fault domain.',
       now() - interval '23 hours', now() - interval '1350 minutes', now() + interval '1 hour',
       now() - interval '23 hours', now() - interval '1350 minutes'
FROM investigations investigation
JOIN incidents incident ON incident.id = investigation.incident_id
JOIN users requester ON requester.email = 'jordan@opspilot.dev'
JOIN users reviewer ON reviewer.email = 'admin@opspilot.dev'
WHERE incident.reference = 'INC-1002'
  AND NOT EXISTS (
      SELECT 1 FROM approval_requests existing
      WHERE existing.investigation_id = investigation.id AND existing.action_key = 'RUN_DEPENDENCY_HEALTHCHECK'
  );

INSERT INTO approval_requests (investigation_id, incident_id, requested_by, reviewed_by, action_key, action_label, risk_level,
                               parameters, status, decision_reason, requested_at, decided_at, expires_at, created_at, updated_at)
SELECT investigation.id, incident.id, requester.id, reviewer.id, 'DRAIN_TRAFFIC',
       'Drain traffic from affected instances', 'HIGH',
       '{"serviceId":5,"serviceName":"order-processing-service","mode":"SIMULATED","justification":"Remove unhealthy instances from the pool."}',
       'REJECTED', 'Draining traffic would remove the only healthy capacity. Fix the payment dependency first.',
       now() - interval '22 hours', now() - interval '1290 minutes', now() + interval '2 hours',
       now() - interval '22 hours', now() - interval '1290 minutes'
FROM investigations investigation
JOIN incidents incident ON incident.id = investigation.incident_id
JOIN users requester ON requester.email = 'jordan@opspilot.dev'
JOIN users reviewer ON reviewer.email = 'admin@opspilot.dev'
WHERE incident.reference = 'INC-1002'
  AND NOT EXISTS (
      SELECT 1 FROM approval_requests existing
      WHERE existing.investigation_id = investigation.id AND existing.action_key = 'DRAIN_TRAFFIC'
  );

INSERT INTO approval_requests (investigation_id, incident_id, requested_by, reviewed_by, action_key, action_label, risk_level,
                               parameters, status, decision_reason, requested_at, decided_at, expires_at, created_at, updated_at)
SELECT investigation.id, incident.id, requester.id, NULL, 'ROLLBACK_DEPLOYMENT',
       'Roll back the latest deployment', 'HIGH',
       '{"serviceId":1,"serviceName":"payment-service","mode":"SIMULATED","justification":"Revert the ledger client change released before the spate of 500 responses."}',
       'PENDING', NULL, now() - interval '1 hour', NULL, now() + interval '23 hours',
       now() - interval '1 hour', now() - interval '1 hour'
FROM investigations investigation
JOIN incidents incident ON incident.id = investigation.incident_id
JOIN users requester ON requester.email = 'engineer@opspilot.dev'
WHERE incident.reference = 'INC-1001'
  AND NOT EXISTS (
      SELECT 1 FROM approval_requests existing
      WHERE existing.investigation_id = investigation.id AND existing.action_key = 'ROLLBACK_DEPLOYMENT'
  );

INSERT INTO action_executions (approval_request_id, action_key, status, outcome, executed_by, started_at, completed_at, duration_ms, created_at, updated_at)
SELECT approval.id, approval.action_key, 'SUCCEEDED',
       'Simulated dependency probe completed for all declared edges. This is a controlled simulation: no production infrastructure was modified.',
       executor.id, approval.decided_at, approval.decided_at + interval '4 milliseconds', 4, now(), now()
FROM approval_requests approval
JOIN users executor ON executor.email = 'admin@opspilot.dev'
WHERE approval.action_key = 'RUN_DEPENDENCY_HEALTHCHECK'
  AND approval.status = 'APPROVED'
  AND NOT EXISTS (SELECT 1 FROM action_executions existing WHERE existing.approval_request_id = approval.id);

-- ---------------------------------------------------------------------------
-- Audit trail (skipped entirely when audit records already exist)
-- ---------------------------------------------------------------------------
INSERT INTO audit_logs (actor_id, actor_email, action, entity_type, entity_id, outcome, details, ip_address, created_at)
SELECT
    actor.id,
    actor.email,
    seed.action,
    seed.entity_type,
    CASE WHEN seed.entity_type = 'INCIDENT'
         THEN (SELECT incident.id::text FROM incidents incident WHERE incident.reference = seed.entity_id)
         ELSE seed.entity_id END,
    seed.outcome,
    seed.details,
    '127.0.0.1',
    now() - make_interval(mins => seed.age_minutes)
FROM (VALUES
    ('admin@opspilot.dev', 'LOGIN_SUCCEEDED', 'AUTH', '1', 'SUCCESS', 'Role ADMIN', 120),
    ('engineer@opspilot.dev', 'LOGIN_SUCCEEDED', 'AUTH', '2', 'SUCCESS', 'Role ENGINEER', 45),
    ('viewer@opspilot.dev', 'LOGIN_SUCCEEDED', 'AUTH', '3', 'SUCCESS', 'Role VIEWER', 1440),
    ('engineer@opspilot.dev', 'INCIDENT_CREATED', 'INCIDENT', 'INC-1001', 'SUCCESS', 'INC-1001 CRITICAL on payment-service', 180),
    ('engineer@opspilot.dev', 'INVESTIGATION_COMPLETED', 'INVESTIGATION', '1', 'SUCCESS', '78% confidence across 6 recommendation(s) in 42 ms', 170),
    ('engineer@opspilot.dev', 'TOOL_EXECUTED', 'TOOL', 'inspect_database_connections', 'SUCCESS', 'serviceId=1 in 3 ms', 165),
    ('engineer@opspilot.dev', 'APPROVAL_REQUESTED', 'APPROVAL', '1', 'SUCCESS', 'SCALE_CONNECTION_POOL requested for INC-1001', 120),
    ('admin@opspilot.dev', 'APPROVAL_APPROVED', 'APPROVAL', '2', 'SUCCESS', 'RUN_DEPENDENCY_HEALTHCHECK approved for INC-1002', 1350),
    ('admin@opspilot.dev', 'ACTION_EXECUTED', 'EXECUTION', '1', 'SUCCESS', 'RUN_DEPENDENCY_HEALTHCHECK for approval 2 (simulated)', 1350),
    ('admin@opspilot.dev', 'APPROVAL_REJECTED', 'APPROVAL', '3', 'SUCCESS', 'Rejected: Draining traffic would remove the only healthy capacity. Fix the payment dependency first.', 1290),
    ('engineer@opspilot.dev', 'SERVICE_HEALTH_CHECKED', 'SERVICE', '1', 'SUCCESS', 'HEALTHY -> DEGRADED derived from the last 24 hours of log signals', 12),
    ('viewer@opspilot.dev', 'TOOL_CALL_DENIED', 'TOOL', 'run_connection_diagnostics', 'DENIED', 'Role VIEWER may not call this tool', 900)
) AS seed(actor_email, action, entity_type, entity_id, outcome, details, age_minutes)
LEFT JOIN users actor ON actor.email = seed.actor_email
WHERE NOT EXISTS (SELECT 1 FROM audit_logs);
