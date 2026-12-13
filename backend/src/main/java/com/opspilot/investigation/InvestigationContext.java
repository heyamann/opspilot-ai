package com.opspilot.investigation;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.ServiceDependency;

import java.time.Instant;
import java.util.List;

public record InvestigationContext(
        Incident incident,
        MonitoredService service,
        List<ApplicationLog> logs,
        List<Incident> historicalIncidents,
        List<ServiceDependency> dependencies,
        Instant windowStart,
        int windowHours) {
}
