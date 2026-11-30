package com.truedue.lms.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Assumptions;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Full-lifecycle integration test running against local PostgreSQL 16 in an isolated throwaway schema
 * when local PostgreSQL is reachable without Docker.
 */
class LocalPostgresFullLendingFlowTest extends AbstractFullLendingFlowIntegrationTest {

    private static final String BASE_URL = System.getProperty(
            "truedue.it.pg.base-url",
            "jdbc:postgresql://localhost:5432/truedue"
    );
    private static final String PG_USER = System.getProperty("truedue.it.pg.user", "truedue_app");
    private static final String PG_PASS = System.getProperty("truedue.it.pg.password", "change_me_local_only");
    private static final String TEST_SCHEMA =
            "it_flow_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private static boolean schemaCreated = false;

    @BeforeAll
    static void assumeLocalPostgresAvailable() {
        try (Connection conn = DriverManager.getConnection(BASE_URL, PG_USER, PG_PASS);
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + TEST_SCHEMA);
            schemaCreated = true;
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "Local PostgreSQL unavailable in current test environment: " + ex.getMessage());
        }
    }

    @AfterAll
    static void cleanupSchema() {
        if (!schemaCreated) {
            return;
        }
        try (Connection conn = DriverManager.getConnection(BASE_URL, PG_USER, PG_PASS);
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP SCHEMA IF EXISTS " + TEST_SCHEMA + " CASCADE");
        } catch (Exception ignored) {
        }
    }

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> BASE_URL + "?currentSchema=" + TEST_SCHEMA);
        registry.add("spring.datasource.username", () -> PG_USER);
        registry.add("spring.datasource.password", () -> PG_PASS);
        registry.add("spring.flyway.schemas", () -> TEST_SCHEMA);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> TEST_SCHEMA);
    }
}
