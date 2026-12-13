package com.opspilot.agent;

import com.opspilot.domain.enums.Role;
import com.opspilot.security.SecurityUser;

import java.util.Map;
import java.util.Set;

public interface AgentTool {

    String key();

    String name();

    String description();

    Set<Role> allowedRoles();

    Map<String, Object> inputSchema();

    boolean simulation();

    Map<String, Object> execute(Map<String, Object> arguments, SecurityUser actor);
}
