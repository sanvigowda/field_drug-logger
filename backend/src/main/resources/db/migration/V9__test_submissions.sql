-- Step 7, piece 4 (offline mode): a test is never saved twice.
--
-- The phone gives every test its own id before sending it. If the signal
-- drops after the server saved the test but before the phone got the answer,
-- the phone sends it again; this table lets the server recognise it and
-- return the record it already has. Without it, the retry would add a second
-- entry to the chain, which can never be deleted.
--
-- Kept apart from test_records on purpose: it is delivery bookkeeping, not
-- evidence, so the signed entries and their canonical form don't change.
CREATE TABLE test_submissions (
    client_test_id  uuid        PRIMARY KEY,
    record_id       uuid        NOT NULL UNIQUE REFERENCES test_records (record_id),
    received_at     timestamptz NOT NULL DEFAULT now()
);

GRANT SELECT, INSERT ON test_submissions TO ${app_user};
