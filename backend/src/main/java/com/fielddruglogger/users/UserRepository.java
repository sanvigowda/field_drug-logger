package com.fielddruglogger.users;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * All SQL for the users table, in plain JDBC (decision 19).
 *
 * There is no delete method on purpose: the database grants don't allow it
 * anyway (V1). An account that signed records must stay, so it gets disabled.
 * The UPDATE statements touch only the columns V1 lets the app user change.
 */
@Repository
public class UserRepository {

    private static final String COLUMNS =
            "id, username, full_name, badge_no, password_hash, role, enabled, created_at";

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long count() {
        return jdbc.sql("SELECT count(*) FROM users").query(Long.class).single();
    }

    public Optional<User> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id = ?")
                .param(id).query(UserRepository::map).optional();
    }

    public Optional<User> findByUsername(String username) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE username = ?")
                .param(username).query(UserRepository::map).optional();
    }

    public List<User> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users ORDER BY created_at, username")
                .query(UserRepository::map).list();
    }

    /** Inserts a user. The database assigns id and created_at. */
    public User insert(String username, String fullName, String badgeNo,
                       String passwordHash, Role role) {
        return jdbc.sql("""
                INSERT INTO users (username, full_name, badge_no, password_hash, role)
                VALUES (?, ?, ?, ?, ?)
                RETURNING %s""".formatted(COLUMNS))
                .params(username, fullName, badgeNo, passwordHash, role.name())
                .query(UserRepository::map).single();
    }

    /**
     * Writes the editable fields back. The caller passes the full new values
     * (unchanged ones included), so this stays one simple statement.
     */
    public User update(UUID id, String fullName, String badgeNo, String passwordHash,
                       Role role, boolean enabled) {
        return jdbc.sql("""
                UPDATE users
                   SET full_name = ?, badge_no = ?, password_hash = ?, role = ?, enabled = ?
                 WHERE id = ?
                RETURNING %s""".formatted(COLUMNS))
                .params(fullName, badgeNo, passwordHash, role.name(), enabled, id)
                .query(UserRepository::map).single();
    }

    private static User map(ResultSet rs, int row) throws SQLException {
        return new User(
                rs.getObject("id", UUID.class),
                rs.getString("username"),
                rs.getString("full_name"),
                rs.getString("badge_no"),
                rs.getString("password_hash"),
                Role.valueOf(rs.getString("role")),
                rs.getBoolean("enabled"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
