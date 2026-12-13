package com.opspilot.api.dto;

import com.opspilot.domain.AuditLog;
import com.opspilot.domain.enums.AuditOutcome;

import java.time.Instant;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditEntry(
            Long id,
            Long actorId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            AuditOutcome outcome,
            String details,
            String ipAddress,
            Instant createdAt) {

        public static AuditEntry from(AuditLog log) {
            return new AuditEntry(
                    log.getId(),
                    log.getActorId(),
                    log.getActorEmail(),
                    log.getAction(),
                    log.getEntityType(),
                    log.getEntityId(),
                    log.getOutcome(),
                    log.getDetails(),
                    log.getIpAddress(),
                    log.getCreatedAt());
        }
    }
}
