package com.opspilot.investigation;

import java.util.List;

public record InvestigationResult(
        String summary,
        int confidence,
        List<RuleFinding> findings) {
}
