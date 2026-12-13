package com.opspilot.api;

import com.opspilot.agent.ToolRegistry;
import com.opspilot.api.dto.AgentDtos;
import com.opspilot.security.CurrentUser;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/agent/tools")
@Tag(name = "Agent tools")
public class AgentToolController {

    private final ToolRegistry toolRegistry;
    private final CurrentUser currentUser;

    public AgentToolController(ToolRegistry toolRegistry, CurrentUser currentUser) {
        this.toolRegistry = toolRegistry;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<AgentDtos.ToolDescriptor> list() {
        return toolRegistry.descriptors();
    }

    @PostMapping("/{key}/execute")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public AgentDtos.ToolExecutionResponse execute(
            @PathVariable String key,
            @RequestBody(required = false) AgentDtos.ToolExecutionRequest request,
            HttpServletRequest httpRequest) {
        return toolRegistry.execute(
                key,
                request == null ? null : request.arguments(),
                currentUser.require(),
                WebRequests.clientIp(httpRequest));
    }
}
