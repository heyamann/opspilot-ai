package com.opspilot.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Validates the real Flyway chain against a real PostgreSQL server - never H2.
 *
 * <p>Enabled only when {@code OPSPILOT_POSTGRES_IT=true} so the normal unit run
 * stays hermetic. Configuration:</p>
 * <pre>
 * OPSPILOT_POSTGRES_IT=true
 * OPSPILOT_POSTGRES_IT_URL=jdbc:postgresql://localhost:5432/opspilot      (optional)
 * OPSPILOT_POSTGRES_IT_USER=opspilot                                     (optional)
 * OPSPILOT_POSTGRES_IT_PASSWORD=opspilot                                 (optional)
 * </pre>
 *
 * <p>Each scenario runs in its own PostgreSQL schema so a single server is enough
 * and no database creation privilege is required.</p>
 */
@EnabledIfEnvironmentVariable(named = "OPSPILOT_POSTGRES_IT", matches = "true")
class PostgresMigrationTest {

    private static final String BASE_URL = env(
            "OPSPILOT_POSTGRES_IT_URL", "jdbc:postgresql://localhost:5432/opspilot");
    private static final String USER = env("OPSPILOT_POSTGRES_IT_USER", "opspilot");
    private static final String PASSWORD = env("OPSPILOT_POSTGRES_IT_PASSWORD", "opspilot");

    private static final List<String> EXPECTED_TABLES = List.of(
            "organizations",
            "organization_members",
            "organization_invitations",
            "users",
            "services",
            "service_dependencies",
            "ingestion_credentials",
            "incidents",
            "incident_comments",
            "incident_events",
            "telemetry_events",
            "metric_samples",
            "application_logs",
            "investigations",
            "investigation_evidence",
            "investigation_recommendations",
            "approval_requests",
            "action_executions",
            "audit_logs");

    @Test
    void completeChainWithDemoSeedAppliesInOrderAndIsIdempotent() throws Exception {
        String schema = "it_seed";
        resetSchema(schema);

        Flyway flyway = flyway(schema, "classpath:db/migration", "classpath:db/demo");
        int applied = flyway.migrate().migrationsExecuted;
        assertThat(applied).isEqualTo(6);

        List<String> versions = appliedVersions(flyway);
        // Flyway applies the demo seed (V2) before V3, exactly like production code.
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6");

        assertThat(tableNames(schema))
                .contains("flyway_schema_history")
                .containsAll(EXPECTED_TABLES);

        assertThat(queryLong(schema, "SELECT count(*) FROM users")).isEqualTo(4);
        assertThat(queryLong(schema, "SELECT count(*) FROM services")).isEqualTo(5);
        assertThat(queryLong(schema, "SELECT count(*) FROM incidents")).isEqualTo(6);
        assertThat(queryLong(schema, "SELECT count(*) FROM organizations")).isEqualTo(1);
        assertThat(queryLong(schema,
                "SELECT count(*) FROM organizations WHERE slug = 'opspilot-demo'")).isEqualTo(1);

        // V6 seeds a bounded, clearly flagged demo metric window for the five demo
        // services and demo incident timeline/history rows.
        assertThat(queryLong(schema,
                "SELECT count(DISTINCT service_id) FROM metric_samples")).isEqualTo(5);
        assertThat(queryLong(schema, "SELECT count(*) FROM metric_samples")).isGreaterThan(1000);
        assertThat(queryLong(schema,
                "SELECT count(*) FROM metric_samples WHERE synthetic = FALSE")).isZero();
        assertThat(queryLong(schema, "SELECT count(*) FROM incident_events")).isPositive();
        assertThat(queryLong(schema,
                "SELECT count(*) FROM audit_logs WHERE entity_type = 'INCIDENT'")).isPositive();
        assertThat(queryLong(schema, "SELECT count(*) FROM organization_invitations")).isZero();

        // V3 tightened these columns; the demo seed must have been backfilled first.
        assertThat(columnIsNullable(schema, "services", "organization_id")).isFalse();
        assertThat(columnIsNullable(schema, "incidents", "organization_id")).isFalse();
        assertThat(columnIsNullable(schema, "application_logs", "organization_id")).isFalse();

        assertThat(constraintNames(schema))
                .contains("uk_action_executions_approval", "uk_services_organization_name", "ck_incidents_source");

        // A second Flyway run must be a no-op (clean, versioned chain).
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(queryLong(schema, "SELECT count(*) FROM users")).isEqualTo(4);
    }

    @Test
    void migrationOnlyChainWithoutSeedCreatesEmptyProductionSchema() throws Exception {
        String schema = "it_migration";
        resetSchema(schema);

        Flyway flyway = flyway(schema, "classpath:db/migration");
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(5);
        assertThat(appliedVersions(flyway)).containsExactly("1", "3", "4", "5", "6");
        // V6 only touches the demo organization; a production schema stays empty.
        assertThat(queryLong(schema, "SELECT count(*) FROM metric_samples")).isZero();
        assertThat(queryLong(schema, "SELECT count(*) FROM incident_events")).isZero();

        assertThat(tableNames(schema)).containsAll(EXPECTED_TABLES);
        assertThat(queryLong(schema, "SELECT count(*) FROM users")).isZero();
        assertThat(queryLong(schema, "SELECT count(*) FROM incidents")).isZero();
        // V3 created a backfill placeholder; V4 must remove it when nothing uses it,
        // otherwise a production database would contain demonstration data.
        assertThat(queryLong(schema, "SELECT count(*) FROM organizations")).isZero();
        assertThat(queryLong(schema,
                "SELECT count(*) FROM organizations WHERE slug = 'opspilot-demo'")).isZero();

        assertThat(constraintNames(schema)).contains("uk_action_executions_approval");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private Flyway flyway(String schema, String... locations) {
        return Flyway.configure()
                .dataSource(BASE_URL + (BASE_URL.contains("?") ? "&" : "?") + "currentSchema=" + schema,
                        USER, PASSWORD)
                .schemas(schema)
                .defaultSchema(schema)
                .locations(locations)
                .cleanDisabled(false)
                .load();
    }

    private void resetSchema(String schema) throws SQLException {
        try (Connection connection = DriverManager.getConnection(BASE_URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            statement.execute("CREATE SCHEMA " + schema);
        }
    }

    private List<String> appliedVersions(Flyway flyway) {
        List<String> versions = new ArrayList<>();
        for (MigrationInfo info : flyway.info().applied()) {
            versions.add(info.getVersion().getVersion());
        }
        return versions;
    }

    private List<String> tableNames(String schema) throws SQLException {
        return queryStrings(schema,
                "SELECT table_name FROM information_schema.tables WHERE table_schema = '" + schema + "'");
    }

    private List<String> constraintNames(String schema) throws SQLException {
        return queryStrings(schema,
                "SELECT constraint_name FROM information_schema.table_constraints WHERE constraint_schema = '"
                        + schema + "'");
    }

    private boolean columnIsNullable(String schema, String table, String column) throws SQLException {
        try (Connection connection = connection(schema);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT is_nullable FROM information_schema.columns WHERE table_schema = '" + schema
                             + "' AND table_name = '" + table + "' AND column_name = '" + column + "'")) {
            assertThat(result.next()).as("column %s.%s exists", table, column).isTrue();
            return "YES".equalsIgnoreCase(result.getString(1));
        }
    }

    private long queryLong(String schema, String sql) throws SQLException {
        try (Connection connection = connection(schema);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }

    private List<String> queryStrings(String schema, String sql) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Connection connection = connection(schema);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                values.add(result.getString(1));
            }
        }
        return values;
    }

    private Connection connection(String schema) throws SQLException {
        return DriverManager.getConnection(
                BASE_URL + (BASE_URL.contains("?") ? "&" : "?") + "currentSchema=" + schema,
                USER, PASSWORD);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

}
