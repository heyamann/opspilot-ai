package com.opspilot.domain.enums;

import java.util.EnumSet;
import java.util.Set;

public enum IncidentStatus {
    OPEN,
    INVESTIGATING,
    MITIGATING,
    RESOLVED;

    public Set<IncidentStatus> allowedTransitions() {
        return switch (this) {
            case OPEN -> EnumSet.of(INVESTIGATING, MITIGATING, RESOLVED);
            case INVESTIGATING -> EnumSet.of(MITIGATING, RESOLVED);
            case MITIGATING -> EnumSet.of(INVESTIGATING, RESOLVED);
            case RESOLVED -> EnumSet.noneOf(IncidentStatus.class);
        };
    }

    public boolean canTransitionTo(IncidentStatus target) {
        return allowedTransitions().contains(target);
    }
}
