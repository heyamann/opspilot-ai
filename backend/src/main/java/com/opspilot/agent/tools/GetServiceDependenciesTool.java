package com.opspilot.agent.tools;

import com.opspilot.agent.AgentTool;
import com.opspilot.agent.ToolArguments;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ServiceDependency;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.ServiceDependencyRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.security.SecurityUser;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class GetServiceDependenciesTool implements AgentTool {

    private final ServiceRepository serviceRepository;
    private final ServiceDependencyRepository dependencyRepository;

    public GetServiceDependenciesTool(ServiceRepository serviceRepository, ServiceDependencyRepository dependencyRepository) {
        this.serviceRepository = serviceRepository;
        this.dependencyRepository = dependencyRepository;
    }

    @Override
    public String key() {
        return "get_service_dependencies";
    }

    @Override
    public String name() {
        return "Get service dependencies";
    }

    @Override
    public String description() {
        return "Lists declared dependencies and their simulated health for one service.";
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
        if (!serviceRepository.existsById(serviceId)) {
            throw ApiException.notFound("SERVICE_NOT_FOUND", "Service " + serviceId + " was not found");
        }
        List<ServiceDependency> dependencies =
                dependencyRepository.findByService_IdOrderByDependsOnService_NameAsc(serviceId);

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("serviceId", serviceId);
        output.put("count", dependencies.size());
        output.put("dependencies", dependencies.stream().map(dependency -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("serviceId", dependency.getDependsOnService().getId());
            item.put("name", dependency.getDependsOnService().getName());
            item.put("type", dependency.getDependencyType());
            item.put("healthStatus", dependency.getDependsOnService().getHealthStatus());
            return item;
        }).toList());
        output.put("simulation", true);
        return output;
    }
}
