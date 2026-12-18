package com.fielddruglogger.records;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * All SQL for the chain (test_records, test_images) and the retry queue.
 * Entries are only ever INSERTed: there is no update or delete here, and
 * the database refuses them anyway (V3 grants, V4 triggers).
 */
@Repository
public class RecordRepository {

    private static final List<String> COLUMN_NAMES = List.of(
            "record_id", "seq", "server_timestamp", "operator_id", "entry_type", "root_record_id",
            "profile_id", "profile_version", "profile_hash", "kit_batch_no", "kit_expiry_date",
            "case_ref", "sample_id", "sample_matrix", "t_reagent_added", "capture_timestamp",
            "gps_lat", "gps_lng", "gps_accuracy_m", "device_info", "roi_hint",
            "sha256_original_image", "result_source", "result", "result_class", "confidence", "reason_code",
            "cv_output", "amends_record_id", "amend_reason",
            "prev_hash", "record_hash", "signature", "key_id");
    private static final Set<String> JSON_COLUMNS = Set.of("device_info", "roi_hint", "cv_output");

    /** The SELECT list, with an optional table alias; jsonb columns read as text. */
    static String columns(String alias) {
        return COLUMN_NAMES.stream()
                .map(c -> JSON_COLUMNS.contains(c) ? alias + c + "::text AS " + c : alias + c)
                .collect(Collectors.joining(", "));
    }

    static final String COLUMNS = columns("");

    /** Any fixed number: the lock that makes chain writes take turns. */
    private static final long CHAIN_LOCK_KEY = 4_200_601L;

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public RecordRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    // -------------------------------------------------------------- chain

    /**
     * Waits until no other transaction is appending, then holds the lock until
     * this transaction ends. Two tests submitted at the same moment therefore
     * get seq 42 and 43, never both 42.
     */
    public void lockChain() {
        jdbc.sql("SELECT pg_advisory_xact_lock(?)::text").param(CHAIN_LOCK_KEY).query(String.class).list();
    }

    public record Head(long seq, String recordHash) {
    }

    public Optional<Head> head() {
        return jdbc.sql("SELECT seq, record_hash FROM test_records ORDER BY seq DESC LIMIT 1")
                .query((rs, i) -> new Head(rs.getLong(1), rs.getString(2))).optional();
    }

    public void insert(TestRecord r) {
        jdbc.sql("""
                INSERT INTO test_records (
                    record_id, seq, server_timestamp, operator_id, entry_type, root_record_id,
                    profile_id, profile_version, profile_hash, kit_batch_no, kit_expiry_date,
                    case_ref, sample_id, sample_matrix, t_reagent_added, capture_timestamp,
                    gps_lat, gps_lng, gps_accuracy_m, device_info, roi_hint,
                    sha256_original_image, result_source, result, result_class, confidence, reason_code,
                    cv_output, amends_record_id, amend_reason,
                    prev_hash, record_hash, signature, key_id)
                VALUES (
                    :recordId, :seq, :serverTimestamp, :operatorId, :entryType, :rootRecordId,
                    :profileId, :profileVersion, :profileHash, :kitBatchNo, :kitExpiryDate,
                    :caseRef, :sampleId, :sampleMatrix, :tReagentAdded, :captureTimestamp,
                    :gpsLat, :gpsLng, :gpsAccuracyM, CAST(:deviceInfo AS jsonb), CAST(:roiHint AS jsonb),
                    :sha, :resultSource, :result, :resultClass, :confidence, :reasonCode,
                    CAST(:cvOutput AS jsonb), :amendsRecordId, :amendReason,
                    :prevHash, :recordHash, :signature, :keyId)""")
                .param("recordId", r.recordId)
                .param("seq", r.seq)
                .param("serverTimestamp", ts(r.serverTimestamp))
                .param("operatorId", r.operatorId)
                .param("entryType", r.entryType)
                .param("rootRecordId", r.rootRecordId)
                .param("profileId", r.profileId)
                .param("profileVersion", r.profileVersion)
                .param("profileHash", r.profileHash)
                .param("kitBatchNo", r.kitBatchNo)
                .param("kitExpiryDate", r.kitExpiryDate)
                .param("caseRef", r.caseRef)
                .param("sampleId", r.sampleId)
                .param("sampleMatrix", r.sampleMatrix)
                .param("tReagentAdded", ts(r.tReagentAdded))
                .param("captureTimestamp", ts(r.captureTimestamp))
                .param("gpsLat", r.gpsLat)
                .param("gpsLng", r.gpsLng)
                .param("gpsAccuracyM", r.gpsAccuracyM)
                .param("deviceInfo", text(r.deviceInfo))
                .param("roiHint", text(r.roiHint))
                .param("sha", r.sha256OriginalImage)
                .param("resultSource", r.resultSource)
                .param("result", r.result)
                .param("resultClass", r.resultClass)
                .param("confidence", r.confidence)
                .param("reasonCode", r.reasonCode)
                .param("cvOutput", text(r.cvOutput))
                .param("amendsRecordId", r.amendsRecordId)
                .param("amendReason", r.amendReason)
                .param("prevHash", r.prevHash)
                .param("recordHash", r.recordHash)
                .param("signature", r.signature)
                .param("keyId", r.keyId)
                .update();
    }

    /** The database re-hashes the bytes and checks them against the record (V3). */
    public void insertImage(UUID recordId, String contentType, String sha256, byte[] data) {
        jdbc.sql("INSERT INTO test_images (record_id, content_type, byte_size, sha256, data) VALUES (?, ?, ?, ?, ?)")
                .params(recordId, contentType, data.length, sha256, data).update();
    }

    // ------------------------------------------------------------ reading

    public Optional<TestRecord> find(UUID recordId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_records WHERE record_id = ?")
                .param(recordId).query(this::map).optional();
    }

    /** Every entry of one test (original, corrections, analysis), in chain order. */
    public List<TestRecord> history(UUID rootRecordId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_records WHERE root_record_id = ? ORDER BY seq")
                .param(rootRecordId).query(this::map).list();
    }

    /** Entries in chain order, from a seq onwards, one page at a time (for verifying). */
    public List<TestRecord> pageFromSeq(long fromSeq, int limit) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_records WHERE seq >= ? ORDER BY seq LIMIT ?")
                .params(fromSeq, limit).query(this::map).list();
    }

    public Optional<TestRecord> findBySeq(long seq) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM test_records WHERE seq = ?")
                .param(seq).query(this::map).optional();
    }

    public record Image(String contentType, String sha256, byte[] data) {
    }

    public Optional<Image> image(UUID recordId) {
        return jdbc.sql("SELECT content_type, sha256, data FROM test_images WHERE record_id = ?")
                .param(recordId)
                .query((rs, i) -> new Image(rs.getString(1), rs.getString(2), rs.getBytes(3))).optional();
    }

    public record SearchFilter(String caseRef, String profileId, String result, UUID operatorId,
                               Instant from, Instant to, UUID visibleToOperator, boolean latestOnly) {
    }

    /**
     * History search. "latestOnly" shows each test once, as its newest entry
     * (after corrections / analysis); otherwise every entry is listed.
     * visibleToOperator limits to tests that operator ran (decision 25).
     */
    public List<TestRecord> search(SearchFilter f, int limit, int offset) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (f.latestOnly()) {
            where.append(" AND NOT EXISTS (SELECT 1 FROM test_records n WHERE n.amends_record_id = r.record_id)");
        }
        if (f.caseRef() != null) {
            where.append(" AND r.case_ref ILIKE ?");
            params.add("%" + f.caseRef() + "%");
        }
        if (f.profileId() != null) {
            where.append(" AND r.profile_id = ?");
            params.add(f.profileId());
        }
        if (f.result() != null) {
            where.append(" AND r.result = ?");
            params.add(f.result());
        }
        if (f.operatorId() != null) {
            where.append(" AND root.operator_id = ?");
            params.add(f.operatorId());
        }
        if (f.from() != null) {
            where.append(" AND root.server_timestamp >= ?");
            params.add(ts(f.from()));
        }
        if (f.to() != null) {
            where.append(" AND root.server_timestamp < ?");
            params.add(ts(f.to()));
        }
        if (f.visibleToOperator() != null) {
            where.append(" AND root.operator_id = ?");
            params.add(f.visibleToOperator());
        }
        params.add(limit);
        params.add(offset);
        return jdbc.sql("SELECT " + columns("r.") + " FROM test_records r"
                        + " JOIN test_records root ON root.record_id = r.root_record_id"
                        + where + " ORDER BY root.server_timestamp DESC, r.seq DESC LIMIT ? OFFSET ?")
                .params(params).query(this::map).list();
    }

    /** Who made an entry, and who ran the test it belongs to. */
    public record People(UUID recordId, String operatorName, String testedByName) {
    }

    /** Full names for these entries, for display only: names are not part of the signed record. */
    public List<People> peopleFor(List<UUID> recordIds) {
        if (recordIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT r.record_id, u.full_name, tu.full_name
                  FROM test_records r
                  JOIN users u ON u.id = r.operator_id
                  JOIN test_records root ON root.record_id = r.root_record_id
                  JOIN users tu ON tu.id = root.operator_id
                 WHERE r.record_id IN (:ids)""")
                .param("ids", recordIds)
                .query((rs, i) -> new People(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .list();
    }

    /** Which of these entries have been amended (corrected or analysed) by a later entry. */
    public List<UUID> amendedAmong(List<UUID> recordIds) {
        if (recordIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT DISTINCT amends_record_id FROM test_records WHERE amends_record_id IN (:ids)")
                .param("ids", recordIds).query(UUID.class).list();
    }

    // ------------------------------------------------ never save a test twice

    /** The TEST entry already saved for the id the phone gave this test. */
    public Optional<TestRecord> findByClientTestId(UUID clientTestId) {
        return jdbc.sql("SELECT " + columns("r.") + " FROM test_records r"
                        + " JOIN test_submissions s ON s.record_id = r.record_id WHERE s.client_test_id = ?")
                .param(clientTestId).query(this::map).optional();
    }

    public void insertSubmission(UUID clientTestId, UUID recordId) {
        jdbc.sql("INSERT INTO test_submissions (client_test_id, record_id) VALUES (?, ?)")
                .params(clientTestId, recordId).update();
    }

    // ------------------------------------------------------- retry queue

    public record Pending(UUID recordId, Instant queuedAt, int attempts, Instant lastAttemptAt,
                          String lastError, Instant completedAt, UUID completedRecordId, String completionNote) {
    }

    public void queuePending(UUID recordId, String firstError) {
        jdbc.sql("INSERT INTO pending_analysis (record_id, attempts, last_attempt_at, last_error) VALUES (?, 1, now(), ?)")
                .params(recordId, firstError).update();
    }

    public List<Pending> openPending(int limit) {
        return jdbc.sql("SELECT * FROM pending_analysis WHERE completed_at IS NULL ORDER BY queued_at LIMIT ?")
                .param(limit).query(RecordRepository::mapPending).list();
    }

    public Optional<Pending> pending(UUID recordId) {
        return jdbc.sql("SELECT * FROM pending_analysis WHERE record_id = ?")
                .param(recordId).query(RecordRepository::mapPending).optional();
    }

    public void pendingFailed(UUID recordId, String error) {
        jdbc.sql("UPDATE pending_analysis SET attempts = attempts + 1, last_attempt_at = now(), last_error = ? WHERE record_id = ?")
                .params(error, recordId).update();
    }

    public void pendingDone(UUID recordId, UUID completedRecordId, String note) {
        jdbc.sql("""
                UPDATE pending_analysis SET attempts = attempts + 1, last_attempt_at = now(),
                       completed_at = now(), completed_record_id = ?, completion_note = ?
                 WHERE record_id = ?""")
                .params(completedRecordId, note, recordId).update();
    }

    // ------------------------------------------------------------ mapping

    private TestRecord map(ResultSet rs, int row) throws SQLException {
        TestRecord r = new TestRecord();
        r.recordId = rs.getObject("record_id", UUID.class);
        r.seq = rs.getLong("seq");
        r.serverTimestamp = instant(rs, "server_timestamp");
        r.operatorId = rs.getObject("operator_id", UUID.class);
        r.entryType = rs.getString("entry_type");
        r.rootRecordId = rs.getObject("root_record_id", UUID.class);
        r.profileId = rs.getString("profile_id");
        r.profileVersion = rs.getInt("profile_version");
        r.profileHash = rs.getString("profile_hash");
        r.kitBatchNo = rs.getString("kit_batch_no");
        r.kitExpiryDate = rs.getObject("kit_expiry_date", LocalDate.class);
        r.caseRef = rs.getString("case_ref");
        r.sampleId = rs.getString("sample_id");
        r.sampleMatrix = rs.getString("sample_matrix");
        r.tReagentAdded = instant(rs, "t_reagent_added");
        r.captureTimestamp = instant(rs, "capture_timestamp");
        r.gpsLat = (Double) rs.getObject("gps_lat");
        r.gpsLng = (Double) rs.getObject("gps_lng");
        r.gpsAccuracyM = (Float) rs.getObject("gps_accuracy_m");
        r.deviceInfo = parse(rs.getString("device_info"));
        r.roiHint = parse(rs.getString("roi_hint"));
        r.sha256OriginalImage = rs.getString("sha256_original_image");
        r.resultSource = rs.getString("result_source");
        r.result = rs.getString("result");
        r.resultClass = rs.getString("result_class");
        r.confidence = (Float) rs.getObject("confidence");
        r.reasonCode = rs.getString("reason_code");
        r.cvOutput = parse(rs.getString("cv_output"));
        r.amendsRecordId = rs.getObject("amends_record_id", UUID.class);
        r.amendReason = rs.getString("amend_reason");
        r.prevHash = rs.getString("prev_hash");
        r.recordHash = rs.getString("record_hash");
        r.signature = rs.getString("signature");
        r.keyId = rs.getString("key_id");
        return r;
    }

    private static Pending mapPending(ResultSet rs, int row) throws SQLException {
        return new Pending(rs.getObject("record_id", UUID.class), instant(rs, "queued_at"),
                rs.getInt("attempts"), instant(rs, "last_attempt_at"), rs.getString("last_error"),
                instant(rs, "completed_at"), rs.getObject("completed_record_id", UUID.class),
                rs.getString("completion_note"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    /** As OffsetDateTime in UTC: correct whatever the JVM's own time zone is. */
    private static OffsetDateTime ts(Instant t) {
        return t == null ? null : OffsetDateTime.ofInstant(t, ZoneOffset.UTC);
    }

    private String text(JsonNode n) {
        return n == null || n.isNull() ? null : json.writeValueAsString(n);
    }

    private JsonNode parse(String s) {
        return s == null ? null : json.readTree(s);
    }
}
