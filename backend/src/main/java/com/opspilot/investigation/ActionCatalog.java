package com.opspilot.investigation;

import com.opspilot.api.error.ApiException;
import com.opspilot.domain.enums.RiskLevel;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The single allowlist of operational actions that the platform can recommend,
 * approve and execute. Anything not present here is rejected before execution.
 */
@Component
public class ActionCatalog {

    public static final String RESTART_SERVICE = "RESTART_SERVICE";
    public static final String SCALE_CONNECTION_POOL = "SCALE_CONNECTION_POOL";
    public static final String ENABLE_CIRCUIT_BREAKER = "ENABLE_CIRCUIT_BREAKER";
    public static final String ROLLBACK_DEPLOYMENT = "ROLLBACK_DEPLOYMENT";
    public static final String ROTATE_CREDENTIALS = "ROTATE_CREDENTIALS";
    public static final String DRAIN_TRAFFIC = "DRAIN_TRAFFIC";
    public static final String INCREASE_MEMORY_LIMIT = "INCREASE_MEMORY_LIMIT";
    public static final String RUN_CONNECTION_DIAGNOSTICS = "RUN_CONNECTION_DIAGNOSTICS";
    public static final String RUN_DEPENDENCY_HEALTHCHECK = "RUN_DEPENDENCY_HEALTHCHECK";
    public static final String APPLY_RATE_LIMIT = "APPLY_RATE_LIMIT";
    public static final String SCALE_SERVICE = "SCALE_SERVICE";

    private final Map<String, RemediationAction> actions = new LinkedHashMap<>();

    public ActionCatalog() {
        register(new RemediationAction(
                RESTART_SERVICE, "Rolling restart of the affected service", RiskLevel.MEDIUM,
                "Recycles application processes one instance at a time and reinitialises outbound connection pools.",
                "Simulated rolling restart completed with zero failed health probes."));
        register(new RemediationAction(
                SCALE_CONNECTION_POOL, "Increase database connection pool size", RiskLevel.MEDIUM,
                "Raises the maximum pool size and rebalances idle connections for the affected service.",
                "Simulated pool limit raised from 20 to 40 connections and validated with a canary query."));
        register(new RemediationAction(
                ENABLE_CIRCUIT_BREAKER, "Enable circuit breaker on upstream calls", RiskLevel.LOW,
                "Stops cascading failures by short-circuiting calls to an unhealthy dependency.",
                "Simulated circuit breaker enabled with a 30 second half-open probe."));
        register(new RemediationAction(
                ROLLBACK_DEPLOYMENT, "Roll back the latest deployment", RiskLevel.HIGH,
                "Restores the previous release. This is a high risk action and requires administrator approval.",
                "Simulated rollback to the previous release completed and error rate returned to baseline."));
        register(new RemediationAction(
                ROTATE_CREDENTIALS, "Rotate service credentials", RiskLevel.HIGH,
                "Issues new credentials for the service and revokes the previous set.",
                "Simulated credential rotation completed; old credential revoked."));
        register(new RemediationAction(
                DRAIN_TRAFFIC, "Drain traffic from affected instances", RiskLevel.HIGH,
                "Removes instances from the load balancer so operators can investigate safely.",
                "Simulated traffic drain completed; instances removed from the pool."));
        register(new RemediationAction(
                INCREASE_MEMORY_LIMIT, "Increase container memory limit", RiskLevel.MEDIUM,
                "Raises the memory limit and restarts the workload with the new resource profile.",
                "Simulated memory limit increased from 1Gi to 2Gi and workload rescheduled."));
        register(new RemediationAction(
                RUN_CONNECTION_DIAGNOSTICS, "Run database connection diagnostics", RiskLevel.LOW,
                "Executes read-only pool diagnostics and collects saturation metrics.",
                "Simulated diagnostics completed: pool utilisation and wait times captured."));
        register(new RemediationAction(
                RUN_DEPENDENCY_HEALTHCHECK, "Run dependency health check", RiskLevel.LOW,
                "Probes each declared dependency and reports reachability and latency.",
                "Simulated dependency probe completed for all declared edges."));
        register(new RemediationAction(
                APPLY_RATE_LIMIT, "Apply stricter authentication rate limit", RiskLevel.LOW,
                "Lowers the authentication request budget to slow credential stuffing attempts.",
                "Simulated rate limit tightened to 20 attempts per minute per client."));
        register(new RemediationAction(
                SCALE_SERVICE, "Add service replicas", RiskLevel.MEDIUM,
                "Horizontally scales the service to absorb elevated latency or load.",
                "Simulated scale out from 3 to 6 replicas completed."));
    }

    public Optional<RemediationAction> find(String actionKey) {
        return Optional.ofNullable(actions.get(actionKey));
    }

    public RemediationAction require(String actionKey) {
        return find(actionKey).orElseThrow(() -> ApiException.badRequest(
                "UNKNOWN_ACTION", "Action '" + actionKey + "' is not in the allowlisted action catalog"));
    }

    public boolean contains(String actionKey) {
        return actions.containsKey(actionKey);
    }

    public List<RemediationAction> all() {
        return List.copyOf(actions.values());
    }

    private void register(RemediationAction action) {
        actions.put(action.key(), action);
    }

    public record RemediationAction(
            String key,
            String label,
            RiskLevel riskLevel,
            String description,
            String simulatedEffect) {
    }
}
