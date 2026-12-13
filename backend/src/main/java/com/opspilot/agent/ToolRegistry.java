package com.opspilot.agent;

import com.opspilot.api.dto.AgentDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.security.SecurityUser;
import com.opspilot.service.AuditService;
import com.opspilot.telemetry.Telemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final Map<String, AgentTool> tools = new LinkedHashMap<>();
    private final AuditService auditService;
    private final Telemetry telemetry;

    public ToolRegistry(List<AgentTool> agentTools, AuditService auditService, Telemetry telemetry) {
        agentTools.forEach(tool -> tools.put(tool.key(), tool));
        this.auditService = auditService;
        this.telemetry = telemetry;
    }

    public List<AgentDtos.ToolDescriptor> descriptors() {
        return tools.values().stream()
                .map(tool -> new AgentDtos.ToolDescriptor(
                        tool.key(),
                        tool.name(),
                        tool.description(),
                        List.copyOf(tool.allowedRoles()),
                        tool.inputSchema(),
                        tool.simulation()))
                .toList();
    }

    public AgentDtos.ToolExecutionResponse execute(
            String toolKey,
            Map<String, Object> rawArguments,
            SecurityUser actor,
            String ipAddress) {

        AgentTool tool = tools.get(toolKey);
        if (tool == null) {
            throw ApiException.notFound("UNKNOWN_TOOL", "Tool '" + toolKey + "' is not registered");
        }

        if (!tool.allowedRoles().contains(actor.role())) {
            auditService.record(actor.id(), actor.email(), "TOOL_CALL_DENIED", "TOOL", toolKey,
                    AuditOutcome.DENIED, "Role " + actor.role() + " may not call this tool", ipAddress);
            throw ApiException.forbidden("TOOL_FORBIDDEN", "Your role is not authorized to call this tool");
        }

        Map<String, Object> arguments = validateArguments(tool, rawArguments);
        Instant executedAt = Instant.now();
        long startedNanos = System.nanoTime();
        try {
            Map<String, Object> output = tool.execute(arguments, actor);
            long durationMs = Math.max(1, (System.nanoTime() - startedNanos) / 1_000_000);
            telemetry.recordToolExecution(toolKey, durationMs);

            auditService.record(actor.id(), actor.email(), "TOOL_EXECUTED", "TOOL", toolKey,
                    AuditOutcome.SUCCESS, summariseArguments(arguments) + " in " + durationMs + " ms", ipAddress);

            return new AgentDtos.ToolExecutionResponse(toolKey, executedAt, durationMs, output);
        } catch (ApiException exception) {
            auditService.record(actor.id(), actor.email(), "TOOL_EXECUTION_FAILED", "TOOL", toolKey,
                    AuditOutcome.FAILURE, exception.getCode() + ": " + exception.getMessage(), ipAddress);
            throw exception;
        } catch (RuntimeException exception) {
            log.error("Tool {} failed", toolKey, exception);
            auditService.record(actor.id(), actor.email(), "TOOL_EXECUTION_FAILED", "TOOL", toolKey,
                    AuditOutcome.FAILURE, "Unexpected tool failure", ipAddress);
            throw ApiException.badRequest("TOOL_EXECUTION_FAILED", "The tool could not complete the request");
        }
    }

    private Map<String, Object> validateArguments(AgentTool tool, Map<String, Object> rawArguments) {
        Map<String, Object> arguments = rawArguments == null ? Map.of() : rawArguments;
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> properties = asMap(schema.get("properties"));
        List<String> required = asStringList(schema.get("required"));

        List<String> missing = new ArrayList<>();
        for (String field : required) {
            Object value = arguments.get(field);
            if (value == null || (value instanceof String text && text.isBlank())) {
                missing.add(field);
            }
        }
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("TOOL_ARGUMENT_MISSING",
                    "Missing required argument(s): " + String.join(", ", missing));
        }

        Map<String, Object> validated = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : arguments.entrySet()) {
            if (!properties.containsKey(entry.getKey())) {
                throw ApiException.badRequest("TOOL_ARGUMENT_UNKNOWN",
                        "Unknown argument '" + entry.getKey() + "' for tool " + tool.key());
            }
            Map<String, Object> property = asMap(properties.get(entry.getKey()));
            validated.put(entry.getKey(), coerce(tool.key(), entry.getKey(), property, entry.getValue()));
        }
        return validated;
    }

    private Object coerce(String toolKey, String field, Map<String, Object> property, Object value) {
        String type = String.valueOf(property.getOrDefault("type", "string"));
        if ("integer".equals(type)) {
            Integer number;
            if (value instanceof Number numeric) {
                number = numeric.intValue();
            } else if (value instanceof String text) {
                try {
                    number = Integer.parseInt(text.trim());
                } catch (NumberFormatException exception) {
                    throw ApiException.badRequest("TOOL_ARGUMENT_INVALID",
                            "Argument '" + field + "' of " + toolKey + " must be an integer");
                }
            } else {
                throw ApiException.badRequest("TOOL_ARGUMENT_INVALID",
                        "Argument '" + field + "' of " + toolKey + " must be an integer");
            }
            Object minimum = property.get("minimum");
            Object maximum = property.get("maximum");
            if (minimum instanceof Number min && number < min.intValue()) {
                throw ApiException.badRequest("TOOL_ARGUMENT_INVALID",
                        "Argument '" + field + "' must be at least " + min.intValue());
            }
            if (maximum instanceof Number max && number > max.intValue()) {
                throw ApiException.badRequest("TOOL_ARGUMENT_INVALID",
                        "Argument '" + field + "' must be at most " + max.intValue());
            }
            return number;
        }
        if (value == null) {
            throw ApiException.badRequest("TOOL_ARGUMENT_INVALID", "Argument '" + field + "' must not be null");
        }
        return String.valueOf(value);
    }

    private String summariseArguments(Map<String, Object> arguments) {
        if (arguments.isEmpty()) {
            return "No arguments";
        }
        return arguments.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .reduce((left, right) -> left + ", " + right)
                .orElse("");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private List<String> asStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
