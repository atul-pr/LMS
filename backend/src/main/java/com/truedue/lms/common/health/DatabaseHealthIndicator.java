package com.truedue.lms.common.health;

import java.sql.Connection;
import javax.sql.DataSource;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Custom Actuator health indicator executing a lightweight database connectivity check.
 */
@Component("database")
@ConditionalOnBean(DataSource.class)
public class DatabaseHealthIndicator implements HealthIndicator {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public DatabaseHealthIndicator(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public Health health() {
        long startNanos = System.nanoTime();
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            String productName = resolveProductName();
            if (result != null && result == 1) {
                return Health.up()
                        .withDetail("database", productName)
                        .withDetail("validationQuery", "SELECT 1")
                        .withDetail("responseTimeMs", elapsedMs)
                        .build();
            }
            return Health.down()
                    .withDetail("database", productName)
                    .withDetail("validationQuery", "SELECT 1")
                    .withDetail("reason", "Unexpected result: " + result)
                    .build();
        } catch (Exception ex) {
            return Health.down(ex)
                    .withDetail("validationQuery", "SELECT 1")
                    .build();
        }
    }

    private String resolveProductName() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.getMetaData().getDatabaseProductName();
        } catch (Exception ex) {
            return "unknown";
        }
    }
}
