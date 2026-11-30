package com.fielddruglogger;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base for tests that need the database.
 *
 * Starts ONE throwaway Postgres 17 container (same version as dev) for the
 * whole test run, and points the app at it instead of your dev database.
 * Flyway runs the real migrations on it at startup, so the tests check the
 * actual schema, not a copy of it. Testcontainers removes the container
 * automatically afterwards.
 */
@SpringBootTest
public abstract class DatabaseTestBase {

    protected static final String APP_USER = "fdl_app";
    private static final String APP_PASSWORD = "testAppPassword123";

    // Testcontainers' default user is a superuser, which plays the OWNER role.
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        // These override the values from .env, for tests only.
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("POSTGRES_USER", POSTGRES::getUsername);
        registry.add("POSTGRES_PASSWORD", POSTGRES::getPassword);
        registry.add("DB_APP_USER", () -> APP_USER);
        registry.add("DB_APP_PASSWORD", () -> APP_PASSWORD);
    }

    /** A connection as the OWNER, to prove the triggers stop even privileged users. */
    protected static JdbcTemplate ownerJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }
}
