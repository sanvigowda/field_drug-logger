package com.fielddruglogger.records;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fielddruglogger.profiles.Profile;
import com.fielddruglogger.profiles.ProfileMode;
import com.fielddruglogger.profiles.ProfileRepository;
import com.fielddruglogger.profiles.ProfileService;
import com.fielddruglogger.security.CurrentUser;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Submitting a test: check -> hash the photo -> CV result -> chain + sign + save.
 *
 * If the CV service is down, the test is STILL saved (signed, with result
 * PENDING and the reason), and queued; PendingAnalysisWorker adds the result
 * as a separate ANALYSIS entry once the service is back.
 */
@Service
public class TestSubmissionService {

    public static final int MAX_PHOTO_BYTES = 15 * 1024 * 1024;
    private static final Set<String> MANUAL_RESULTS = Set.of("POSITIVE", "NEGATIVE", "INCONCLUSIVE", "INVALID");
    /** Allowed difference when the phone says the photo was taken after it was sent. */
    private static final Duration CLOCK_TOLERANCE = Duration.ofSeconds(5);

    private final ProfileRepository profiles;
    private final CvClient cv;
    private final ChainWriter chain;
    private final RecordRepository records;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public TestSubmissionService(ProfileRepository profiles, CvClient cv, ChainWriter chain,
                                 RecordRepository records, PlatformTransactionManager txManager, ObjectMapper json) {
        this.profiles = profiles;
        this.cv = cv;
        this.chain = chain;
        this.records = records;
        this.tx = new TransactionTemplate(txManager);
        this.json = json;
    }

    /** What the app sends with the photo. Times are from the phone's clock. */
    public record NewTest(
            String profileId, String kitBatchNo, LocalDate kitExpiryDate,
            String caseRef, String sampleId, String sampleMatrix,
            Instant tReagentAdded, Instant captureTimestamp, Instant deviceSentAt,
            Double gpsLat, Double gpsLng, Double gpsAccuracyM,
            JsonNode deviceInfo, JsonNode roiHint,
            String manualResult, String manualClass,
            UUID clientTestId) {
    }

    /**
     * Saves a test once. If the phone sends the same test again (it never got
     * our first answer), the record that was already saved is returned.
     */
    public TestRecord submit(CurrentUser me, NewTest in, byte[] photo) {
        Optional<TestRecord> saved = alreadySaved(me, in);
        if (saved.isPresent()) {
            return saved.get();
        }
        try {
            return save(me, in, photo);
        } catch (DuplicateKeyException e) {
            // The same test arrived twice at the same moment; the other one was saved.
            return alreadySaved(me, in).orElseThrow(() -> e);
        }
    }

    private Optional<TestRecord> alreadySaved(CurrentUser me, NewTest in) {
        if (in.clientTestId() == null) {
            return Optional.empty();
        }
        Optional<TestRecord> found = records.findByClientTestId(in.clientTestId());
        if (found.isPresent() && !found.get().operatorId.equals(me.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This test id is already in use");
        }
        return found;
    }

    private TestRecord save(CurrentUser me, NewTest in, byte[] photo) {
        // ---- 1. check the input (nothing is saved if anything is wrong)
        String contentType = ImageType.detect(photo);
        if (photo.length > MAX_PHOTO_BYTES) {
            throw bad("Photo is larger than 15 MB");
        }
        require(in.kitBatchNo(), "kitBatchNo");
        require(in.caseRef(), "caseRef");
        require(in.sampleId(), "sampleId");
        require(in.sampleMatrix(), "sampleMatrix");
        if (in.kitExpiryDate() == null) {
            throw bad("kitExpiryDate is required");
        }
        if (in.kitExpiryDate().isBefore(testDate(in))) {
            throw bad("The kit expired on " + in.kitExpiryDate() + ". Use an in-date kit.");
        }
        Profile profile = profiles.findCurrent(ProfileService.normalizeId(in.profileId()))
                .orElseThrow(() -> bad("No enabled profile " + in.profileId()));
        checkTimes(in);
        checkGps(in);
        checkRoiHint(in.roiHint());

        // ---- 2. the photo's fingerprint, of the exact bytes received
        TestRecord r = new TestRecord();
        r.entryType = TestRecord.TEST;
        r.operatorId = me.id();                       // from the login, never from the form
        r.profileId = profile.profileId();
        r.profileVersion = profile.version();
        r.profileHash = profile.profileHash();
        r.kitBatchNo = in.kitBatchNo().trim();
        r.kitExpiryDate = in.kitExpiryDate();
        r.caseRef = in.caseRef().trim();
        r.sampleId = in.sampleId().trim();
        r.sampleMatrix = in.sampleMatrix().trim();
        r.tReagentAdded = in.tReagentAdded();
        r.captureTimestamp = in.captureTimestamp();
        r.gpsLat = in.gpsLat();
        r.gpsLng = in.gpsLng();
        r.gpsAccuracyM = in.gpsAccuracyM() == null ? null : in.gpsAccuracyM().floatValue();
        r.deviceInfo = deviceInfo(in);
        r.roiHint = in.roiHint();
        r.sha256OriginalImage = Canonical.sha256Hex(photo);

        // ---- 3. the result
        String pendingError = null;
        if (profile.mode() == ProfileMode.INSTRUMENT) {
            if (in.manualResult() == null || !MANUAL_RESULTS.contains(in.manualResult())) {
                throw bad("This profile's result is entered by hand: manualResult must be one of " + MANUAL_RESULTS);
            }
            r.resultSource = "MANUAL";
            r.result = in.manualResult();
            r.resultClass = blankToNull(in.manualClass());
        } else {
            if (in.manualResult() != null) {
                throw bad("This profile is read by the CV service; manualResult isn't allowed");
            }
            r.resultSource = "CV";
            try {
                applyCvResult(r, cv.analyze(profile, photo, elapsedSeconds(in), in.roiHint()));
            } catch (CvClient.CvRejectedException e) {
                throw bad("The photo couldn't be analysed: " + e.getMessage());
            } catch (CvClient.CvUnavailableException e) {
                pendingError = e.getMessage();
                r.result = TestRecord.PENDING;
                r.reasonCode = "CV_UNAVAILABLE";
                ObjectNode note = json.createObjectNode();
                note.put("status", "CV_UNAVAILABLE");
                note.put("error", e.getMessage());
                note.put("note", "Saved and queued; the result is added automatically when the CV service is back.");
                r.cvOutput = note;
            }
        }

        // ---- 4. chain, sign, save (one transaction), and queue if pending
        String error = pendingError;
        return tx.execute(status -> {
            TestRecord saved = chain.append(r, new ChainWriter.Photo(contentType, photo));
            if (error != null) {
                records.queuePending(saved.recordId, error);
            }
            if (in.clientTestId() != null) {
                records.insertSubmission(in.clientTestId(), saved.recordId);
            }
            return saved;
        });
    }

    /** Copies the CV verdict into an entry (used here and by the retry worker). */
    static void applyCvResult(TestRecord r, JsonNode cvOut) {
        r.result = cvOut.path("result").asString();
        r.resultClass = cvOut.path("class").isString() ? cvOut.path("class").asString() : null;
        r.confidence = cvOut.path("confidence").isNumber() ? (float) cvOut.path("confidence").doubleValue() : null;
        r.reasonCode = cvOut.path("reason_code").isString() ? cvOut.path("reason_code").asString() : null;
        r.cvOutput = cvOut;
    }

    /** Seconds from "reagent added" to the photo, both from the phone's clock. */
    static Double elapsedSeconds(TestRecord r) {
        if (r.tReagentAdded == null || r.captureTimestamp == null) {
            return null;
        }
        return Duration.between(r.tReagentAdded, r.captureTimestamp).toMillis() / 1000.0;
    }

    private static Double elapsedSeconds(NewTest in) {
        if (in.tReagentAdded() == null || in.captureTimestamp() == null) {
            return null;
        }
        return Duration.between(in.tReagentAdded(), in.captureTimestamp()).toMillis() / 1000.0;
    }

    /**
     * The phone's clock may be wrong, but DIFFERENCES between its own
     * timestamps are reliable. So we only reject impossible orders, and record
     * the upload delay and the clock offset for the reviewer.
     */
    private static void checkTimes(NewTest in) {
        if (in.tReagentAdded() != null && in.captureTimestamp() != null
                && in.captureTimestamp().isBefore(in.tReagentAdded())) {
            throw bad("captureTimestamp is before tReagentAdded");
        }
        if (in.captureTimestamp() != null && in.deviceSentAt() != null
                && in.captureTimestamp().isAfter(in.deviceSentAt().plus(CLOCK_TOLERANCE))) {
            throw bad("captureTimestamp is after deviceSentAt");
        }
    }

    private ObjectNode deviceInfo(NewTest in) {
        ObjectNode info = json.createObjectNode();
        info.set("client", in.deviceInfo());
        if (in.deviceSentAt() != null) {
            // Positive = the phone's clock is behind the server's.
            info.put("clock_offset_s", Duration.between(in.deviceSentAt(), Instant.now()).toSeconds());
            if (in.captureTimestamp() != null) {
                info.put("upload_delay_s", Duration.between(in.captureTimestamp(), in.deviceSentAt()).toSeconds());
            }
        }
        return info;
    }

    /**
     * The day the test was done (UTC). A test made with no signal may arrive
     * days later, and what matters is whether the kit was in date when it was
     * used. Counted back from the server's clock, so a wrong phone clock
     * doesn't matter.
     */
    private static LocalDate testDate(NewTest in) {
        Duration delay = in.captureTimestamp() == null || in.deviceSentAt() == null
                ? Duration.ZERO : Duration.between(in.captureTimestamp(), in.deviceSentAt());
        return LocalDate.ofInstant(Instant.now().minus(delay.isNegative() ? Duration.ZERO : delay), ZoneOffset.UTC);
    }

    private static void checkGps(NewTest in) {
        if ((in.gpsLat() == null) != (in.gpsLng() == null)) {
            throw bad("gpsLat and gpsLng must be sent together");
        }
        if (in.gpsLat() != null && (Math.abs(in.gpsLat()) > 90 || Math.abs(in.gpsLng()) > 180)) {
            throw bad("GPS position is out of range");
        }
        if (in.gpsAccuracyM() != null && in.gpsAccuracyM() < 0) {
            throw bad("gpsAccuracyM can't be negative");
        }
    }

    private static void checkRoiHint(JsonNode hint) {
        if (hint == null || hint.isNull()) {
            return;
        }
        for (String k : new String[] {"x", "y", "w", "h"}) {
            JsonNode v = hint.path(k);
            if (!v.isNumber() || v.doubleValue() < 0 || v.doubleValue() > 1) {
                throw bad("roiHint needs x, y, w, h as fractions 0..1 of the photo");
            }
        }
        if (hint.size() != 4) {
            throw bad("roiHint has only x, y, w, h");
        }
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw bad(name + " is required");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
