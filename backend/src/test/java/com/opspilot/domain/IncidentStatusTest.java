package com.opspilot.domain;

import com.opspilot.domain.enums.IncidentStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentStatusTest {

    @Test
    void openIncidentCanMoveForward() {
        assertThat(IncidentStatus.OPEN.canTransitionTo(IncidentStatus.INVESTIGATING)).isTrue();
        assertThat(IncidentStatus.OPEN.canTransitionTo(IncidentStatus.MITIGATING)).isTrue();
        assertThat(IncidentStatus.OPEN.canTransitionTo(IncidentStatus.RESOLVED)).isTrue();
    }

    @Test
    void invalidTransitionsAreRejected() {
        assertThat(IncidentStatus.INVESTIGATING.canTransitionTo(IncidentStatus.OPEN)).isFalse();
        assertThat(IncidentStatus.MITIGATING.canTransitionTo(IncidentStatus.OPEN)).isFalse();
        assertThat(IncidentStatus.RESOLVED.canTransitionTo(IncidentStatus.OPEN)).isFalse();
        assertThat(IncidentStatus.RESOLVED.canTransitionTo(IncidentStatus.MITIGATING)).isFalse();
    }

    @Test
    void resolvedIncidentIsTerminal() {
        assertThat(IncidentStatus.RESOLVED.allowedTransitions()).isEmpty();
    }
}
