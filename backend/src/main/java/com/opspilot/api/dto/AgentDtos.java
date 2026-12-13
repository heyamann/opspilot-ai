package com.opspilot.api.dto;

import com.opspilot.domain.enums.Role;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AgentDtos {

    private AgentDtos() {
    }

    public record ToolDescriptor(
            String key,
            String name,
            String description,
            List<Role> allowedRoles,
            Map<String, Object> inputSchema,
            boolean simulation) {
    }

    public record ToolExecutionRequest(Map<String, Object> arguments) {
    }

    public record ToolExecutionResponse(
            String toolKey,
            Instant executedAt,
            long durationMs,
            Map<String, Object> output) {
    }
}
