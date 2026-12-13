package com.opspilot.service;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.IncidentEvent;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.TelemetryEvent;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentEventRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.TelemetryEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The initial telemetry-to-incident correlation workflow.
 *
 * <p>Rules (documented in README.md / docs/TELEMETRY.md):</p>
 * <ol>
 *   <li>Only ERROR/FATAL records, records carrying an exception class or HTTP 5xx
 *       responses qualify. INFO/WARN telemetry is stored but never opens an incident.</li>
 *   <li>Severity: FATAL -&gt; CRITICAL, ERROR with 5xx/exception -&gt; HIGH, other ERROR -&gt; MEDIUM.</li>
 *   <li>The fingerprint is SHA-256 of service + exception class + normalised message.</li>
 *   <li>A matching active incident (OPEN/INVESTIGATING/MITIGATING) seen within the
 *       correlation window absorbs the event: occurrence counter and last-seen are
 *       updated and the event is attached instead of opening a second incident.</li>
 *   <li>Otherwise one new incident is created with source TELEMETRY.</li>
 * </ol>
 */
@Service
public class IncidentCorrelationService {

    private static final Logger log = LoggerFactory.getLogger(IncidentCorrelationService.class);
    private static final Set<IncidentStatus> ACTIVE_STATUSES =
            EnumSet.of(IncidentStatus.OPEN, IncidentStatus.INVESTIGATING, IncidentStatus.MITIGATING);

    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository incidentEventRepository;
    private final ApplicationLogRepository logRepository;
    private final TelemetryEventRepository eventRepository;
    private final ServiceCredentialService credentialService;
    private final AuditService auditService;
    private final long windowMinutes;

    public IncidentCorrelationService(
            IncidentRepository incidentRepository,
            IncidentEventRepository incidentEventRepository,
            ApplicationLogRepository logRepository,
            TelemetryEventRepository eventRepository,
            ServiceCredentialService credentialService,
            AuditService auditService,
            @Value("${opspilot.telemetry.correlation-window-minutes:30}") long windowMinutes) {
        this.incidentRepository = incidentRepository;
        this.incidentEventRepository = incidentEventRepository;
        this.logRepository = logRepository;
        this.eventRepository = eventRepository;
        this.credentialService = credentialService;
        this.auditService = auditService;
        this.windowMinutes = Math.max(1, windowMinutes);
    }

    public boolean qualifies(LogSeverity severity, Integer httpStatus, String exceptionClass) {
        if (severity == LogSeverity.FATAL) {
            return true;
        }
        if (severity != LogSeverity.ERROR) {
            return false;
        }
        return (httpStatus != null && httpStatus >= 500)
                || (exceptionClass != null && !exceptionClass.isBlank());
    }

    public IncidentSeverity severityFor(LogSeverity severity, Integer httpStatus, String exceptionClass) {
        if (severity == LogSeverity.FATAL) {
            return IncidentSeverity.CRITICAL;
        }
        if ((httpStatus != null && httpStatus >= 500) || (exceptionClass != null && !exceptionClass.isBlank())) {
            return IncidentSeverity.HIGH;
        }
        return IncidentSeverity.MEDIUM;
    }

    public String fingerprint(Long serviceId, String exceptionClass, String message) {
        String normalised = message == null
                ? ""
                : message.toLowerCase(Locale.ROOT)
                        .replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<uuid>")
                        .replaceAll("\\b\\d+\\b", "<n>")
                        .replaceAll("\\s+", " ")
                        .trim();
        if (normalised.length() > 240) {
            normalised = normalised.substring(0, 240);
        }
        return credentialServiceFingerprint(serviceId, exceptionClass, normalised);
    }

    private String credentialServiceFingerprint(Long serviceId, String exceptionClass, String normalised) {
        return ServiceCredentialService.fingerprint(String.valueOf(serviceId), exceptionClass, normalised);
    }

    @Transactional
    public CorrelationResult correlate(
            MonitoredService service,
            Instant occurredAt,
            LogSeverity severity,
            Integer httpStatus,
            String exceptionClass,
            String message,
            String traceId) {

        if (!qualifies(severity, httpStatus, exceptionClass)) {
            return CorrelationResult.none();
        }

        String fingerprint = fingerprint(service.getId(), exceptionClass, message);
        Instant windowStart = occurredAt.minus(Duration.ofMinutes(windowMinutes));

        // One failed request emits several signals (an application log and an error
        // span, for example). A trace id that is already attached to an active
        // incident identifies the same request, so the signal is attached without
        // opening a second incident or inflating the occurrence counter. Evidence is
        // preserved because the caller links the stored record to that incident.
        Incident traceLinked = traceLinkedIncident(service, traceId, windowStart);
        if (traceLinked != null) {
            if (traceLinked.getLastSeenAt() == null || traceLinked.getLastSeenAt().isBefore(occurredAt)) {
                traceLinked.setLastSeenAt(occurredAt);
                incidentRepository.save(traceLinked);
            }
            timeline(traceLinked, "TELEMETRY_TRACE_CORRELATED", "telemetry:" + service.getName(),
                    "Attached a related signal from trace " + traceId
                            + " to this incident (same request, no new occurrence counted).");
            return new CorrelationResult(traceLinked.getId(), traceLinked.getReference(), false);
        }

        Incident existing = incidentRepository
                .findFirstByService_IdAndFingerprintAndStatusInOrderByCreatedAtDesc(
                        service.getId(), fingerprint, ACTIVE_STATUSES)
                .filter(incident -> incident.getLastSeenAt() == null
                        || !incident.getLastSeenAt().isBefore(windowStart))
                .orElse(null);

        if (existing != null) {
            existing.setOccurrenceCount(existing.getOccurrenceCount() + 1);
            existing.setLastSeenAt(occurredAt);
            incidentRepository.save(existing);
            timeline(existing, "TELEMETRY_CORRELATED",
                    "telemetry:" + service.getName(),
                    "Occurrence " + existing.getOccurrenceCount() + " matched an active incident (trace "
                            + (traceId == null ? "n/a" : traceId) + ").");
            return new CorrelationResult(existing.getId(), existing.getReference(), false);
        }

        Incident incident = new Incident();
        incident.setReference("TMP-" + UUID.randomUUID().toString().substring(0, 8));
        incident.setTitle(titleFor(service, exceptionClass, httpStatus));
        incident.setDescription(descriptionFor(service, exceptionClass, httpStatus, message));
        incident.setSeverity(severityFor(severity, httpStatus, exceptionClass));
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setOrganization(service.getOrganization());
        incident.setFingerprint(fingerprint);
        incident.setSource("TELEMETRY");
        incident.setOccurrenceCount(1);
        incident.setLastSeenAt(occurredAt);
        Incident saved = incidentRepository.save(incident);
        saved.setReference("INC-" + (1000 + saved.getId()));
        incidentRepository.save(saved);

        timeline(saved, "TELEMETRY_INCIDENT_CREATED", "telemetry:" + service.getName(),
                "Created from " + severity + " telemetry: "
                        + (message == null ? "no message" : truncate(message, 400)));
        // Ingestion is authenticated by a service credential, not a user principal,
        // so resolve the tenant from the credential's service relationship.
        auditService.recordForOrganization(service.getOrganizationId(),
                null, "telemetry:" + service.getName(), "INCIDENT_CREATED_FROM_TELEMETRY",
                "INCIDENT", String.valueOf(saved.getId()), AuditOutcome.SUCCESS,
                saved.getReference() + " " + saved.getSeverity() + " on " + service.getName(), "ingestion");
        log.info("Telemetry opened incident {} for service {} ({})", saved.getReference(), service.getName(), severity);
        return new CorrelationResult(saved.getId(), saved.getReference(), true);
    }

    @Transactional
    public void timeline(Incident incident, String eventType, String actor, String message) {
        IncidentEvent event = new IncidentEvent();
        event.setIncident(incident);
        event.setEventType(eventType);
        event.setActor(actor);
        event.setMessage(truncate(message, 2000));
        event.setOccurredAt(Instant.now());
        incidentEventRepository.save(event);
    }

    public long windowMinutes() {
        return windowMinutes;
    }

    /**
     * Finds an active incident that already owns a signal with this trace id for the
     * same service. Only incidents seen inside the correlation window are reused, so
     * an old incident is never revived by a later request that reuses a trace id.
     */
    private Incident traceLinkedIncident(MonitoredService service, String traceId, Instant windowStart) {
        if (traceId == null || traceId.isBlank()) {
            return null;
        }
        Incident fromLogs = logRepository
                .findFirstByService_IdAndTraceIdAndIncidentIsNotNullOrderByOccurredAtDesc(service.getId(), traceId)
                .map(ApplicationLog::getIncident)
                .orElse(null);
        if (isReusable(fromLogs, windowStart)) {
            return fromLogs;
        }
        Incident fromEvents = eventRepository
                .findFirstByService_IdAndTraceIdAndIncidentIsNotNullOrderByOccurredAtDesc(service.getId(), traceId)
                .map(TelemetryEvent::getIncident)
                .orElse(null);
        return isReusable(fromEvents, windowStart) ? fromEvents : null;
    }

    private boolean isReusable(Incident incident, Instant windowStart) {
        if (incident == null || !ACTIVE_STATUSES.contains(incident.getStatus())) {
            return false;
        }
        return incident.getLastSeenAt() == null || !incident.getLastSeenAt().isBefore(windowStart);
    }

    private String titleFor(MonitoredService service, String exceptionClass, Integer httpStatus) {
        if (exceptionClass != null && !exceptionClass.isBlank()) {
            return truncate(exceptionClass + " on " + service.getName(), 200);
        }
        return truncate("HTTP " + (httpStatus == null ? "5xx" : httpStatus) + " errors on " + service.getName(), 200);
    }

    private String descriptionFor(
            MonitoredService service, String exceptionClass, Integer httpStatus, String message) {
        StringBuilder builder = new StringBuilder("Automatically opened by the OpsPilot telemetry correlation engine.\n\n");
        builder.append("Service: ").append(service.getName())
                .append(" (").append(service.getEnvironment()).append(")\n");
        builder.append("Source: application telemetry received through the ingestion API\n");
        builder.append("Fingerprint rule: service + exception class + normalised message\n");
        if (exceptionClass != null && !exceptionClass.isBlank()) {
            builder.append("Exception: ").append(exceptionClass).append('\n');
        }
        if (httpStatus != null) {
            builder.append("HTTP status: ").append(httpStatus).append('\n');
        }
        builder.append('\n').append(truncate(message, 1200));
        return truncate(builder.toString(), 4000);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    public record CorrelationResult(Long incidentId, String incidentReference, boolean created) {
        public static CorrelationResult none() {
            return new CorrelationResult(null, null, false);
        }
    }
}
