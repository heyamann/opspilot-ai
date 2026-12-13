package com.opspilot.investigation;

import com.opspilot.domain.enums.EvidenceType;

public record EvidenceDraft(
        EvidenceType type,
        String source,
        String description,
        int weight,
        String referenceId) {
}
