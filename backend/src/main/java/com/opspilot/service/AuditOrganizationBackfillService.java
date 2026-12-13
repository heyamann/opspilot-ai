package com.opspilot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repairs historical audit rows whose organization_id was not written.
 *
 * <p>Only rows whose ownership can be established from a database relationship are
 * updated: incidents, services, approvals, executions, investigations and
 * organizations. Rows that cannot be mapped unambiguously (for example login
 * events for an unknown or since-moved user, or tool-call rows whose entity id is
 * a tool key) are deliberately left untouched.</p>
 *
 * <p>The statements are idempotent: they only touch rows with a NULL
 * organization_id, so running the repair repeatedly is safe.</p>
 */
@Service
public class AuditOrganizationBackfillService {

    private static final Logger log = LoggerFactory.getLogger(AuditOrganizationBackfillService.class);

    private final JdbcTemplate jdbcTemplate;

    public AuditOrganizationBackfillService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public BackfillResult backfill() {
        int incidents = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT i.organization_id FROM incidents i
                    WHERE CAST(i.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'INCIDENT'
                  AND EXISTS (
                    SELECT 1 FROM incidents i
                    WHERE CAST(i.id AS VARCHAR) = a.entity_id
                      AND i.organization_id IS NOT NULL)
                """);

        int services = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT s.organization_id FROM services s
                    WHERE CAST(s.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'SERVICE'
                  AND EXISTS (
                    SELECT 1 FROM services s
                    WHERE CAST(s.id AS VARCHAR) = a.entity_id
                      AND s.organization_id IS NOT NULL)
                """);

        int approvals = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT i.organization_id
                    FROM approval_requests ar
                    JOIN incidents i ON i.id = ar.incident_id
                    WHERE CAST(ar.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'APPROVAL'
                  AND EXISTS (
                    SELECT 1
                    FROM approval_requests ar
                    JOIN incidents i ON i.id = ar.incident_id
                    WHERE CAST(ar.id AS VARCHAR) = a.entity_id
                      AND i.organization_id IS NOT NULL)
                """);

        int executions = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT i.organization_id
                    FROM action_executions ae
                    JOIN approval_requests ar ON ar.id = ae.approval_request_id
                    JOIN incidents i ON i.id = ar.incident_id
                    WHERE CAST(ae.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'EXECUTION'
                  AND EXISTS (
                    SELECT 1
                    FROM action_executions ae
                    JOIN approval_requests ar ON ar.id = ae.approval_request_id
                    JOIN incidents i ON i.id = ar.incident_id
                    WHERE CAST(ae.id AS VARCHAR) = a.entity_id
                      AND i.organization_id IS NOT NULL)
                """);

        int investigations = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT i.organization_id
                    FROM investigations inv
                    JOIN incidents i ON i.id = inv.incident_id
                    WHERE CAST(inv.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'INVESTIGATION'
                  AND EXISTS (
                    SELECT 1
                    FROM investigations inv
                    JOIN incidents i ON i.id = inv.incident_id
                    WHERE CAST(inv.id AS VARCHAR) = a.entity_id
                      AND i.organization_id IS NOT NULL)
                """);

        int organizations = update("""
                UPDATE audit_logs a
                SET organization_id = (
                    SELECT o.id FROM organizations o
                    WHERE CAST(o.id AS VARCHAR) = a.entity_id)
                WHERE a.organization_id IS NULL
                  AND a.entity_type = 'ORGANIZATION'
                  AND EXISTS (
                    SELECT 1 FROM organizations o
                    WHERE CAST(o.id AS VARCHAR) = a.entity_id)
                """);

        Long unresolved = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE organization_id IS NULL", Long.class);

        BackfillResult result = new BackfillResult(
                incidents, services, approvals, executions, investigations, organizations,
                unresolved == null ? 0 : unresolved);
        log.info("Audit organization backfill: corrected {} incident, {} service, {} approval, "
                        + "{} execution, {} investigation and {} organization row(s); {} row(s) remain unresolved",
                incidents, services, approvals, executions, investigations, organizations, result.unresolved());
        return result;
    }

    private int update(String sql) {
        return jdbcTemplate.update(sql);
    }

    public record BackfillResult(
            int incidents,
            int services,
            int approvals,
            int executions,
            int investigations,
            int organizations,
            long unresolved) {

        public int corrected() {
            return incidents + services + approvals + executions + investigations + organizations;
        }
    }
}
