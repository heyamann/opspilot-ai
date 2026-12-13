package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.domain.Incident;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.security.SecurityUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class GetRecentIncidentsTool implements AgentTool {

    private final IncidentRepository incidentRepository;

    public GetRecentIncidentsTool(IncidentRepository incidentRepository) {
        this.incidentRepository = incidentRepository;
    }

    @Override
    public String key() {
        return "get_recent_incidents";
    }

    @Override
    public String name() {
        return "Get recent incidents";
    }

    @Override
    public String description() {
        return "Returns recent incidents, optionally scoped to one service, for correlation during an investigation.";
    }

    @Override
    public Set<Role> allowedRoles() {
        return EnumSet.of(Role.ADMIN, Role.ENGINEER, Role.VIEWER);
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "required", List.of(),
                "properties", Map.of(
                        "serviceId", Map.of("type", "integer", "minimum", 1, "description", "Optional service identifier"),
                        "days", Map.of("type", "integer", "minimum", 1, "maximum", 90, "description", "Look-back window in days"),
                        "limit", Map.of("type", "integer", "minimum", 1, "maximum", 20, "description", "Maximum incidents to return")));
    }

    @Override
    public boolean simulation() {
        return true;
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> arguments, SecurityUser actor) {
        Integer serviceId = ToolArguments.optionalInt(arguments, "serviceId");
        int days = ToolArguments.optionalInt(arguments, "days", 14, 1, 90);
        int limit = ToolArguments.optionalInt(arguments, "limit", 5, 1, 20);
        Instant since = Instant.now().minus(days, ChronoUnit.DAYS);

        List<Incident> incidents = serviceId == null
                ? incidentRepository.findByCreatedAtAfterOrderByCreatedAtDesc(since, PageRequest.of(0, limit))
                : incidentRepository.findByService_IdAndCreatedAtAfterOrderByCreatedAtDesc(
                serviceId.longValue(), since, PageRequest.of(0, limit));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("windowDays", days);
        output.put("count", incidents.size());
        output.put("incidents", incidents.stream().map(incident -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("reference", incident.getReference());
            item.put("title", incident.getTitle());
            item.put("severity", incident.getSeverity());
            item.put("status", incident.getStatus());
            item.put("service", incident.getService().getName());
            item.put("createdAt", incident.getCreatedAt());
            item.put("resolvedAt", incident.getResolvedAt());
            return item;
        }).toList());
        output.put("simulation", true);
        return output;
    }
}
