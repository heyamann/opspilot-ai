package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.security.SecurityUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class InspectDatabaseConnectionsTool implements AgentTool {

    private final ServiceRepository serviceRepository;
    private final ApplicationLogRepository logRepository;

    public InspectDatabaseConnectionsTool(ServiceRepository serviceRepository, ApplicationLogRepository logRepository) {
        this.serviceRepository = serviceRepository;
        this.logRepository = logRepository;
    }

    @Override
    public String key() {
        return "inspect_database_connections";
    }

    @Override
    public String name() {
        return "Inspect database connections";
    }

    @Override
    public String description() {
        return "Derives simulated connection-pool saturation metrics from recent database log signals.";
    }

    @Override
    public Set<Role> allowedRoles() {
        return EnumSet.of(Role.ADMIN, Role.ENGINEER);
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

        Instant since = Instant.now().minus(2, ChronoUnit.HOURS);
        List<ApplicationLog> logs = logRepository.findByService_IdAndOccurredAtAfterOrderByOccurredAtDesc(
                serviceId, since, PageRequest.of(0, 200));
        long failures = logs.stream().filter(this::looksLikeDatabaseFailure).count();

        int utilization = (int) Math.min(99, 25 + failures * 6);
        int waitingThreads = (int) Math.min(50, failures * 2);
        String state = utilization >= 85 ? "SATURATED" : utilization >= 60 ? "ELEVATED" : "NORMAL";

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("service", service.getName());
        output.put("windowHours", 2);
        output.put("signalsObserved", logs.size());
        output.put("databaseFailureSignals", failures);
        output.put("estimatedPoolUtilizationPercent", utilization);
        output.put("estimatedWaitingThreads", waitingThreads);
        output.put("poolState", state);
        output.put("recommendation", switch (state) {
            case "SATURATED" -> "Increase the connection pool and run connection diagnostics before restarting.";
            case "ELEVATED" -> "Inspect slow queries and connection leak warnings; scale the pool if the trend continues.";
            default -> "Pool pressure is within the normal simulated range.";
        });
        output.put("simulation", true);
        output.put("note", "These metrics are deterministic estimates derived from stored log signals, not live pool counters.");
        return output;
    }

    private boolean looksLikeDatabaseFailure(ApplicationLog log) {
        String message = log.getMessage() == null ? "" : log.getMessage().toLowerCase(Locale.ROOT);
        String eventType = log.getEventType() == null ? "" : log.getEventType().toLowerCase(Locale.ROOT);
        return eventType.contains("database") || eventType.contains("connection_pool")
                || message.contains("connection pool") || message.contains("connection timeout")
                || message.contains("too many connections") || message.contains("pool exhausted");
    }
}
