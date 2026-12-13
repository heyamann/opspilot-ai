package com.opspilot.investigation;

public interface InvestigationEngine {

    String key();

    InvestigationResult investigate(InvestigationContext context);
}
