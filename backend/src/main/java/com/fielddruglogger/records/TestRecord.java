package com.fielddruglogger.records;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * One entry in the chain: a row of test_records.
 *
 * A plain mutable class on purpose: an entry is built up step by step
 * (input -> CV result -> chain position -> hash -> signature), and once it's
 * signed and saved it is never changed again (the database enforces that).
 * Field names match the columns; see V3 and V8 for what each one means.
 */
public class TestRecord {

    public static final String TEST = "TEST";
    public static final String CORRECTION = "CORRECTION";
    public static final String ANALYSIS = "ANALYSIS";
    public static final String PENDING = "PENDING";

    // Server-assigned
    public UUID recordId;
    public long seq;
    public Instant serverTimestamp;
    public UUID operatorId;            // who created THIS entry (from the login)
    public String entryType;
    public UUID rootRecordId;          // the original TEST entry

    // Operator-entered
    public String profileId;
    public int profileVersion;
    public String profileHash;
    public String kitBatchNo;
    public LocalDate kitExpiryDate;
    public String caseRef;
    public String sampleId;
    public String sampleMatrix;
    public Instant tReagentAdded;

    // Device-captured (stored, not trusted)
    public Instant captureTimestamp;
    public Double gpsLat;
    public Double gpsLng;
    public Float gpsAccuracyM;
    public JsonNode deviceInfo;
    public JsonNode roiHint;

    // Derived
    public String sha256OriginalImage;
    public String resultSource;        // CV or MANUAL
    public String result;
    public String resultClass;
    public Float confidence;
    public String reasonCode;
    public JsonNode cvOutput;

    // Corrections / follow-ups
    public UUID amendsRecordId;
    public String amendReason;

    // Tamper evidence
    public String prevHash;
    public String recordHash;
    public String signature;
    public String keyId;

    /** A copy to base a CORRECTION or ANALYSIS entry on (chain fields are reset). */
    public TestRecord copyForFollowUp() {
        TestRecord c = new TestRecord();
        c.profileId = profileId;
        c.profileVersion = profileVersion;
        c.profileHash = profileHash;
        c.kitBatchNo = kitBatchNo;
        c.kitExpiryDate = kitExpiryDate;
        c.caseRef = caseRef;
        c.sampleId = sampleId;
        c.sampleMatrix = sampleMatrix;
        c.tReagentAdded = tReagentAdded;
        c.captureTimestamp = captureTimestamp;
        c.gpsLat = gpsLat;
        c.gpsLng = gpsLng;
        c.gpsAccuracyM = gpsAccuracyM;
        c.deviceInfo = deviceInfo;
        c.roiHint = roiHint;
        c.sha256OriginalImage = sha256OriginalImage;
        c.resultSource = resultSource;
        c.result = result;
        c.resultClass = resultClass;
        c.confidence = confidence;
        c.reasonCode = reasonCode;
        c.cvOutput = cvOutput;
        c.rootRecordId = rootRecordId;
        return c;
    }
}
