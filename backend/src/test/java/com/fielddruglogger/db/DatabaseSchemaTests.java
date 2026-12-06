package com.fielddruglogger.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fielddruglogger.DatabaseTestBase;

/**
 * Step 1 checks: the schema exists, the seed data is right, and the
 * append-only rules hold for both the app user and the owner.
 *
 * Note: rows inserted here can't be deleted afterwards (that's the point!),
 * so each test uses fresh random values and never assumes an empty table.
 */
class DatabaseSchemaTests extends DatabaseTestBase {

    private static final String ZERO_HASH = "0".repeat(64);

    /** The app's own connection: logged in as the restricted APP user. */
    @Autowired
    private JdbcTemplate appJdbc;

    // ---------------------------------------------------------------- setup

    @Test
    void appConnectsAsRestrictedUserNotOwner() {
        String user = appJdbc.queryForObject("SELECT current_user", String.class);
        assertThat(user).isEqualTo(APP_USER);

        Boolean superuser = appJdbc.queryForObject(
                "SELECT rolsuper FROM pg_roles WHERE rolname = current_user", Boolean.class);
        assertThat(superuser).isFalse();
    }

    @Test
    void allMigrationsApplied() {
        List<String> versions = ownerJdbc().queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank",
                String.class);
        assertThat(versions).contains("1", "2", "3", "4", "5");

        List<String> tables = appJdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
        assertThat(tables).contains("users", "test_profiles", "test_records", "test_images");
    }

    // ------------------------------------------------------------ seed data

    /** The 15 real kit profiles only: not the DEMO- ones (V7), nor TEST- ones other tests create. */
    private static final String REAL_KITS =
            "version = 1 AND profile_id NOT LIKE 'DEMO-%' AND profile_id NOT LIKE 'TEST-%'";

    @Test
    void seedsFifteenProfilesWithSixEnabledAndNoneVerified() {
        assertThat(count("SELECT count(*) FROM test_profiles WHERE " + REAL_KITS)).isEqualTo(15);
        assertThat(count("SELECT count(*) FROM test_profiles WHERE " + REAL_KITS + " AND enabled")).isEqualTo(6);
        assertThat(count("SELECT count(*) FROM test_profiles WHERE " + REAL_KITS + " AND verified")).isZero();

        List<String> phase1 = appJdbc.queryForList(
                "SELECT profile_id FROM test_profiles WHERE " + REAL_KITS + " AND enabled ORDER BY profile_id",
                String.class);
        assertThat(phase1).containsExactly(
                "NDDK-CAN-FBB", "NDDK-COC-COSCN", "NDDK-HER-MECKE",
                "NDDK-METH-SIMON", "NDDK-OPI-MARQ", "UDS-MULTI");
    }

    @Test
    void demoProfilesExistEnabledAndClearlyMarked() {
        List<String> demos = appJdbc.queryForList(
                "SELECT profile_id FROM test_profiles WHERE profile_id LIKE 'DEMO-%' AND enabled"
                        + " AND (definition->>'demo')::boolean ORDER BY profile_id", String.class);
        assertThat(demos).containsExactly("DEMO-COLOUR", "DEMO-STRIP");
    }

    @Test
    void profileHashIsSha256OfTheStoredDefinition() throws Exception {
        String definition = appJdbc.queryForObject(
                "SELECT definition::text FROM test_profiles WHERE profile_id = 'NDDK-OPI-MARQ' AND version = 1",
                String.class);
        String storedHash = profileHash("NDDK-OPI-MARQ");

        // Recompute in Java: same answer means the hash is reproducible
        // outside the database too (useful for verification in Step 6).
        assertThat(storedHash).isEqualTo(sha256Hex(definition.getBytes(StandardCharsets.UTF_8)));
    }

    // ---------------------------------------------------- happy path insert

    @Test
    void appCanInsertARecordWithItsImage() throws Exception {
        UUID recordId = insertRecordWithImage(insertUser());
        assertThat(count("SELECT count(*) FROM test_records WHERE record_id = '" + recordId + "'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM test_images WHERE record_id = '" + recordId + "'")).isEqualTo(1);
    }

    // -------------------------------------- layer 2: app user has no rights

    @Test
    void appUserCannotUpdateRecords() throws Exception {
        UUID recordId = insertRecordWithImage(insertUser());
        assertThatThrownBy(() -> appJdbc.update(
                "UPDATE test_records SET result = 'NEGATIVE' WHERE record_id = ?", recordId))
                .isInstanceOf(DataAccessException.class)
                .hasStackTraceContaining("permission denied");
    }

    @Test
    void appUserCannotDeleteRecordsOrImages() throws Exception {
        UUID recordId = insertRecordWithImage(insertUser());
        assertThatThrownBy(() -> appJdbc.update("DELETE FROM test_images WHERE record_id = ?", recordId))
                .hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> appJdbc.update("DELETE FROM test_records WHERE record_id = ?", recordId))
                .hasStackTraceContaining("permission denied");
    }

    // ------------------------------- layer 3: triggers stop even the owner

    @Test
    void ownerCannotUpdateDeleteOrTruncateRecords() throws Exception {
        UUID recordId = insertRecordWithImage(insertUser());
        JdbcTemplate owner = ownerJdbc();

        assertThatThrownBy(() -> owner.update(
                "UPDATE test_records SET result = 'NEGATIVE' WHERE record_id = ?", recordId))
                .hasStackTraceContaining("append-only");
        assertThatThrownBy(() -> owner.update("DELETE FROM test_records WHERE record_id = ?", recordId))
                .hasStackTraceContaining("append-only");
        assertThatThrownBy(() -> owner.update("UPDATE test_images SET content_type = 'image/png' WHERE record_id = ?", recordId))
                .hasStackTraceContaining("append-only");
        // CASCADE gets past the foreign keys (pending_analysis, V8), so this
        // proves the TRUNCATE trigger itself still stops it.
        assertThatThrownBy(() -> owner.execute("TRUNCATE test_images, test_records CASCADE"))
                .hasStackTraceContaining("append-only");
    }

    @Test
    void usersCanBeDisabledButNeverDeleted() {
        UUID userId = insertUser();
        appJdbc.update("UPDATE users SET enabled = false WHERE id = ?", userId);

        assertThatThrownBy(() -> appJdbc.update("DELETE FROM users WHERE id = ?", userId))
                .hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> ownerJdbc().update("DELETE FROM users WHERE id = ?", userId))
                .hasStackTraceContaining("disable the account instead");
    }

    @Test
    void profileFlagsCanChangeButDefinitionCannot() {
        appJdbc.update("UPDATE test_profiles SET enabled = true WHERE profile_id = 'KDK-KET' AND version = 1");
        appJdbc.update("UPDATE test_profiles SET enabled = false WHERE profile_id = 'KDK-KET' AND version = 1");

        assertThatThrownBy(() -> appJdbc.update(
                "UPDATE test_profiles SET definition = '{}' WHERE profile_id = 'KDK-KET'"))
                .hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> ownerJdbc().update(
                "UPDATE test_profiles SET definition = '{}' WHERE profile_id = 'KDK-KET'"))
                .hasStackTraceContaining("Create a new version instead");
        assertThatThrownBy(() -> ownerJdbc().update(
                "DELETE FROM test_profiles WHERE profile_id = 'KDK-KET'"))
                .hasStackTraceContaining("versioned, never removed");
    }

    // ------------------------------------------------- integrity constraints

    @Test
    void imageWhoseHashDoesNotMatchItsBytesIsRejected() throws Exception {
        UUID operator = insertUser();
        byte[] photo = randomPhoto();
        String realHash = sha256Hex(photo);
        UUID recordId = insertRecord(operator, realHash, null, null);

        byte[] otherBytes = randomPhoto();   // swapped photo, original hash
        assertThatThrownBy(() -> appJdbc.update(
                "INSERT INTO test_images (record_id, content_type, byte_size, sha256, data) VALUES (?, 'image/jpeg', ?, ?, ?)",
                recordId, otherBytes.length, realHash, otherBytes))
                .hasStackTraceContaining("image_hash_matches_bytes");
    }

    @Test
    void recordMustUseTheRealHashOfItsProfileVersion() {
        UUID operator = insertUser();
        assertThatThrownBy(() -> insertRecord(operator, ZERO_HASH, null, null, "f".repeat(64)))
                .hasStackTraceContaining("record_profile_version_and_hash_exist");
    }

    @Test
    void correctionMustGiveAReason() throws Exception {
        UUID operator = insertUser();
        UUID original = insertRecordWithImage(operator);

        assertThatThrownBy(() -> insertRecord(operator, ZERO_HASH, original, null))
                .hasStackTraceContaining("correction_needs_reason");

        UUID correction = insertRecord(operator, ZERO_HASH, original, "Wrong sample ID entered");
        assertThat(correction).isNotNull();
    }

    // -------------------------------------------------------------- helpers

    private UUID insertUser() {
        String username = "op-" + UUID.randomUUID().toString().substring(0, 8);
        return appJdbc.queryForObject(
                "INSERT INTO users (username, full_name, password_hash, role) VALUES (?, 'Test Operator', 'x', 'OPERATOR') RETURNING id",
                UUID.class, username);
    }

    private UUID insertRecordWithImage(UUID operator) throws Exception {
        byte[] photo = randomPhoto();
        String hash = sha256Hex(photo);
        UUID recordId = insertRecord(operator, hash, null, null);
        appJdbc.update(
                "INSERT INTO test_images (record_id, content_type, byte_size, sha256, data) VALUES (?, 'image/jpeg', ?, ?, ?)",
                recordId, photo.length, hash, photo);
        return recordId;
    }

    private UUID insertRecord(UUID operator, String imageHash, UUID amends, String amendReason) {
        return insertRecord(operator, imageHash, amends, amendReason, profileHash("NDDK-OPI-MARQ"));
    }

    /**
     * Inserts a minimal record. seq/prev_hash/record_hash/signature are dummy
     * values here: Step 6 builds the real chain and signing.
     */
    private UUID insertRecord(UUID operator, String imageHash, UUID amends, String amendReason, String profileHash) {
        long seq = appJdbc.queryForObject("SELECT coalesce(max(seq), 0) + 1 FROM test_records", Long.class);
        String recordHash = HexFormat.of().formatHex(randomBytes(32));
        return appJdbc.queryForObject("""
                INSERT INTO test_records (
                    seq, operator_id, profile_id, profile_version, profile_hash,
                    kit_batch_no, kit_expiry_date, case_ref, sample_id, sample_matrix,
                    sha256_original_image, result_source, result, cv_output,
                    amends_record_id, amend_reason,
                    prev_hash, record_hash, signature, key_id)
                VALUES (?, ?, 'NDDK-OPI-MARQ', 1, ?,
                        'B-001', DATE '2027-12-31', 'FIR-1/2026', 'SEAL-1', 'powder',
                        ?, 'CV', 'POSITIVE', '{}'::jsonb,
                        ?, ?,
                        ?, ?, 'test-signature', 'test-key')
                RETURNING record_id
                """,
                UUID.class,
                seq, operator, profileHash, imageHash, amends, amendReason, ZERO_HASH, recordHash);
    }

    private String profileHash(String profileId) {
        return appJdbc.queryForObject(
                "SELECT profile_hash FROM test_profiles WHERE profile_id = ? AND version = 1",
                String.class, profileId);
    }

    private long count(String sql) {
        return appJdbc.queryForObject(sql, Long.class);
    }

    private static byte[] randomPhoto() {
        return randomBytes(2048);
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        new java.security.SecureRandom().nextBytes(b);
        return b;
    }

    private static String sha256Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
}
