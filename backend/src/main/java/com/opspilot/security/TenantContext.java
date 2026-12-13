package com.opspilot.security;

import com.opspilot.api.error.ApiException;
import org.springframework.stereotype.Component;

/**
 * Resolves the organization of the authenticated request. Organization ids are
 * always taken from the authenticated principal - never from a request parameter -
 * so a caller cannot read or write another tenant's data by changing an id.
 */
@Component
public class TenantContext {

    private final CurrentUser currentUser;

    public TenantContext(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    public Long requireOrganizationId() {
        SecurityUser principal = currentUser.require();
        if (principal.organizationId() == null) {
            throw ApiException.forbidden("ORGANIZATION_REQUIRED",
                    "This account is not associated with an organization");
        }
        return principal.organizationId();
    }

    public Long optionalOrganizationId() {
        try {
            SecurityUser principal = currentUser.require();
            return principal.organizationId();
        } catch (ApiException exception) {
            return null;
        }
    }
}
