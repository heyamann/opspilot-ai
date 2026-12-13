package com.opspilot.investigation;

import java.util.List;

public record RuleFinding(
        String ruleKey,
        String title,
        String explanation,
        int score,
        List<EvidenceDraft> evidence,
        List<String> recommendedActionKeys) {
}
