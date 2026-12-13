package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.api.dto.LogDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.domain.enums.Role;
import com.opspilot.service.LogService;
import com.opspilot.security.SecurityUser;
import com.opspilot.util.PageRequests;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class SearchApplicationLogsTool implements AgentTool {

    private final LogService logService;

    public SearchApplicationLogsTool(LogService logService) {
        this.logService = logService;
    }

    @Override
    public String key() {
        return "search_application_logs";
    }

    @Override
    public String name() {
        return "Search application logs";
    }

    @Override
    public String description() {
        return "Searches stored application logs for one service with optional keyword and severity filters.";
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
                        "serviceId", Map.of("type", "integer", "minimum", 1, "description", "Service identifier"),
                        "query", Map.of("type", "string", "description", "Keyword matched against message, event type, request id or error code"),
                        "severity", Map.of("type", "string", "description", "One of DEBUG, INFO, WARN, ERROR, FATAL"),
                        "limit", Map.of("type", "integer", "minimum", 1, "maximum", 25, "description", "Maximum entries to return")));
    }

    @Override
    public boolean simulation() {
        return true;
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> arguments, SecurityUser actor) {
        Long serviceId = (long) ToolArguments.requiredInt(arguments, "serviceId");
        String query = ToolArguments.optionalString(arguments, "query");
        int limit = ToolArguments.optionalInt(arguments, "limit", 10, 1, 25);

        LogSeverity severity = null;
        String severityText = ToolArguments.optionalString(arguments, "severity");
        if (severityText != null) {
            try {
                severity = LogSeverity.valueOf(severityText.toUpperCase());
            } catch (IllegalArgumentException exception) {
                throw com.opspilot.api.error.ApiException.badRequest("TOOL_ARGUMENT_INVALID",
                        "severity must be one of DEBUG, INFO, WARN, ERROR, FATAL");
            }
        }

        PageResponse<LogDtos.LogEntry> page = logService.search(
                query, serviceId, null, severity, null, null, null, null, null,
                PageRequests.of(0, limit, "occurredAt,desc", Set.of("occurredAt"), "occurredAt"));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("serviceId", serviceId);
        output.put("query", query);
        output.put("severity", severity);
        output.put("matched", page.totalElements());
        output.put("entries", page.content().stream().map(entry -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", entry.id());
            item.put("occurredAt", entry.occurredAt());
            item.put("severity", entry.severity());
            item.put("eventType", entry.eventType());
            item.put("message", entry.message());
            item.put("httpStatus", entry.httpStatus());
            item.put("latencyMs", entry.latencyMs());
            item.put("requestId", entry.requestId());
            return item;
        }).toList());
        output.put("simulation", true);
        return output;
    }
}
