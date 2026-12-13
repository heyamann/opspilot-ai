package com.opspilot.investigation;

import java.util.Optional;

public interface DiagnosticRule {

    String key();

    String title();

    String explanation();

    Optional<RuleFinding> evaluate(InvestigationContext context);
}
