package com.opspilot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Applies the idempotent audit-organization repair once after startup. The repair
 * only fills NULL organization ids from trusted entity relationships, so it is safe
 * on every boot and can be disabled with {@code opspilot.audit.backfill-on-startup=false}.
 */
@Component
public class AuditOrganizationBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AuditOrganizationBackfillRunner.class);

    private final AuditOrganizationBackfillService backfillService;
    private final boolean enabled;

    public AuditOrganizationBackfillRunner(
            AuditOrganizationBackfillService backfillService,
            @Value("${opspilot.audit.backfill-on-startup:true}") boolean enabled) {
        this.backfillService = backfillService;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("Audit organization backfill is disabled (opspilot.audit.backfill-on-startup=false)");
            return;
        }
        try {
            AuditOrganizationBackfillService.BackfillResult result = backfillService.backfill();
            log.info("Audit organization backfill complete: {} corrected, {} unresolved",
                    result.corrected(), result.unresolved());
        } catch (RuntimeException exception) {
            // A repair failure must not prevent the application from starting.
            log.error("Audit organization backfill failed; audit rows were not changed", exception);
        }
    }
}
