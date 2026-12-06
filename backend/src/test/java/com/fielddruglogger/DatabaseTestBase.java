package com.fielddruglogger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
// On the base class (not per test class) so every test shares ONE app context:
// Spring reuses a context only when the configuration is identical.
@AutoConfigureMockMvc
public abstract class DatabaseTestBase {

    protected static final String APP_USER = "fdl_app";
    private static final String APP_PASSWORD = "testAppPassword123";

    /** Test-only values; the real ones come from .env. */
    protected static final String JWT_SECRET = "test-jwt-secret-that-is-at-least-32-bytes-long";
    protected static final String ADMIN_USERNAME = "admin";
    protected static final String ADMIN_PASSWORD = "test-admin-password-123";

    // Testcontainers' default user is a superuser, which plays the OWNER role.
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    /** Stands in for the Python CV service (Step 6 tests switch it up/down). */
    protected static final FakeCvService FAKE_CV = new FakeCvService();

    /** A fresh folder for the signing key, so tests never touch the real keys/. */
    protected static final Path KEY_DIR;

    static {
        POSTGRES.start();
        try {
            KEY_DIR = Files.createTempDirectory("fdl-test-keys");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        // These override the values from .env, for tests only.
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("POSTGRES_USER", POSTGRES::getUsername);
        registry.add("POSTGRES_PASSWORD", POSTGRES::getPassword);
        registry.add("DB_APP_USER", () -> APP_USER);
        registry.add("DB_APP_PASSWORD", () -> APP_PASSWORD);
        registry.add("JWT_SECRET", () -> JWT_SECRET);
        registry.add("ADMIN_USERNAME", () -> ADMIN_USERNAME);
        registry.add("ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        // Cheapest BCrypt cost, so the many logins in tests stay fast.
        registry.add("app.security.bcrypt-strength", () -> "4");
        registry.add("CV_SERVICE_URL", FAKE_CV::url);
        registry.add("SIGNING_KEY_DIR", KEY_DIR::toString);
        // Tests trigger the retry worker themselves; keep the background one out of the way.
        registry.add("app.cv.retry-interval", () -> "1h");
    }

    /** A connection as the OWNER, to prove the triggers stop even privileged users. */
    protected static JdbcTemplate ownerJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }
}
