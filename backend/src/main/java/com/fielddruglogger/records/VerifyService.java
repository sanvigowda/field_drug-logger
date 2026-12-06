package com.fielddruglogger.records;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

/**
 * Checks the chain. For every entry:
 *   1. seq follows the previous one             (a gap = an entry was removed)
 *   2. prev_hash = previous entry's record_hash (removed / inserted / reordered)
 *   3. recomputed hash = stored record_hash     (contents changed)
 *   4. the signature is valid for that hash     (hash recomputed by someone without the key)
 *   5. TEST entries: the stored photo re-hashes to sha256_original_image (photo swapped)
 *
 * It doesn't stop at the first problem; it lists them (up to 100).
 */
@Service
public class VerifyService {

    private static final int PAGE = 500;
    private static final int MAX_PROBLEMS = 100;

    private final RecordRepository records;
    private final SigningKeys keys;

    public VerifyService(RecordRepository records, SigningKeys keys) {
        this.records = records;
        this.keys = keys;
    }

    public record Problem(long seq, UUID recordId, String check, String detail) {
    }

    public record Report(boolean ok, long fromSeq, long entriesChecked, Long headSeq, String headHash,
                         List<Problem> problems) {
    }

    /** The chain from fromSeq to the end (fromSeq = 1: everything). */
    public Report verifyChain(long fromSeq) {
        List<Problem> problems = new ArrayList<>();
        String expectedPrev = previousHash(fromSeq, problems);
        long expectedSeq = fromSeq;
        long checked = 0;
        TestRecord last = null;

        for (List<TestRecord> page = records.pageFromSeq(fromSeq, PAGE); !page.isEmpty();
             page = records.pageFromSeq(last.seq + 1, PAGE)) {
            for (TestRecord r : page) {
                if (r.seq != expectedSeq) {
                    add(problems, r, "seq", "expected seq " + expectedSeq + " but found " + r.seq
                            + ": entries are missing");
                }
                if (expectedPrev != null && !expectedPrev.equals(r.prevHash)) {
                    add(problems, r, "link", "prev_hash doesn't match the previous entry's record_hash: "
                            + "an entry before this one was removed, inserted or changed");
                }
                checkEntry(r, problems);
                expectedPrev = r.recordHash;     // the STORED hash, so one bad entry doesn't flag all after it
                expectedSeq = r.seq + 1;
                last = r;
                checked++;
            }
        }
        return new Report(problems.isEmpty(), fromSeq, checked,
                last == null ? null : last.seq, last == null ? null : last.recordHash, problems);
    }

    /** One entry: its own hash, signature, photo, and its link to the entry before it. */
    public Report verifyEntry(TestRecord r) {
        List<Problem> problems = new ArrayList<>();
        String expectedPrev = previousHash(r.seq, problems);
        if (expectedPrev != null && !expectedPrev.equals(r.prevHash)) {
            add(problems, r, "link", "prev_hash doesn't match the previous entry's record_hash");
        }
        checkEntry(r, problems);
        return new Report(problems.isEmpty(), r.seq, 1, r.seq, r.recordHash, problems);
    }

    private void checkEntry(TestRecord r, List<Problem> problems) {
        String recomputed = Canonical.sha256Hex(Canonical.of(r));
        if (!recomputed.equals(r.recordHash)) {
            add(problems, r, "hash", "contents changed: the recomputed hash differs from the stored record_hash");
        }
        if (!keys.verify(r.keyId, r.recordHash, r.signature)) {
            add(problems, r, "signature", "signature is not valid for this record_hash (key " + r.keyId + ")");
        }
        if (TestRecord.TEST.equals(r.entryType)) {
            var image = records.image(r.recordId);
            if (image.isEmpty()) {
                add(problems, r, "photo", "the photo is missing");
            } else if (!Canonical.sha256Hex(image.get().data()).equals(r.sha256OriginalImage)) {
                add(problems, r, "photo", "the stored photo doesn't match sha256_original_image");
            }
        }
    }

    /** The record_hash the entry at `seq` must point back to (64 zeros for seq 1). */
    private String previousHash(long seq, List<Problem> problems) {
        if (seq <= 1) {
            return Canonical.GENESIS_HASH;
        }
        return records.findBySeq(seq - 1).map(p -> p.recordHash).orElseGet(() -> {
            problems.add(new Problem(seq - 1, null, "seq", "entry seq " + (seq - 1) + " is missing"));
            return null;
        });
    }

    private static void add(List<Problem> problems, TestRecord r, String check, String detail) {
        if (problems.size() < MAX_PROBLEMS) {
            problems.add(new Problem(r.seq, r.recordId, check, detail));
        }
    }
}
