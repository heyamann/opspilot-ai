-- Demo experience improvements (audit findings F5 and F10).
--
-- 1. Metric samples can be marked as synthetic. Seeded demo series are flagged
--    so the UI can label them as simulated instead of presenting them as live
--    telemetry. Real ingestion always writes synthetic = FALSE (the default).
-- 2. The five seeded demo services get a bounded, clearly-flagged 23-hour metric
--    window so health history is populated on a fresh install. The guard keeps
--    the migration a no-op once a service has any samples (for example after the
--    sample service has reported real telemetry).
-- 3. Seeded demo incidents get incident events and matching audit history so the
--    timeline and history panels are not empty on a fresh install.

ALTER TABLE metric_samples ADD COLUMN synthetic BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_metric_samples_synthetic ON metric_samples (service_id, synthetic);

-- ------------------------------------------------ demo metric series (23h) ---

INSERT INTO metric_samples (
    organization_id, service_id, metric_name, metric_type, metric_value,
    unit, occurred_at, attributes, synthetic, created_at, updated_at)
SELECT s.organization_id, s.id, 'http.server.requests.mean', 'GAUGE',
       (cfg.base_mean + cfg.amplitude * sin(extract(epoch FROM ts) / 5400.0))::double precision,
       'ms', ts, '{"demo":true}', TRUE, now(), now()
FROM (VALUES
    ('payment-service', 182.0, 38.0),
    ('authentication-service', 46.0, 9.0),
    ('notification-service', 124.0, 22.0),
    ('user-management-service', 61.0, 11.0),
    ('order-processing-service', 348.0, 64.0)
) AS cfg(service_name, base_mean, amplitude)
JOIN services s ON s.name = cfg.service_name
JOIN organizations o ON o.id = s.organization_id AND o.slug = 'opspilot-demo'
CROSS JOIN generate_series(now() - interval '23 hours', now(), interval '15 minutes') AS ts
WHERE NOT EXISTS (SELECT 1 FROM metric_samples existing WHERE existing.service_id = s.id)
  AND s.archived = FALSE;

INSERT INTO metric_samples (
    organization_id, service_id, metric_name, metric_type, metric_value,
    unit, occurred_at, attributes, synthetic, created_at, updated_at)
SELECT s.organization_id, s.id, 'http.server.requests.count', 'COUNTER',
       GREATEST(0, (cfg.base_count + cfg.amplitude * sin(extract(epoch FROM ts) / 3600.0)))::double precision,
       'requests', ts, '{"demo":true}', TRUE, now(), now()
FROM (VALUES
    ('payment-service', 420.0, 70.0),
    ('authentication-service', 710.0, 120.0),
    ('notification-service', 240.0, 40.0),
    ('user-management-service', 505.0, 85.0),
    ('order-processing-service', 180.0, 45.0)
) AS cfg(service_name, base_count, amplitude)
JOIN services s ON s.name = cfg.service_name
JOIN organizations o ON o.id = s.organization_id AND o.slug = 'opspilot-demo'
CROSS JOIN generate_series(now() - interval '23 hours', now(), interval '15 minutes') AS ts
WHERE NOT EXISTS (SELECT 1 FROM metric_samples existing
                  WHERE existing.service_id = s.id
                    AND (existing.synthetic = FALSE
                         OR existing.metric_name = 'http.server.requests.count'))
  AND s.archived = FALSE;

INSERT INTO metric_samples (
    organization_id, service_id, metric_name, metric_type, metric_value,
    unit, occurred_at, attributes, synthetic, created_at, updated_at)
SELECT s.organization_id, s.id, 'jvm.memory.used', 'GAUGE',
       GREATEST(0, (cfg.base_bytes + cfg.amplitude * sin(extract(epoch FROM ts) / 7200.0)))::double precision,
       'bytes', ts, '{"demo":true}', TRUE, now(), now()
FROM (VALUES
    ('payment-service', 536870912.0, 33554432.0),
    ('authentication-service', 398458880.0, 20971520.0),
    ('notification-service', 314572800.0, 25165824.0),
    ('user-management-service', 440401920.0, 31457280.0),
    ('order-processing-service', 639631360.0, 46137344.0)
) AS cfg(service_name, base_bytes, amplitude)
JOIN services s ON s.name = cfg.service_name
JOIN organizations o ON o.id = s.organization_id AND o.slug = 'opspilot-demo'
CROSS JOIN generate_series(now() - interval '23 hours', now(), interval '15 minutes') AS ts
WHERE NOT EXISTS (SELECT 1 FROM metric_samples existing
                  WHERE existing.service_id = s.id
                    AND (existing.synthetic = FALSE
                         OR existing.metric_name = 'jvm.memory.used'))
  AND s.archived = FALSE;

-- -------------------------------------- demo incident timeline and history ---

INSERT INTO incident_events (incident_id, event_type, actor, message, occurred_at, created_at, updated_at)
SELECT i.id, 'INCIDENT_CREATED', COALESCE(creator.email, 'system@opspilot.dev'),
       'Incident opened from demo data: ' || i.title, i.created_at, now(), now()
FROM incidents i
JOIN services s ON s.id = i.service_id
JOIN organizations o ON o.id = i.organization_id AND o.slug = 'opspilot-demo'
LEFT JOIN users creator ON creator.id = i.assigned_to
WHERE i.reference IN ('INC-1001', 'INC-1002', 'INC-1003', 'INC-1004', 'INC-1005', 'INC-1006')
  AND NOT EXISTS (SELECT 1 FROM incident_events e WHERE e.incident_id = i.id);

INSERT INTO incident_events (incident_id, event_type, actor, message, occurred_at, created_at, updated_at)
SELECT i.id, 'ASSIGNED', assignee.email,
       'Assigned to ' || assignee.full_name || ' by the demo seed', i.created_at + interval '2 minutes', now(), now()
FROM incidents i
JOIN services s ON s.id = i.service_id
JOIN organizations o ON o.id = i.organization_id AND o.slug = 'opspilot-demo'
JOIN users assignee ON assignee.id = i.assigned_to
WHERE i.reference IN ('INC-1001', 'INC-1002', 'INC-1003', 'INC-1005', 'INC-1006')
  AND NOT EXISTS (SELECT 1 FROM incident_events e WHERE e.incident_id = i.id AND e.event_type = 'ASSIGNED');

INSERT INTO incident_events (incident_id, event_type, actor, message, occurred_at, created_at, updated_at)
SELECT i.id, 'STATUS_CHANGED', COALESCE(assignee.email, 'system@opspilot.dev'),
       'Status moved from OPEN to ' || i.status || ' during the demo window',
       COALESCE(i.resolved_at, i.created_at + interval '25 minutes'), now(), now()
FROM incidents i
JOIN services s ON s.id = i.service_id
JOIN organizations o ON o.id = i.organization_id AND o.slug = 'opspilot-demo'
LEFT JOIN users assignee ON assignee.id = i.assigned_to
WHERE i.reference IN ('INC-1002', 'INC-1003', 'INC-1005', 'INC-1006')
  AND i.status <> 'OPEN'
  AND NOT EXISTS (SELECT 1 FROM incident_events e WHERE e.incident_id = i.id AND e.event_type = 'STATUS_CHANGED');

INSERT INTO audit_logs (actor_id, actor_email, action, entity_type, entity_id, outcome,
                        details, ip_address, created_at, organization_id)
SELECT i.assigned_to, COALESCE(creator.email, 'system@opspilot.dev'),
       'INCIDENT_CREATED', 'INCIDENT', i.id::text, 'SUCCESS',
       i.reference || ' (' || i.severity || ') opened on ' || s.name,
       '127.0.0.1', i.created_at, i.organization_id
FROM incidents i
JOIN services s ON s.id = i.service_id
JOIN organizations o ON o.id = i.organization_id AND o.slug = 'opspilot-demo'
LEFT JOIN users creator ON creator.id = i.assigned_to
WHERE i.reference IN ('INC-1001', 'INC-1002', 'INC-1003', 'INC-1004', 'INC-1005', 'INC-1006')
  AND NOT EXISTS (SELECT 1 FROM audit_logs a
                  WHERE a.entity_type = 'INCIDENT' AND a.entity_id = i.id::text);

INSERT INTO audit_logs (actor_id, actor_email, action, entity_type, entity_id, outcome,
                        details, ip_address, created_at, organization_id)
SELECT i.assigned_to, COALESCE(assignee.email, 'system@opspilot.dev'),
       'INCIDENT_STATUS_CHANGED', 'INCIDENT', i.id::text, 'SUCCESS',
       'status OPEN -> ' || i.status, '127.0.0.1',
       COALESCE(i.resolved_at, i.created_at + interval '25 minutes'), i.organization_id
FROM incidents i
JOIN services s ON s.id = i.service_id
JOIN organizations o ON o.id = i.organization_id AND o.slug = 'opspilot-demo'
LEFT JOIN users assignee ON assignee.id = i.assigned_to
WHERE i.reference IN ('INC-1002', 'INC-1003', 'INC-1005', 'INC-1006')
  AND i.status <> 'OPEN'
  AND NOT EXISTS (SELECT 1 FROM audit_logs a
                  WHERE a.entity_type = 'INCIDENT' AND a.entity_id = i.id::text
                    AND a.action = 'INCIDENT_STATUS_CHANGED');
