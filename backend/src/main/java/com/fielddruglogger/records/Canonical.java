package com.fielddruglogger.records;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * The CANONICAL FORM of an entry: the exact bytes that get hashed.
 *
 * To check a hash years later, the stored entry must turn back into exactly
 * the same bytes. Small differences would break that, so the rules are strict:
 *
 *  - JSON with keys sorted alphabetically at every level, no spaces
 *    (Postgres reorders keys inside jsonb columns, so order can't be trusted)
 *  - timestamps: UTC, exactly 6 decimals (Postgres keeps microseconds;
 *    Java has nanoseconds, so values are cut to microseconds BEFORE saving)
 *  - numbers: plain decimal, no trailing zeros ("0.10" and "0.1" -> "0.1",
 *    "1.0" -> "1"), so it doesn't matter how a number was written
 *  - `real` columns (confidence, GPS accuracy) as float, the precision the
 *    database keeps
 *
 * The first field, "format", names these rules; a future change of rules
 * would get a new name, and old entries would still be checked with the old ones.
 */
public final class Canonical {

    public static final String FORMAT = "fdl-entry-v1";
    public static final String GENESIS_HASH = "0".repeat(64);

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

    private Canonical() {
    }

    /** Cut to what Postgres stores, so the hashed value equals the saved value. */
    public static Instant micros(Instant t) {
        return t == null ? null : t.truncatedTo(ChronoUnit.MICROS);
    }

    /** Everything that is hashed: all fields except record_hash and signature. */
    public static String of(TestRecord r) {
        Map<String, Object> m = new TreeMap<>();
        m.put("format", FORMAT);
        m.put("record_id", r.recordId);
        m.put("seq", r.seq);
        m.put("server_timestamp", r.serverTimestamp);
        m.put("operator_id", r.operatorId);
        m.put("entry_type", r.entryType);
        m.put("root_record_id", r.rootRecordId);
        m.put("profile_id", r.profileId);
        m.put("profile_version", r.profileVersion);
        m.put("profile_hash", r.profileHash);
        m.put("kit_batch_no", r.kitBatchNo);
        m.put("kit_expiry_date", r.kitExpiryDate);
        m.put("case_ref", r.caseRef);
        m.put("sample_id", r.sampleId);
        m.put("sample_matrix", r.sampleMatrix);
        m.put("t_reagent_added", r.tReagentAdded);
        m.put("capture_timestamp", r.captureTimestamp);
        m.put("gps_lat", r.gpsLat);
        m.put("gps_lng", r.gpsLng);
        m.put("gps_accuracy_m", r.gpsAccuracyM);
        m.put("device_info", r.deviceInfo);
        m.put("roi_hint", r.roiHint);
        m.put("sha256_original_image", r.sha256OriginalImage);
        m.put("result_source", r.resultSource);
        m.put("result", r.result);
        m.put("result_class", r.resultClass);
        m.put("confidence", r.confidence);
        m.put("reason_code", r.reasonCode);
        m.put("cv_output", r.cvOutput);
        m.put("amends_record_id", r.amendsRecordId);
        m.put("amend_reason", r.amendReason);
        m.put("prev_hash", r.prevHash);
        m.put("key_id", r.keyId);
        StringBuilder sb = new StringBuilder();
        write(sb, m);
        return sb.toString();
    }

    public static String sha256Hex(String canonical) {
        return sha256Hex(canonical.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // every Java has SHA-256
        }
    }

    // ------------------------------------------------------------- writer

    private static void write(StringBuilder sb, Object v) {
        switch (v) {
            case null -> sb.append("null");
            case String s -> string(sb, s);
            case Boolean b -> sb.append(b);
            case Integer i -> sb.append(i);
            case Long l -> sb.append(l);
            case Float f -> sb.append(plain(new BigDecimal(Float.toString(f))));
            case Double d -> sb.append(plain(BigDecimal.valueOf(d)));
            case Instant t -> string(sb, TIMESTAMP.format(micros(t)));
            case LocalDate d -> string(sb, d.toString());
            case UUID u -> string(sb, u.toString());
            case JsonNode n -> json(sb, n);
            case Map<?, ?> map -> {
                sb.append('{');
                boolean first = true;
                for (var e : new TreeMap<>(map).entrySet()) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    string(sb, (String) e.getKey());
                    sb.append(':');
                    write(sb, e.getValue());
                }
                sb.append('}');
            }
            default -> throw new IllegalArgumentException("Can't canonicalise " + v.getClass());
        }
    }

    private static void json(StringBuilder sb, JsonNode n) {
        if (n.isNull() || n.isMissingNode()) {
            sb.append("null");
        } else if (n.isObject()) {
            Map<String, Object> m = new TreeMap<>();
            for (var e : n.properties()) {
                m.put(e.getKey(), e.getValue());
            }
            write(sb, m);
        } else if (n.isArray()) {
            sb.append('[');
            boolean first = true;
            for (JsonNode item : n.values()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                json(sb, item);
            }
            sb.append(']');
        } else if (n.isString()) {
            string(sb, n.stringValue());
        } else if (n.isBoolean()) {
            sb.append(n.booleanValue());
        } else if (n.isIntegralNumber()) {
            sb.append(n.bigIntegerValue());
        } else if (n.isNumber()) {
            sb.append(plain(n.isBigDecimal() ? n.decimalValue() : BigDecimal.valueOf(n.doubleValue())));
        } else {
            throw new IllegalArgumentException("Unsupported JSON node " + n.getNodeType());
        }
    }

    private static String plain(BigDecimal d) {
        String s = d.stripTrailingZeros().toPlainString();
        return s.equals("-0") ? "0" : s;
    }

    /** JSON string with the minimal escaping JSON requires; everything else as is. */
    private static void string(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }
}
