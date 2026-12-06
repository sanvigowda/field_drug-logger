package com.fielddruglogger.records;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fielddruglogger.security.CurrentUser;

/**
 * Fixing a mistake (decision 12): a NEW entry that points at the one it
 * corrects and says why. The earlier entry is never changed, so the history
 * shows both, the original and the corrected version.
 *
 * The operator who ran the test may correct the details they typed in.
 * Supervisors and admins may also change the result; that's stored as
 * result_source = MANUAL, a person's judgement instead of the CV reading.
 */
@Service
public class CorrectionService {

    private static final Set<String> RESULTS = Set.of("POSITIVE", "NEGATIVE", "INCONCLUSIVE", "INVALID");

    private final RecordRepository records;
    private final RecordAccess access;
    private final ChainWriter chain;

    public CorrectionService(RecordRepository records, RecordAccess access, ChainWriter chain) {
        this.records = records;
        this.access = access;
        this.chain = chain;
    }

    public record Correction(String reason, String caseRef, String sampleId, String sampleMatrix,
                             String kitBatchNo, LocalDate kitExpiryDate, String result, String resultClass) {
    }

    @Transactional
    public TestRecord correct(CurrentUser me, UUID targetId, Correction c) {
        TestRecord target = access.load(me, targetId);
        if (c.reason() == null || c.reason().isBlank()) {
            throw TestSubmissionService.bad("A correction needs a reason");
        }
        if (!records.amendedAmong(List.of(target.recordId)).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This entry has already been corrected or analysed. Correct the newest entry of the test.");
        }

        TestRecord n = target.copyForFollowUp();
        boolean changed = false;
        changed |= set(c.caseRef(), n.caseRef, v -> n.caseRef = v);
        changed |= set(c.sampleId(), n.sampleId, v -> n.sampleId = v);
        changed |= set(c.sampleMatrix(), n.sampleMatrix, v -> n.sampleMatrix = v);
        changed |= set(c.kitBatchNo(), n.kitBatchNo, v -> n.kitBatchNo = v);
        if (c.kitExpiryDate() != null && !c.kitExpiryDate().equals(n.kitExpiryDate)) {
            n.kitExpiryDate = c.kitExpiryDate();
            changed = true;
        }
        if (c.result() != null) {
            if (!RecordAccess.seesEverything(me)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only a supervisor or admin can change a result");
            }
            if (!RESULTS.contains(c.result())) {
                throw TestSubmissionService.bad("result must be one of " + RESULTS);
            }
            n.result = c.result();
            n.resultClass = c.resultClass() == null || c.resultClass().isBlank() ? null : c.resultClass().trim();
            n.resultSource = "MANUAL";
            n.confidence = null;
            n.reasonCode = null;
            changed = true;
        }
        if (!changed) {
            throw TestSubmissionService.bad("Nothing to correct: send at least one changed field");
        }

        n.entryType = TestRecord.CORRECTION;
        n.operatorId = me.id();                 // who made THIS correction
        n.amendsRecordId = target.recordId;
        n.amendReason = c.reason().trim();
        return chain.append(n, null);
    }

    private static boolean set(String newValue, String old, java.util.function.Consumer<String> setter) {
        if (newValue == null || newValue.isBlank() || newValue.trim().equals(old)) {
            return false;
        }
        setter.accept(newValue.trim());
        return true;
    }
}
