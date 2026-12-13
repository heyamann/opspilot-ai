package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.security.SecurityUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class RunConnectionDiagnosticsTool implements AgentTool {

    private final ServiceRepository serviceRepository;
    private final ApplicationLogRepository logRepository;

    public RunConnectionDiagnosticsTool(ServiceRepository serviceRepository, ApplicationLogRepository logRepository) {
        this.serviceRepository = serviceRepository;
        this.logRepository = logRepository;
    }

    @Override
    public String key() {
        return "run_connection_diagnostics";
    }

    @Override
    public String name() {
        return "Run connection diagnostics";
    }

    @Override
    public String description() {
        return "Runs read-only simulated connectivity checks for a service and reports per-check results.";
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

        Instant since = Instant.now().minus(1, ChronoUnit.HOURS);
        List<ApplicationLog> logs = logRepository.findByService_IdAndOccurredAtAfterOrderByOccurredAtDesc(
                serviceId, since, PageRequest.of(0, 200));
        long failures = logs.stream().filter(this::looksLikeDatabaseFailure).count();

        List<Map<String, Object>> checks = new ArrayList<>();
        checks.add(check("dns_resolution", true, "Service discovery name resolved in the simulated environment."));
        checks.add(check("tcp_connect",
                service.getHealthStatus() != HealthStatus.DOWN,
                service.getHealthStatus() == HealthStatus.DOWN
                        ? "Service is reported DOWN; simulated TCP connect failed."
                        : "Simulated TCP handshake completed within 40 ms."));
        checks.add(check("pool_acquire", failures < 5,
                failures + " database failure signals observed in the last hour; simulated acquisition "
                        + (failures < 5 ? "succeeded." : "timed out.")));
        checks.add(check("read_only_query", failures < 10,
                failures < 10
                        ? "Simulated SELECT 1 completed successfully."
                        : "Simulated SELECT 1 timed out under pool pressure."));

        boolean allPassed = checks.stream().allMatch(item -> Boolean.TRUE.equals(item.get("passed")));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("service", service.getName());
        output.put("overall", allPassed ? "PASSED" : "ATTENTION_REQUIRED");
        output.put("checks", checks);
        output.put("simulation", true);
        output.put("note", "Diagnostics are simulated deterministically from the service health status and stored log signals.");
        return output;
    }

    private Map<String, Object> check(String name, boolean passed, String detail) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("check", name);
        item.put("passed", passed);
        item.put("detail", detail);
        return item;
    }

    private boolean looksLikeDatabaseFailure(ApplicationLog log) {
        String message = log.getMessage() == null ? "" : log.getMessage().toLowerCase(Locale.ROOT);
        return message.contains("connection pool") || message.contains("connection timeout")
                || message.contains("too many connections") || message.contains("pool exhausted");
    }
}
