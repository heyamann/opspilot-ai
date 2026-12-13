package com.opspilot.investigation;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Deterministic investigation engine. Every evaluation is derived from persisted
 * log events, declared dependencies and incident history. No randomness and no
 * external model calls are involved, so identical inputs always produce identical
 * findings and the results can be unit tested.
 */
@Component
public class RuleBasedInvestigationEngine implements InvestigationEngine {

    public static final String ENGINE_KEY = "RULE_BASED_V1";

    private final List<DiagnosticRule> rules;

    public RuleBasedInvestigationEngine(List<DiagnosticRule> rules) {
        this.rules = List.copyOf(rules);
    }

    @Override
    public String key() {
        return ENGINE_KEY;
    }

    @Override
    public InvestigationResult investigate(InvestigationContext context) {
        List<RuleFinding> findings = rules.stream()
                .map(rule -> rule.evaluate(context))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparingInt(RuleFinding::score).reversed()
                        .thenComparing(RuleFinding::ruleKey))
                .toList();

        if (findings.isEmpty()) {
            return new InvestigationResult(
                    String.format(
                            "No diagnostic rule matched the %d log events and %d historical incidents reviewed for %s. "
                                    + "The available evidence is insufficient to propose a root cause, so no remediation is recommended. "
                                    + "Collect more evidence or widen the investigation window.",
                            context.logs().size(),
                            context.historicalIncidents().size(),
                            context.service().getName()),
                    15,
                    List.of());
        }

        RuleFinding primary = findings.get(0);
        int supportingBonus = Math.min(15, (findings.size() - 1) * 5);
        int confidence = LogSignals.clamp(primary.score() + supportingBonus, 25, 95);

        String summary = String.format(
                "Primary hypothesis: %s (rule score %d). %d diagnostic rule%s matched across %d log events and %d historical incidents for %s. "
                        + "Confidence %d is computed as the primary rule score plus a supporting-rule bonus (max 15). "
                        + "Every conclusion below cites the evidence used; review it before requesting remediation.",
                primary.title(),
                primary.score(),
                findings.size(),
                findings.size() == 1 ? "" : "s",
                context.logs().size(),
                context.historicalIncidents().size(),
                context.service().getName(),
                confidence);

        return new InvestigationResult(summary, confidence, findings);
    }
}
