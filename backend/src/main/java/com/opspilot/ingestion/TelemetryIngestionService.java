package com.opspilot.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.dto.TelemetryDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.MetricSample;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.TelemetryEvent;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.MetricSampleRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.TelemetryEventRepository;
import com.opspilot.service.IncidentCorrelationService;
import com.opspilot.service.ServiceCredentialService;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class TelemetryIngestionService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryIngestionService.class);
    private static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);
    private static final Duration MAX_AGE = Duration.ofDays(30);

    private final ServiceRepository serviceRepository;
    private final ApplicationLogRepository logRepository;
    private final TelemetryEventRepository eventRepository;
    private final MetricSampleRepository metricRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentCorrelationService correlationService;
    private final TelemetrySanitizer sanitizer;
    private final ObjectMapper objectMapper;

    public TelemetryIngestionService(
            ServiceRepository serviceRepository,
            ApplicationLogRepository logRepository,
            TelemetryEventRepository eventRepository,
            MetricSampleRepository metricRepository,
            IncidentRepository incidentRepository,
            IncidentCorrelationService correlationService,
            TelemetrySanitizer sanitizer,
            ObjectMapper objectMapper) {
        this.serviceRepository = serviceRepository;
        this.logRepository = logRepository;
        this.eventRepository = eventRepository;
        this.metricRepository = metricRepository;
        this.incidentRepository = incidentRepository;
        this.correlationService = correlationService;
        this.sanitizer = sanitizer;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TelemetryDtos.IngestionResponse ingestLogs(
            ServiceCredentialService.AuthenticatedService auth, TelemetryDtos.LogBatch batch) {
        MonitoredService service = requireService(auth);
        if (batch == null || batch.records() == null || batch.records().isEmpty()) {
            throw ApiException.badRequest("EMPTY_BATCH", "records must contain at least one log record");
        }
        List<String> warnings = new ArrayList<>();
        int accepted = 0;
        int rejected = 0;
        Long incidentId = null;
        String incidentReference = null;

        for (TelemetryDtos.LogRecord record : batch.records()) {
            String problem = timestampProblem(record.timestamp());
            if (problem != null) {
                rejected++;
                warnings.add(problem);
                continue;
            }
            LogSeverity severity = LogSeverity.valueOf(
                    sanitizer.severityOrDefault(record.level(), LogSeverity.INFO));

            ApplicationLog entity = new ApplicationLog();
            entity.setOrganization(service.getOrganization());
            entity.setService(service);
            entity.setOccurredAt(record.timestamp());
            entity.setSeverity(severity);
            entity.setMessage(truncate(record.message(), 2000));
            entity.setLogger(truncate(record.logger(), 160));
            entity.setEventType(truncate(record.eventType(), 80));
            entity.setHttpStatus(record.httpStatus());
            entity.setLatencyMs(record.latencyMs());
            entity.setRequestId(truncate(record.requestId(), 80));
            entity.setErrorCode(truncate(record.errorCode(), 60));
            entity.setTraceId(truncate(record.traceId(), 64));
            entity.setSpanId(truncate(record.spanId(), 32));
            entity.setEnvironment(environment(record.environment(), batch.environment(), service));
            entity.setExceptionClass(truncate(record.exceptionClass(), 200));
            entity.setExceptionMessage(truncate(record.exceptionMessage(), 2000));
            entity.setAttributes(attributes(record.attributes(), warnings));

            if (correlationService.qualifies(severity, record.httpStatus(), record.exceptionClass())) {
                IncidentCorrelationService.CorrelationResult result = correlationService.correlate(
                        service,
                        record.timestamp(),
                        severity,
                        record.httpStatus(),
                        record.exceptionClass(),
                        record.message(),
                        record.traceId());
                if (result.incidentId() != null) {
                    entity.setIncident(incidentRepository.getReferenceById(result.incidentId()));
                    if (incidentId == null) {
                        incidentId = result.incidentId();
                        incidentReference = result.incidentReference();
                    }
                }
            }
            logRepository.save(entity);
            accepted++;
        }

        touch(service);
        return new TelemetryDtos.IngestionResponse(
                accepted, rejected, 0, warnings, incidentId, incidentReference, service.getName());
    }

    @Transactional
    public TelemetryDtos.IngestionResponse ingestEvents(
            ServiceCredentialService.AuthenticatedService auth, TelemetryDtos.EventBatch batch) {
        MonitoredService service = requireService(auth);
        if (batch == null || batch.events() == null || batch.events().isEmpty()) {
            throw ApiException.badRequest("EMPTY_BATCH", "events must contain at least one event");
        }
        List<String> warnings = new ArrayList<>();
        int accepted = 0;
        int rejected = 0;
        int duplicates = 0;
        Long incidentId = null;
        String incidentReference = null;

        for (TelemetryDtos.EventRecord record : batch.events()) {
            String problem = timestampProblem(record.timestamp());
            if (problem != null) {
                rejected++;
                warnings.add(problem);
                continue;
            }
            if (record.dedupeKey() != null && !record.dedupeKey().isBlank()
                    && eventRepository.findByService_IdAndDedupeKey(service.getId(), record.dedupeKey()).isPresent()) {
                duplicates++;
                continue;
            }

            LogSeverity severity = LogSeverity.valueOf(
                    sanitizer.severityOrDefault(record.severity(), LogSeverity.INFO));

            TelemetryEvent entity = new TelemetryEvent();
            entity.setOrganization(service.getOrganization());
            entity.setService(service);
            entity.setEventType(truncate(record.eventType() == null ? "EVENT" : record.eventType(), 60));
            entity.setSeverity(severity);
            entity.setName(truncate(record.name(), 200));
            entity.setMessage(truncate(record.message(), 2000));
            entity.setTraceId(truncate(record.traceId(), 64));
            entity.setSpanId(truncate(record.spanId(), 32));
            entity.setDurationMs(record.durationMs());
            entity.setHttpStatus(record.httpStatus());
            entity.setExceptionClass(truncate(record.exceptionClass(), 200));
            entity.setDedupeKey(truncate(record.dedupeKey(), 120));
            entity.setOccurredAt(record.timestamp());
            entity.setEnvironment(environment(record.environment(), batch.environment(), service));
            entity.setAttributes(attributes(record.attributes(), warnings));

            if (correlationService.qualifies(severity, record.httpStatus(), record.exceptionClass())) {
                IncidentCorrelationService.CorrelationResult result = correlationService.correlate(
                        service,
                        record.timestamp(),
                        severity,
                        record.httpStatus(),
                        record.exceptionClass(),
                        record.message() == null ? record.name() : record.message(),
                        record.traceId());
                if (result.incidentId() != null) {
                    entity.setIncident(incidentRepository.getReferenceById(result.incidentId()));
                    if (incidentId == null) {
                        incidentId = result.incidentId();
                        incidentReference = result.incidentReference();
                    }
                }
            }
            eventRepository.save(entity);
            accepted++;
        }

        touch(service);
        return new TelemetryDtos.IngestionResponse(
                accepted, rejected, duplicates, warnings, incidentId, incidentReference, service.getName());
    }

    @Transactional
    public TelemetryDtos.IngestionResponse ingestMetrics(
            ServiceCredentialService.AuthenticatedService auth, TelemetryDtos.MetricBatch batch) {
        MonitoredService service = requireService(auth);
        if (batch == null || batch.metrics() == null || batch.metrics().isEmpty()) {
            throw ApiException.badRequest("EMPTY_BATCH", "metrics must contain at least one sample");
        }
        List<String> warnings = new ArrayList<>();
        int accepted = 0;
        int rejected = 0;

        for (TelemetryDtos.MetricRecord record : batch.metrics()) {
            String problem = timestampProblem(record.timestamp());
            if (problem != null) {
                rejected++;
                warnings.add(problem);
                continue;
            }
            MetricSample sample = new MetricSample();
            sample.setOrganization(service.getOrganization());
            sample.setService(service);
            sample.setMetricName(truncate(record.name(), 120));
            sample.setMetricType(truncate(record.type() == null ? "GAUGE" : record.type().toUpperCase(), 20));
            sample.setValue(record.value());
            sample.setUnit(truncate(record.unit(), 40));
            sample.setOccurredAt(record.timestamp());
            sample.setAttributes(attributes(record.attributes(), warnings));
            metricRepository.save(sample);
            accepted++;
        }

        touch(service);
        return new TelemetryDtos.IngestionResponse(
                accepted, rejected, 0, warnings, null, null, service.getName());
    }

    @Transactional(readOnly = true)
    public PageResponse<TelemetryDtos.TelemetryEventView> searchEvents(
            Long organizationId,
            String query,
            Long serviceId,
            LogSeverity severity,
            Instant from,
            Instant to,
            Pageable pageable) {

        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("INVALID_TIME_RANGE", "'from' must be before 'to'");
        }

        Specification<TelemetryEvent> specification = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("message")), pattern),
                        cb.like(cb.lower(root.get("traceId")), pattern),
                        cb.like(cb.lower(root.get("exceptionClass")), pattern)));
            }
            if (serviceId != null) {
                predicates.add(cb.equal(root.get("service").get("id"), serviceId));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<TelemetryEvent> page = eventRepository.findAll(specification, pageable);
        return PageResponse.from(page, TelemetryDtos.TelemetryEventView::from);
    }

    private MonitoredService requireService(ServiceCredentialService.AuthenticatedService auth) {
        return serviceRepository.findByIdAndOrganization_Id(auth.serviceId(), auth.organizationId())
                .orElseThrow(() -> ApiException.forbidden("INGESTION_SERVICE_MISMATCH",
                        "The ingestion credential does not belong to this organization's service"));
    }

    private void touch(MonitoredService service) {
        service.setLastTelemetryAt(Instant.now());
        service.setLastIngestionError(null);
        service.setLastIngestionErrorAt(null);
        serviceRepository.save(service);
    }

    private String timestampProblem(Instant timestamp) {
        if (timestamp == null) {
            return "Rejected a record without a timestamp";
        }
        Instant now = Instant.now();
        if (timestamp.isAfter(now.plus(MAX_CLOCK_SKEW))) {
            return "Rejected a record timestamped more than 5 minutes in the future";
        }
        if (timestamp.isBefore(now.minus(MAX_AGE))) {
            return "Rejected a record older than 30 days";
        }
        return null;
    }

    private String environment(String recordEnvironment, String batchEnvironment, MonitoredService service) {
        String value = recordEnvironment != null && !recordEnvironment.isBlank()
                ? recordEnvironment
                : (batchEnvironment != null && !batchEnvironment.isBlank()
                        ? batchEnvironment
                        : service.getEnvironment().name());
        return truncate(value, 20);
    }

    private String attributes(Map<String, Object> attributes, List<String> warnings) {
        Map<String, Object> clean = sanitizer.sanitize(attributes);
        if (clean.size() != (attributes == null ? 0 : attributes.size())) {
            warnings.add("Dropped credential-bearing attribute keys from a record");
        }
        if (clean.isEmpty()) {
            return null;
        }
        try {
            return truncate(objectMapper.writeValueAsString(clean), 4000);
        } catch (Exception exception) {
            log.debug("Could not serialise telemetry attributes", exception);
            return null;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
