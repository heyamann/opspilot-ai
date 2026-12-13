package com.opspilot.investigation;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.ServiceDependency;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.ServiceDependencyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class InvestigationDataLoader {

    private final ApplicationLogRepository logRepository;
    private final IncidentRepository incidentRepository;
    private final ServiceDependencyRepository dependencyRepository;
    private final int windowHours;
    private final int maxLogs;

    public InvestigationDataLoader(
            ApplicationLogRepository logRepository,
            IncidentRepository incidentRepository,
            ServiceDependencyRepository dependencyRepository,
            @Value("${opspilot.investigations.log-window-hours:72}") int windowHours,
            @Value("${opspilot.investigations.max-logs:400}") int maxLogs) {
        this.logRepository = logRepository;
        this.incidentRepository = incidentRepository;
        this.dependencyRepository = dependencyRepository;
        this.windowHours = windowHours;
        this.maxLogs = maxLogs;
    }

    @Transactional(readOnly = true)
    public InvestigationContext load(Incident incident) {
        Long serviceId = incident.getService().getId();
        Instant windowStart = Instant.now().minus(windowHours, ChronoUnit.HOURS);

        List<ApplicationLog> logs = logRepository.findByService_IdAndOccurredAtAfterOrderByOccurredAtDesc(
                serviceId, windowStart, PageRequest.of(0, maxLogs));

        List<Incident> history = incidentRepository
                .findByService_IdAndCreatedAtAfterOrderByCreatedAtDesc(
                        serviceId,
                        Instant.now().minus(90, ChronoUnit.DAYS),
                        PageRequest.of(0, 20))
                .stream()
                .filter(candidate -> !candidate.getId().equals(incident.getId()))
                .toList();

        List<ServiceDependency> dependencies =
                dependencyRepository.findByService_IdOrderByDependsOnService_NameAsc(serviceId);

        return new InvestigationContext(
                incident,
                incident.getService(),
                logs,
                history,
                dependencies,
                windowStart,
                windowHours);
    }
}
