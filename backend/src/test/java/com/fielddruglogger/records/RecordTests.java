package com.fielddruglogger.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.fielddruglogger.ApiTestBase;
import com.fielddruglogger.FakeCvService;
import com.jayway.jsonpath.JsonPath;

/**
 * Step 6: submitting tests, the hash chain, signatures, tamper detection,
 * the CV-down queue, corrections and access rules, end to end over HTTP.
 *
 * Entries can never be deleted, so each test checks only its own entries
 * (verify from its own first seq). Step 1's tests insert rows with fake
 * hashes; those would rightly fail verification.
 */
class RecordTests extends ApiTestBase {

    @Autowired
    private RecordRepository repository;

    @BeforeEach
    void cvUp() {
        FAKE_CV.reset();
    }

    // ------------------------------------------------------------- helpers

    private static byte[] jpeg() {
        byte[] b = new byte[4096];
        new SecureRandom().nextBytes(b);
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        return b;
    }

    /** A valid submission; overrides replace fields of the JSON "data" part. */
    private static String data(Map<String, String> overrides) {
        Instant now = Instant.now();
        Map<String, String> f = new java.util.LinkedHashMap<>(Map.ofEntries(
                Map.entry("profileId", "\"DEMO-COLOUR\""),
                Map.entry("kitBatchNo", "\"B-2026-11\""),
                Map.entry("kitExpiryDate", "\"2030-01-31\""),
                Map.entry("caseRef", "\"FIR-" + UUID.randomUUID().toString().substring(0, 8) + "\""),
                Map.entry("sampleId", "\"SEAL-7\""),
                Map.entry("sampleMatrix", "\"powder\""),
                Map.entry("tReagentAdded", "\"" + now.minusSeconds(40) + "\""),
                Map.entry("captureTimestamp", "\"" + now.minusSeconds(10) + "\""),
                Map.entry("deviceSentAt", "\"" + now + "\""),
                Map.entry("gpsLat", "12.971599"),
                Map.entry("gpsLng", "77.594566"),
                Map.entry("gpsAccuracyM", "8.5"),
                Map.entry("deviceInfo", "{\"userAgent\":\"test-phone\",\"screen\":{\"w\":1080,\"h\":2400}}")));
        f.putAll(overrides);
        StringBuilder sb = new StringBuilder("{");
        f.forEach((k, v) -> sb.append(sb.length() > 1 ? "," : "").append('"').append(k).append("\":").append(v));
        return sb.append('}').toString();
    }

    private ResultActions submitRaw(String token, byte[] photo, String data) throws Exception {
        return mvc.perform(multipart("/api/tests")
                .file(new MockMultipartFile("photo", "test.jpg", "image/jpeg", photo))
                .file(new MockMultipartFile("data", "", "application/json", data.getBytes()))
                .header("Authorization", "Bearer " + token));
    }

    private String submit(String token) throws Exception {
        return submit(token, Map.of());
    }

    private String submit(String token, Map<String, String> overrides) throws Exception {
        return submitRaw(token, jpeg(), data(overrides)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private String supervisorToken() throws Exception {
        String name = uniqueName("sup");
        createUser(name, "SUPERVISOR");
        return tokenFor(name, PASSWORD);
    }

    private long count() {
        return ownerJdbc().queryForObject("SELECT count(*) FROM test_records", Long.class);
    }

    private static long seq(String json) {
        return ((Number) JsonPath.read(json, "$.seq")).longValue();
    }

    private static String id(String json) {
        return JsonPath.read(json, "$.recordId");
    }

    // -------------------------------------------------------------- submit

    @Test
    void aSubmittedTestIsChainedSignedAndHashed() throws Exception {
        String token = operatorToken();
        byte[] photo = jpeg();
        String r = body(submitRaw(token, photo, data(Map.of())).andExpect(status().isCreated()));

        assertThat((String) JsonPath.read(r, "$.result")).isEqualTo("POSITIVE");
        assertThat((String) JsonPath.read(r, "$.resultClass")).isEqualTo("DEMO-PURPLE");
        assertThat((String) JsonPath.read(r, "$.resultSource")).isEqualTo("CV");
        assertThat((String) JsonPath.read(r, "$.entryType")).isEqualTo("TEST");
        assertThat((String) JsonPath.read(r, "$.sha256OriginalImage")).isEqualTo(Canonical.sha256Hex(photo));
        assertThat((String) JsonPath.read(r, "$.recordHash")).matches("^[0-9a-f]{64}$");
        assertThat((String) JsonPath.read(r, "$.keyId")).startsWith("ed25519-");
        assertThat((String) JsonPath.read(r, "$.signature")).isNotBlank();
        assertThat(((Number) JsonPath.read(r, "$.deviceInfo.upload_delay_s")).intValue()).isEqualTo(10);

        // The operator comes from the login, and the CV service got the timing.
        String me = JsonPath.read(body(getWithToken("/api/auth/me", token)), "$.id");
        assertThat((String) JsonPath.read(r, "$.operatorId")).isEqualTo(me);
        assertThat(((Number) JsonPath.read(FAKE_CV.lastRequest(), "$.elapsed_s")).doubleValue()).isEqualTo(30.0);
        assertThat((String) JsonPath.read(FAKE_CV.lastRequest(), "$.profile.mode")).isEqualTo("COLOUR");
    }

    @Test
    void eachEntryPointsAtThePreviousOne() throws Exception {
        String token = operatorToken();
        String a = submit(token);
        String b = submit(token);
        assertThat(seq(b)).isEqualTo(seq(a) + 1);
        assertThat((String) JsonPath.read(b, "$.prevHash")).isEqualTo(JsonPath.read(a, "$.recordHash"));
    }

    @Test
    void badSubmissionsSaveNothing() throws Exception {
        String token = operatorToken();
        long before = count();
        submitRaw(token, "not an image at all".getBytes(), data(Map.of())).andExpect(status().isBadRequest());
        submitRaw(token, jpeg(), data(Map.of("kitExpiryDate", "\"2020-01-01\""))).andExpect(status().isBadRequest());
        Instant now = Instant.now();
        submitRaw(token, jpeg(), data(Map.of("tReagentAdded", "\"" + now + "\"",
                "captureTimestamp", "\"" + now.minusSeconds(30) + "\""))).andExpect(status().isBadRequest());
        submitRaw(token, jpeg(), data(Map.of("profileId", "\"NDDK-LSD-EHR\""))).andExpect(status().isBadRequest());
        submitRaw(token, jpeg(), data(Map.of("gpsLng", "null"))).andExpect(status().isBadRequest());
        FAKE_CV.mode(FakeCvService.Mode.REJECT);
        submitRaw(token, jpeg(), data(Map.of())).andExpect(status().isBadRequest());
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void instrumentResultsAreEnteredByHand() throws Exception {
        String admin = adminToken();
        String id = "TEST-INSTR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        postJson("/api/profiles/" + id + "/versions", admin, """
                {"name":"Instrument","target":"Any","mode":"INSTRUMENT","phase":1,
                 "definition":{"fields":["panel","result"]}}""").andExpect(status().isCreated());
        patchJson("/api/profiles/" + id + "/versions/1", admin, "{\"enabled\":true}").andExpect(status().isOk());

        String token = operatorToken();
        submitRaw(token, jpeg(), data(Map.of("profileId", "\"" + id + "\""))).andExpect(status().isBadRequest());
        String r = submit(token, Map.of("profileId", "\"" + id + "\"", "manualResult", "\"NEGATIVE\""));
        assertThat((String) JsonPath.read(r, "$.resultSource")).isEqualTo("MANUAL");
        assertThat((String) JsonPath.read(r, "$.result")).isEqualTo("NEGATIVE");
        assertThat(FAKE_CV.calls()).isZero();
    }

    // -------------------------------------------------------- verification

    @Test
    void verifyPassesForUntouchedEntriesAndIsForSupervisors() throws Exception {
        String token = operatorToken();
        long first = seq(submit(token));
        submit(token);
        submit(token);

        getWithToken("/api/records/verify?fromSeq=" + first, token).andExpect(status().isForbidden());
        String report = body(getWithToken("/api/records/verify?fromSeq=" + first, supervisorToken())
                .andExpect(status().isOk()));
        assertThat((Boolean) JsonPath.read(report, "$.ok")).as(report).isTrue();
        assertThat(((Number) JsonPath.read(report, "$.entriesChecked")).intValue()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void editingAStoredResultIsDetected() throws Exception {
        String token = operatorToken();
        String r = submit(token);
        String recordId = id(r);
        // Bypass every protection, as a database superuser could.
        var owner = ownerJdbc();
        owner.execute("ALTER TABLE test_records DISABLE TRIGGER test_records_append_only");
        try {
            owner.update("UPDATE test_records SET result = 'NEGATIVE' WHERE record_id = ?::uuid", recordId);
        } finally {
            owner.execute("ALTER TABLE test_records ENABLE TRIGGER test_records_append_only");
        }

        String report = body(getWithToken("/api/records/" + recordId + "/verify", supervisorToken()));
        assertThat((Boolean) JsonPath.read(report, "$.ok")).isFalse();
        assertThat((List<String>) JsonPath.read(report, "$.problems[*].check")).contains("hash");
    }

    @Test
    void recomputingTheHashWithoutTheKeyIsDetectedBySignature() throws Exception {
        String token = operatorToken();
        String a = submit(token);
        String b = submit(token);
        String recordId = id(a);

        // A smarter attacker also recomputes A's record_hash so the hash check passes...
        TestRecord stored = repository.find(UUID.fromString(recordId)).orElseThrow();
        stored.result = "NEGATIVE";
        String forgedHash = Canonical.sha256Hex(Canonical.of(stored));
        var owner = ownerJdbc();
        owner.execute("ALTER TABLE test_records DISABLE TRIGGER test_records_append_only");
        try {
            owner.update("UPDATE test_records SET result = 'NEGATIVE', record_hash = ? WHERE record_id = ?::uuid",
                    forgedHash, recordId);
        } finally {
            owner.execute("ALTER TABLE test_records ENABLE TRIGGER test_records_append_only");
        }

        // ...but can't sign it, and B still points at A's ORIGINAL hash.
        String sup = supervisorToken();
        String report = body(getWithToken("/api/records/" + recordId + "/verify", sup));
        assertThat((List<String>) JsonPath.read(report, "$.problems[*].check")).containsExactly("signature");
        String chain = body(getWithToken("/api/records/verify?fromSeq=" + seq(a), sup));
        assertThat((List<String>) JsonPath.read(chain, "$.problems[*].check")).containsExactly("signature", "link");
        assertThat(((Number) JsonPath.read(chain, "$.problems[1].seq")).longValue()).isEqualTo(seq(b));
    }

    @Test
    void deletingAnEntryIsDetected() throws Exception {
        String token = operatorToken();
        String a = submit(token);
        String b = submit(token);
        submit(token);
        var owner = ownerJdbc();
        owner.execute("ALTER TABLE test_images DISABLE TRIGGER test_images_append_only");
        owner.execute("ALTER TABLE test_records DISABLE TRIGGER test_records_append_only");
        try {
            owner.update("DELETE FROM test_images WHERE record_id = ?::uuid", id(b));
            owner.update("DELETE FROM test_records WHERE record_id = ?::uuid", id(b));
        } finally {
            owner.execute("ALTER TABLE test_records ENABLE TRIGGER test_records_append_only");
            owner.execute("ALTER TABLE test_images ENABLE TRIGGER test_images_append_only");
        }

        String report = body(getWithToken("/api/records/verify?fromSeq=" + seq(a), supervisorToken()));
        assertThat((Boolean) JsonPath.read(report, "$.ok")).isFalse();
        assertThat((List<String>) JsonPath.read(report, "$.problems[*].check")).containsExactly("seq", "link");
    }

    @Test
    void publicKeyIsPublished() throws Exception {
        String keys = body(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/keys")).andExpect(status().isOk()));
        String active = JsonPath.read(keys, "$.activeKeyId");
        assertThat((String) JsonPath.read(keys, "$.publicKeys['" + active + "']")).contains("BEGIN PUBLIC KEY");
    }

    // ------------------------------------------------- CV service down

    @Test
    void whenCvIsDownTheTestIsSavedPendingAndAnalysedLater() throws Exception {
        String token = operatorToken();
        String admin = adminToken();
        FAKE_CV.mode(FakeCvService.Mode.DOWN);

        String pending = submit(token);
        String pendingId = id(pending);
        assertThat((String) JsonPath.read(pending, "$.result")).isEqualTo("PENDING");
        assertThat((String) JsonPath.read(pending, "$.reasonCode")).isEqualTo("CV_UNAVAILABLE");
        assertThat((String) JsonPath.read(pending, "$.cvOutput.status")).isEqualTo("CV_UNAVAILABLE");

        // Still down: the retry fails and is counted.
        postJson("/api/admin/analysis/retry", admin, "{}").andExpect(status().isOk());
        String h1 = body(getWithToken("/api/records/" + pendingId + "/history", token));
        assertThat((Integer) JsonPath.read(h1, "$.pendingAnalysis.attempts")).isEqualTo(2);
        assertThat((List<?>) JsonPath.read(h1, "$.entries")).hasSize(1);

        // Back up: the result is added as a separate ANALYSIS entry.
        FAKE_CV.mode(FakeCvService.Mode.UP);
        postJson("/api/admin/analysis/retry", admin, "{}").andExpect(status().isOk());
        String h2 = body(getWithToken("/api/records/" + pendingId + "/history", token));
        assertThat((List<String>) JsonPath.read(h2, "$.entries[*].entryType")).containsExactly("TEST", "ANALYSIS");
        assertThat((List<String>) JsonPath.read(h2, "$.entries[*].result")).containsExactly("PENDING", "POSITIVE");
        assertThat((List<Boolean>) JsonPath.read(h2, "$.entries[*].amended")).containsExactly(true, false);
        assertThat((String) JsonPath.read(h2, "$.entries[1].amendsRecordId")).isEqualTo(pendingId);
        assertThat((String) JsonPath.read(h2, "$.entries[1].operatorId"))
                .isEqualTo(JsonPath.read(pending, "$.operatorId"));
        assertThat((Integer) JsonPath.read(h2, "$.entries[1].cvOutput.deferred.attempts")).isEqualTo(3);
        assertThat((String) JsonPath.read(h2, "$.pendingAnalysis.completedRecordId")).isNotNull();

        String report = body(getWithToken("/api/records/verify?fromSeq=" + seq(pending), supervisorToken()));
        assertThat((Boolean) JsonPath.read(report, "$.ok")).as(report).isTrue();
    }

    @Test
    void aResultEnteredByHandIsNotOverriddenByTheQueue() throws Exception {
        String token = operatorToken();
        FAKE_CV.mode(FakeCvService.Mode.DOWN);
        String pendingId = id(submit(token));

        postJson("/api/records/" + pendingId + "/corrections", supervisorToken(),
                "{\"reason\":\"Read by eye by supervisor\",\"result\":\"NEGATIVE\"}").andExpect(status().isCreated());
        FAKE_CV.mode(FakeCvService.Mode.UP);
        postJson("/api/admin/analysis/retry", adminToken(), "{}").andExpect(status().isOk());

        String h = body(getWithToken("/api/records/" + pendingId + "/history", token));
        assertThat((List<String>) JsonPath.read(h, "$.entries[*].entryType")).containsExactly("TEST", "CORRECTION");
        assertThat((String) JsonPath.read(h, "$.pendingAnalysis.completionNote")).contains("by hand");
    }

    // ---------------------------------------------------------- corrections

    @Test
    void aCorrectionKeepsTheOriginalNextToIt() throws Exception {
        String token = operatorToken();
        String original = submit(token);
        String oldCase = JsonPath.read(original, "$.caseRef");
        String newCase = oldCase + "-CORRECTED";

        String fix = body(postJson("/api/records/" + id(original) + "/corrections", token,
                "{\"reason\":\"Typo in FIR number\",\"caseRef\":\"" + newCase + "\"}").andExpect(status().isCreated()));
        assertThat((String) JsonPath.read(fix, "$.entryType")).isEqualTo("CORRECTION");
        assertThat((String) JsonPath.read(fix, "$.amendsRecordId")).isEqualTo(id(original));
        assertThat((String) JsonPath.read(fix, "$.result")).isEqualTo("POSITIVE");      // unchanged fields carry over

        String again = body(getWithToken("/api/records/" + id(original), token));
        assertThat((String) JsonPath.read(again, "$.caseRef")).isEqualTo(oldCase);      // original untouched
        assertThat((Boolean) JsonPath.read(again, "$.amended")).isTrue();

        // The search shows the newest entry by default, and both on request.
        String latest = body(getWithToken("/api/records?caseRef=" + oldCase, token));
        assertThat((List<String>) JsonPath.read(latest, "$.items[*].recordId")).containsExactly(id(fix));
        String all = body(getWithToken("/api/records?latestOnly=false&caseRef=" + oldCase, token));
        assertThat((List<String>) JsonPath.read(all, "$.items[*].recordId")).containsExactlyInAnyOrder(id(fix), id(original));

        // Only the newest entry can be corrected; a reason is required.
        postJson("/api/records/" + id(original) + "/corrections", token,
                "{\"reason\":\"again\",\"sampleId\":\"X\"}").andExpect(status().isConflict());
        postJson("/api/records/" + id(fix) + "/corrections", token, "{\"sampleId\":\"X\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlySupervisorsCanChangeAResult() throws Exception {
        String token = operatorToken();
        String original = submit(token);
        postJson("/api/records/" + id(original) + "/corrections", token,
                "{\"reason\":\"I think it's negative\",\"result\":\"NEGATIVE\"}").andExpect(status().isForbidden());

        String fix = body(postJson("/api/records/" + id(original) + "/corrections", supervisorToken(),
                "{\"reason\":\"Photo shows glare; confirmed negative in lab\",\"result\":\"NEGATIVE\"}")
                .andExpect(status().isCreated()));
        assertThat((String) JsonPath.read(fix, "$.resultSource")).isEqualTo("MANUAL");
        assertThat((String) JsonPath.read(fix, "$.result")).isEqualTo("NEGATIVE");
    }

    // -------------------------------------------------------- offline mode

    @Test
    void theSameTestSentAgainIsSavedOnlyOnce() throws Exception {
        String token = operatorToken();
        Map<String, String> sameId = Map.of("clientTestId", "\"" + UUID.randomUUID() + "\"");
        String first = submit(token, sameId);
        long entries = count();
        assertThat(id(submit(token, sameId))).isEqualTo(id(first));
        assertThat(count()).isEqualTo(entries);

        // Someone else can't use the id to read this test.
        submitRaw(operatorToken(), jpeg(), data(sameId)).andExpect(status().isConflict());
    }

    @Test
    void theSameTestSentTwiceAtOnceIsSavedOnlyOnce() throws Exception {
        String token = operatorToken();
        Map<String, String> sameId = Map.of("clientTestId", "\"" + UUID.randomUUID() + "\"");
        long entries = count();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var sends = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int i = 0; i < 4; i++) {
                sends.add(pool.submit(() -> id(submit(token, sameId))));
            }
            Set<String> ids = new java.util.HashSet<>();
            for (var s : sends) {
                ids.add(s.get());
            }
            assertThat(ids).hasSize(1);
        }
        assertThat(count()).isEqualTo(entries + 1);
    }

    @Test
    void aLateUploadIsJudgedByTheDayOfTheTest() throws Exception {
        String token = operatorToken();
        Instant now = Instant.now();
        Instant taken = now.minus(java.time.Duration.ofDays(3));
        String expiredYesterday = "\"" + java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1) + "\"";
        submit(token, Map.of("kitExpiryDate", expiredYesterday,
                "tReagentAdded", "\"" + taken.minusSeconds(30) + "\"", "captureTimestamp", "\"" + taken + "\""));
        // The same kit used today is refused.
        submitRaw(token, jpeg(), data(Map.of("kitExpiryDate", expiredYesterday))).andExpect(status().isBadRequest());
    }

    // ----------------------------------------------------- names and paging

    @Test
    void historyNamesWhoDidWhatWithoutTouchingTheSignedRecord() throws Exception {
        String token = operatorToken();
        String original = submit(token);
        String fix = body(postJson("/api/records/" + id(original) + "/corrections", supervisorToken(),
                "{\"reason\":\"Seal misread\",\"sampleId\":\"SEAL-8\"}").andExpect(status().isCreated()));

        String history = body(getWithToken("/api/records/" + id(fix) + "/history", token));
        assertThat((List<String>) JsonPath.read(history, "$.entries[*].operatorName"))
                .containsExactly("Test OPERATOR", "Test SUPERVISOR");
        assertThat((List<String>) JsonPath.read(history, "$.entries[*].testedByName"))
                .containsExactly("Test OPERATOR", "Test OPERATOR");
        String check = body(getWithToken("/api/records/" + id(fix) + "/verify", supervisorToken()));
        assertThat((Boolean) JsonPath.read(check, "$.ok")).isTrue();
    }

    @Test
    void searchSaysWhetherThereIsAnotherPage() throws Exception {
        String token = operatorToken();              // a new operator sees only these three
        for (int i = 0; i < 3; i++) {
            submit(token);
        }
        String first = body(getWithToken("/api/records?size=2", token));
        assertThat((List<?>) JsonPath.read(first, "$.items")).hasSize(2);
        assertThat((Boolean) JsonPath.read(first, "$.hasMore")).isTrue();
        String second = body(getWithToken("/api/records?size=2&page=1", token));
        assertThat((List<?>) JsonPath.read(second, "$.items")).hasSize(1);
        assertThat((Boolean) JsonPath.read(second, "$.hasMore")).isFalse();
        String exact = body(getWithToken("/api/records?size=3", token));
        assertThat((Boolean) JsonPath.read(exact, "$.hasMore")).isFalse();
    }

    // --------------------------------------------------------------- access

    @Test
    void operatorsSeeOnlyTheirOwnTests() throws Exception {
        String alice = operatorToken();
        String bob = operatorToken();
        String test = submit(alice);
        String caseRef = JsonPath.read(test, "$.caseRef");

        getWithToken("/api/records/" + id(test), bob).andExpect(status().isNotFound());
        getWithToken("/api/records/" + id(test) + "/image", bob).andExpect(status().isNotFound());
        assertThat((List<?>) JsonPath.read(body(getWithToken("/api/records?caseRef=" + caseRef, bob)), "$.items")).isEmpty();
        assertThat((List<?>) JsonPath.read(body(getWithToken("/api/records?caseRef=" + caseRef, alice)), "$.items")).hasSize(1);
        assertThat((List<?>) JsonPath.read(body(getWithToken("/api/records?caseRef=" + caseRef, supervisorToken())), "$.items")).hasSize(1);
    }

    @Test
    void thePhotoComesBackByteForByte() throws Exception {
        String token = operatorToken();
        byte[] photo = jpeg();
        String r = body(submitRaw(token, photo, data(Map.of())).andExpect(status().isCreated()));
        byte[] back = getWithToken("/api/records/" + id(r) + "/image", token)
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-SHA256", Canonical.sha256Hex(photo)))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(back).isEqualTo(photo);
    }
}
