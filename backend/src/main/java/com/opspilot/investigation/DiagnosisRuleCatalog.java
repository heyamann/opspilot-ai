package com.opspilot.investigation;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class DiagnosisRuleCatalog {

    private final Map<String, DiagnosticRule> rules = new LinkedHashMap<>();

    public DiagnosisRuleCatalog(List<DiagnosticRule> ruleList) {
        ruleList.forEach(rule -> rules.put(rule.key(), rule));
    }

    public Optional<DiagnosticRule> find(String ruleKey) {
        return Optional.ofNullable(rules.get(ruleKey));
    }
}
