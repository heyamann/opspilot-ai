package com.opspilot.api.dto;

import com.opspilot.domain.Incident;
import com.opspilot.domain.IncidentComment;
import com.opspilot.domain.IncidentEvent;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    public record IncidentSummary(
            Long id,
            String reference,
            String title,
            IncidentSeverity severity,
            IncidentStatus status,
            Long serviceId,
            String serviceName,
            UserDtos.UserSummary assignedTo,
            String source,
            int occurrenceCount,
            Instant lastSeenAt,
            Instant createdAt,
            Instant updatedAt,
            Instant resolvedAt) {

        public static IncidentSummary from(Incident incident) {
            return new IncidentSummary(
                    incident.getId(),
                    incident.getReference(),
                    incident.getTitle(),
                    incident.getSeverity(),
                    incident.getStatus(),
                    incident.getService().getId(),
                    incident.getService().getName(),
                    incident.getAssignedEngineer() == null ? null : UserDtos.UserSummary.from(incident.getAssignedEngineer()),
                    incident.getSource(),
                    incident.getOccurrenceCount(),
                    incident.getLastSeenAt(),
                    incident.getCreatedAt(),
                    incident.getUpdatedAt(),
                    incident.getResolvedAt());
        }
    }

    public record HistoryEntry(
            String action,
            String actorEmail,
            AuditOutcome outcome,
            String details,
            Instant occurredAt) {
    }

    public record CommentView(
            Long id,
            Long authorId,
            String authorName,
            String authorEmail,
            String body,
            Instant createdAt) {

        public static CommentView from(IncidentComment comment) {
            return new CommentView(
                    comment.getId(),
                    comment.getAuthor().getId(),
                    comment.getAuthor().getFullName(),
                    comment.getAuthor().getEmail(),
                    comment.getBody(),
                    comment.getCreatedAt());
        }
    }

    public record TimelineEntry(
            Long id,
            String eventType,
            String actor,
            String message,
            Instant occurredAt) {

        public static TimelineEntry from(IncidentEvent event) {
            return new TimelineEntry(
                    event.getId(),
                    event.getEventType(),
                    event.getActor(),
                    event.getMessage(),
                    event.getOccurredAt());
        }
    }

    public record IncidentDetail(
            IncidentSummary incident,
            String description,
            List<IncidentStatus> allowedNextStatuses,
            List<HistoryEntry> history,
            List<CommentView> comments,
            List<TimelineEntry> timeline,
            long investigationCount,
            boolean canReopen) {
    }

    public record CreateIncidentRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 4000) String description,
            @NotNull IncidentSeverity severity,
            @NotNull Long serviceId,
            Long assigneeId) {
    }

    public record UpdateIncidentRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 4000) String description,
            @NotNull IncidentSeverity severity) {
    }

    public record UpdateStatusRequest(
            @NotNull IncidentStatus status,
            @Size(max = 500) String note) {
    }

    public record AssignRequest(Long assigneeId) {
    }

    public record AddCommentRequest(
            @NotBlank @Size(max = 4000) String body) {
    }

    public record ReopenRequest(
            @Size(max = 500) String note) {
    }
}
