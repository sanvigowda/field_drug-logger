package com.fielddruglogger.profiles;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * All SQL for test_profiles. Rows are only ever INSERTed. The UPDATEs touch
 * only the enabled/verified flags, the one change the grants (V2) and the
 * guard trigger (V4) allow.
 */
@Repository
public class ProfileRepository {

    private static final String COLUMNS = """
            profile_id, version, name, target, mode, phase, definition::text AS definition,
            profile_hash, enabled, verified, created_at, created_by""";

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public ProfileRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** What operators can use: the one enabled version of each profile. */
    public List<Profile> findEnabled() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_profiles WHERE enabled ORDER BY phase, profile_id")
                .query(this::map).list();
    }

    /** The version operators currently get for this profile, if it's enabled. */
    public Optional<Profile> findCurrent(String profileId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_profiles WHERE profile_id = ? AND enabled")
                .param(profileId).query(this::map).optional();
    }

    /** Every version of every profile (admin view). */
    public List<Profile> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_profiles ORDER BY phase, profile_id, version")
                .query(this::map).list();
    }

    public List<Profile> findVersions(String profileId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_profiles WHERE profile_id = ? ORDER BY version")
                .param(profileId).query(this::map).list();
    }

    public Optional<Profile> find(String profileId, int version) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_profiles WHERE profile_id = ? AND version = ?")
                .params(profileId, version).query(this::map).optional();
    }

    public Optional<Profile> findLatest(String profileId) {
        return jdbc.sql("SELECT " + COLUMNS
                        + " FROM test_profiles WHERE profile_id = ? ORDER BY version DESC LIMIT 1")
                .param(profileId).query(this::map).optional();
    }

    /**
     * Adds the next version (latest + 1, or 1 for a new profile), disabled
     * and unverified. The version number is worked out inside the same
     * statement; if two admins publish at the same moment, the second one
     * hits the primary key and fails instead of overwriting.
     */
    public Profile insertNextVersion(String profileId, String name, String target, ProfileMode mode,
                                     int phase, JsonNode definition, UUID createdBy) {
        return jdbc.sql("""
                INSERT INTO test_profiles
                       (profile_id, version, name, target, mode, phase, definition, created_by)
                SELECT :id, coalesce(max(version), 0) + 1, :name, :target, :mode, :phase,
                       CAST(:definition AS jsonb), :createdBy
                  FROM test_profiles
                 WHERE profile_id = :id
                RETURNING %s""".formatted(COLUMNS))
                .param("id", profileId)
                .param("name", name)
                .param("target", target)
                .param("mode", mode.name())
                .param("phase", phase)
                .param("definition", json.writeValueAsString(definition))
                .param("createdBy", createdBy)
                .query(this::map).single();
    }

    /** Switches off every enabled version of this profile except the given one. */
    public void disableOtherVersions(String profileId, int keepVersion) {
        jdbc.sql("UPDATE test_profiles SET enabled = false WHERE profile_id = ? AND version <> ? AND enabled")
                .params(profileId, keepVersion).update();
    }

    public Profile updateFlags(String profileId, int version, boolean enabled, boolean verified) {
        return jdbc.sql("""
                UPDATE test_profiles SET enabled = ?, verified = ?
                 WHERE profile_id = ? AND version = ?
                RETURNING %s""".formatted(COLUMNS))
                .params(enabled, verified, profileId, version)
                .query(this::map).single();
    }

    private Profile map(ResultSet rs, int row) throws SQLException {
        return new Profile(
                rs.getString("profile_id"),
                rs.getInt("version"),
                rs.getString("name"),
                rs.getString("target"),
                ProfileMode.valueOf(rs.getString("mode")),
                rs.getInt("phase"),
                json.readTree(rs.getString("definition")),
                rs.getString("profile_hash"),
                rs.getBoolean("enabled"),
                rs.getBoolean("verified"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("created_by", UUID.class));
    }
}
