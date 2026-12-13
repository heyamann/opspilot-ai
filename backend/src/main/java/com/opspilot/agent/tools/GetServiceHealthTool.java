package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.security.SecurityUser;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class GetServiceHealthTool implements AgentTool {

    private final ServiceRepository serviceRepository;
    private final ApplicationLogRepository logRepository;

    public GetServiceHealthTool(ServiceRepository serviceRepository, ApplicationLogRepository logRepository) {
        this.serviceRepository = serviceRepository;
        this.logRepository = logRepository;
    }

    @Override
    public String key() {
        return "get_service_health";
    }

    @Override
    public String name() {
        return "Get service health";
    }

    @Override
    public String description() {
        return "Reads the simulated health status and the last 24 hours of error rates for one service.";
    }

    @Override
    public Set<Role> allowedRoles() {
        return EnumSet.of(Role.ADMIN, Role.ENGINEER, Role.VIEWER);
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "required", List.of("serviceId"),
                "properties", Map.of(
                        "serviceId", Map.of("type", "integer", "minimum", 1, "description", "Service identifier")));
    }

    @Override
    public boolean simulation() {
        return true;
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> arguments, SecurityUser actor) {
        Long serviceId = (long) ToolArguments.requiredInt(arguments, "serviceId");
        MonitoredService service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Service " + serviceId + " was not found"));

        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        long total = logRepository.countByService_IdAndOccurredAtAfter(serviceId, since);
        long errors = logRepository.countByService_IdAndOccurredAtAfterAndSeverityIn(
                serviceId, since, EnumSet.of(LogSeverity.ERROR, LogSeverity.FATAL));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("serviceId", service.getId());
        output.put("name", service.getName());
        output.put("environment", service.getEnvironment());
        output.put("owningTeam", service.getOwningTeam());
        output.put("healthStatus", service.getHealthStatus());
        output.put("lastHealthCheckAt", service.getLastHealthCheckAt());
        output.put("eventsLast24h", total);
        output.put("errorsLast24h", errors);
        output.put("errorRatePercent", total == 0 ? 0.0 : Math.round(errors * 1000.0 / total) / 10.0);
        output.put("simulation", true);
        output.put("note", "Health is simulated from stored application logs; no live infrastructure is queried.");
        return output;
    }
}
