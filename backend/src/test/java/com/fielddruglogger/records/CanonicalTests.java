package com.fielddruglogger.records;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The canonical form must give the same bytes however the same data was written. */
class CanonicalTests {

    private final ObjectMapper json = JsonMapper.builder().build();

    private TestRecord record() {
        TestRecord r = new TestRecord();
        r.recordId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        r.seq = 7;
        r.serverTimestamp = Instant.parse("2026-12-06T10:15:30.123456789Z");
        r.kitExpiryDate = LocalDate.of(2027, 1, 31);
        r.caseRef = "FIR \"12\"/2026\nline 2";
        r.confidence = 0.82f;
        r.gpsLat = 12.971599;
        return r;
    }

    @Test
    void jsonKeyOrderAndNumberSpellingDontMatter() {
        TestRecord a = record();
        TestRecord b = record();
        a.cvOutput = json.readTree("{\"b\":1.50,\"a\":{\"y\":[1.0,2],\"x\":\"s\"},\"c\":1e-5}");
        b.cvOutput = json.readTree("{\"a\":{\"x\":\"s\",\"y\":[1,2.00]},\"c\":0.00001,\"b\":1.5}");
        assertThat(Canonical.of(a)).isEqualTo(Canonical.of(b));
    }

    @Test
    void timestampsAreCutToMicrosecondsLikePostgres() {
        TestRecord a = record();
        TestRecord b = record();
        b.serverTimestamp = Instant.parse("2026-12-06T10:15:30.123456Z");
        assertThat(Canonical.of(a)).isEqualTo(Canonical.of(b)).contains("\"server_timestamp\":\"2026-12-06T10:15:30.123456Z\"");
    }

    @Test
    void anyChangeChangesTheHash() {
        TestRecord a = record();
        TestRecord b = record();
        b.caseRef = b.caseRef + " ";
        assertThat(Canonical.sha256Hex(Canonical.of(a))).isNotEqualTo(Canonical.sha256Hex(Canonical.of(b)));
    }

    @Test
    void stringsAreEscapedAndFloatsKeepFloatPrecision() {
        String c = Canonical.of(record());
        assertThat(c).contains("\"case_ref\":\"FIR \\\"12\\\"/2026\\nline 2\"");
        assertThat(c).contains("\"confidence\":0.82");          // not 0.8199999928474426
        assertThat(c).contains("\"gps_lat\":12.971599");
        assertThat(c).startsWith("{\"amend_reason\":null");      // keys sorted
    }
}
