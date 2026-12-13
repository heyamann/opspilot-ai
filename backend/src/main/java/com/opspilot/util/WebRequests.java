package com.opspilot.util;

import jakarta.servlet.http.HttpServletRequest;

public final class WebRequests {

    private WebRequests() {
    }

    /**
     * Returns the effective client address. Spring's forwarded-headers strategy
     * resolves X-Forwarded-For only when the deployment platform is configured as a
     * trusted proxy, which keeps this value usable in audit records behind Render.
     */
    public static String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
