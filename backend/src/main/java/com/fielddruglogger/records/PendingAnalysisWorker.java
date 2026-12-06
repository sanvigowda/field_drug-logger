package com.fielddruglogger.records;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fielddruglogger.profiles.Profile;
import com.fielddruglogger.profiles.ProfileRepository;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Finishes tests that were saved while the CV service was down.
 *
 * Every retry interval (30 s by default) it takes the queued tests and asks
 * the CV service again, with the same photo, the SAME profile version and
 * the same timings as the original submission. When that works, it adds an
 * ANALYSIS entry to the chain with the result and a "deferred" note: when
 * the test was received, when it was analysed, and how many attempts it took.
 * The PENDING entry stays as it was, so the history shows what happened.
 */
@Component
public class PendingAnalysisWorker {

    private static final Logger log = LoggerFactory.getLogger(PendingAnalysisWorker.class);
    private static final int BATCH = 20;

    private final RecordRepository records;
    private final ProfileRepository profiles;
    private final CvClient cv;
    private final ChainWriter chain;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public PendingAnalysisWorker(RecordRepository records, ProfileRepository profiles, CvClient cv,
                                 ChainWriter chain, PlatformTransactionManager txManager, ObjectMapper json) {
        this.records = records;
        this.profiles = profiles;
        this.cv = cv;
        this.chain = chain;
        this.tx = new TransactionTemplate(txManager);
        this.json = json;
    }

    @Scheduled(initialDelayString = "${app.cv.retry-interval}", fixedDelayString = "${app.cv.retry-interval}")
    public void scheduled() {
        int done = runOnce();
        if (done > 0) {
            log.info("Analysed {} queued test(s)", done);
        }
    }

    /** One pass over the queue. Returns how many tests were finished. */
    public synchronized int runOnce() {
        int finished = 0;
        for (RecordRepository.Pending p : records.openPending(BATCH)) {
            if (process(p)) {
                finished++;
            }
        }
        return finished;
    }

    private boolean process(RecordRepository.Pending p) {
        TestRecord pendingEntry = records.find(p.recordId()).orElseThrow();
        List<TestRecord> history = records.history(pendingEntry.rootRecordId);
        TestRecord latest = history.getLast();

        // A supervisor may already have set the result by hand: then don't override it.
        if (!TestRecord.PENDING.equals(latest.result)) {
            records.pendingDone(p.recordId(), null,
                    "Not analysed automatically: the result was entered by hand first (entry seq " + latest.seq + ")");
            return true;
        }

        TestRecord root = history.getFirst();
        Profile profile = profiles.find(root.profileId, root.profileVersion).orElseThrow();
        byte[] photo = records.image(root.recordId).orElseThrow().data();
        try {
            var cvOut = cv.analyze(profile, photo, TestSubmissionService.elapsedSeconds(root), root.roiHint);

            TestRecord n = latest.copyForFollowUp();
            TestSubmissionService.applyCvResult(n, cvOut);
            ObjectNode out = (ObjectNode) cvOut.deepCopy();
            ObjectNode deferred = json.createObjectNode();
            deferred.put("received_at", root.serverTimestamp.toString());
            deferred.put("analysed_at", Instant.now().toString());
            deferred.put("attempts", p.attempts() + 1);
            deferred.put("last_error", p.lastError());
            out.set("deferred", deferred);
            n.cvOutput = out;
            n.resultSource = "CV";
            n.entryType = TestRecord.ANALYSIS;
            n.operatorId = root.operatorId;        // done on behalf of the operator who ran the test
            n.amendsRecordId = latest.recordId;
            n.amendReason = "Automatic analysis: the CV service was unavailable when the test was received";

            tx.executeWithoutResult(s -> {
                TestRecord saved = chain.append(n, null);
                records.pendingDone(p.recordId(), saved.recordId, "Analysed after " + (p.attempts() + 1) + " attempt(s)");
            });
            return true;
        } catch (CvClient.CvUnavailableException e) {
            records.pendingFailed(p.recordId(), e.getMessage());
            return false;
        } catch (CvClient.CvRejectedException e) {
            // Retrying won't help; leave it PENDING for a supervisor to decide.
            records.pendingDone(p.recordId(), null, "CV service refused the photo: " + e.getMessage()
                    + ". A supervisor must enter the result as a correction.");
            return true;
        }
    }
}
