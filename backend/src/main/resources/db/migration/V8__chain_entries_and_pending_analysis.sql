-- Step 6: what the chain needs beyond Step 1's columns.

-- 1. Entry types. Every row in test_records is one ENTRY in the chain:
--      TEST        an operator submitted a test (has the photo in test_images)
--      CORRECTION  someone fixed an earlier entry (amends_record_id + reason)
--      ANALYSIS    the CV result for a test that was saved while the CV
--                  service was down (amends the PENDING entry)
--    Earlier entries are never changed; the history shows all of them.
ALTER TABLE test_records
    ADD COLUMN entry_type text NOT NULL DEFAULT 'TEST'
        CHECK (entry_type IN ('TEST', 'CORRECTION', 'ANALYSIS')),
    -- The original TEST entry this one belongs to (itself for a TEST).
    -- Lets history and "operators see their own tests" be one simple query.
    -- Set by the backend on every insert (nullable only because Step 1's
    -- constraint tests insert bare rows).
    ADD COLUMN root_record_id uuid REFERENCES test_records (record_id),
    -- The read area the operator marked on the photo, if any. It affects the
    -- result, so it's stored (and hashed) to make the result reproducible.
    ADD COLUMN roi_hint jsonb;

CREATE INDEX test_records_root_idx ON test_records (root_record_id);

-- 2. PENDING: saved while the CV service was down; an ANALYSIS entry follows.
ALTER TABLE test_records DROP CONSTRAINT test_records_result_check;
ALTER TABLE test_records ADD CONSTRAINT test_records_result_check
    CHECK (result IN ('POSITIVE', 'NEGATIVE', 'INCONCLUSIVE', 'INVALID', 'PENDING'));
ALTER TABLE test_records DROP CONSTRAINT test_records_reason_code_check;
ALTER TABLE test_records ADD CONSTRAINT test_records_reason_code_check
    CHECK (reason_code IN ('TIMING', 'CALIBRATION', 'NO_CLEAR_MATCH', 'INVALID_CONTROL', 'CV_UNAVAILABLE'));

-- 3. The retry queue for PENDING tests. This is working state, not evidence:
--    it may be updated (attempt counts), and everything that matters ends up
--    in the signed ANALYSIS entry when the retry succeeds.
CREATE TABLE pending_analysis (
    record_id            uuid        PRIMARY KEY REFERENCES test_records (record_id),
    queued_at            timestamptz NOT NULL DEFAULT now(),
    attempts             integer     NOT NULL DEFAULT 0,
    last_attempt_at      timestamptz,
    last_error           text,
    -- Set when finished: the ANALYSIS entry, or null + a note if a person
    -- corrected the test by hand first.
    completed_at         timestamptz,
    completed_record_id  uuid        REFERENCES test_records (record_id),
    completion_note      text
);

GRANT SELECT, INSERT ON pending_analysis TO ${app_user};
GRANT UPDATE (attempts, last_attempt_at, last_error, completed_at, completed_record_id, completion_note)
    ON pending_analysis TO ${app_user};
