-- One row per field test. Append-only (guards in V4), hash-chained and signed
-- (filled in by the backend in Step 6).

CREATE TABLE test_records (
    -- Server-assigned ----------------------------------------------------
    record_id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Position in the hash chain: 1, 2, 3, ... UNIQUE means two records can
    -- never claim the same place, so the chain can't fork (decision 13).
    seq               bigint      NOT NULL UNIQUE CHECK (seq >= 1),
    -- The authoritative time (decision 4).
    server_timestamp  timestamptz NOT NULL DEFAULT now(),
    operator_id       uuid        NOT NULL REFERENCES users (id),

    -- Operator-entered ---------------------------------------------------
    profile_id        text        NOT NULL,
    profile_version   integer     NOT NULL,
    profile_hash      char(64)    NOT NULL,
    kit_batch_no      text        NOT NULL,
    kit_expiry_date   date        NOT NULL,
    case_ref          text        NOT NULL,     -- FIR / seizure memo / panchnama
    sample_id         text        NOT NULL,     -- seal mark
    sample_matrix     text        NOT NULL,     -- powder, plant material, urine, ...
    t_reagent_added   timestamptz,              -- read timer start (null for instruments)

    -- Device-captured (stored, but not trusted) --------------------------
    capture_timestamp timestamptz,
    gps_lat           double precision CHECK (gps_lat BETWEEN -90 AND 90),
    gps_lng           double precision CHECK (gps_lng BETWEEN -180 AND 180),
    gps_accuracy_m    real             CHECK (gps_accuracy_m >= 0),
    device_info       jsonb,

    -- Derived -------------------------------------------------------------
    sha256_original_image char(64) NOT NULL
                          CHECK (sha256_original_image ~ '^[0-9a-f]{64}$'),
    result_source     text        NOT NULL CHECK (result_source IN ('CV', 'MANUAL')),
    result            text        NOT NULL
                      CHECK (result IN ('POSITIVE', 'NEGATIVE', 'INCONCLUSIVE', 'INVALID')),
    result_class      text,                     -- e.g. OPIATE, CANNABIS
    confidence        real        CHECK (confidence BETWEEN 0 AND 1),
    reason_code       text
                      CHECK (reason_code IN ('TIMING', 'CALIBRATION', 'NO_CLEAR_MATCH', 'INVALID_CONTROL')),
    cv_output         jsonb,                    -- full CV response (roi_lab, distances, panels...)

    -- Corrections (decision 12): a fix is a NEW record pointing at the old one.
    amends_record_id  uuid        REFERENCES test_records (record_id),
    amend_reason      text,

    -- Tamper evidence (Step 6) --------------------------------------------
    prev_hash         char(64)    NOT NULL CHECK (prev_hash ~ '^[0-9a-f]{64}$'),
    record_hash       char(64)    NOT NULL UNIQUE CHECK (record_hash ~ '^[0-9a-f]{64}$'),
    signature         text        NOT NULL,     -- Ed25519, base64
    key_id            text        NOT NULL,     -- which signing key was used

    -- The profile version AND its hash must exist together in test_profiles.
    CONSTRAINT record_profile_version_and_hash_exist
        FOREIGN KEY (profile_id, profile_version, profile_hash)
        REFERENCES test_profiles (profile_id, version, profile_hash),
    -- A correction must say why; an ordinary record has no reason.
    CONSTRAINT correction_needs_reason
        CHECK ((amends_record_id IS NULL) = (amend_reason IS NULL)),
    -- GPS is optional (permission can be denied) but never half-filled.
    CONSTRAINT gps_both_or_neither
        CHECK ((gps_lat IS NULL) = (gps_lng IS NULL)),
    -- Needed so test_images can check its hash against this record (below).
    UNIQUE (record_id, sha256_original_image)
);

-- Indexes for the history search screen (Step 7).
CREATE INDEX test_records_server_timestamp_idx ON test_records (server_timestamp DESC);
CREATE INDEX test_records_operator_idx         ON test_records (operator_id);
CREATE INDEX test_records_case_ref_idx         ON test_records (case_ref);
CREATE INDEX test_records_profile_idx          ON test_records (profile_id, profile_version);
CREATE INDEX test_records_result_idx           ON test_records (result);
CREATE INDEX test_records_amends_idx           ON test_records (amends_record_id);


-- The original photo, stored in Postgres (decision 11): one per record.
CREATE TABLE test_images (
    record_id    uuid     PRIMARY KEY,
    content_type text     NOT NULL
                          CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp')),
    byte_size    integer  NOT NULL CHECK (byte_size > 0 AND byte_size <= 15728640),  -- 15 MB
    sha256       char(64) NOT NULL,
    data         bytea    NOT NULL,

    CONSTRAINT image_size_matches_bytes
        CHECK (byte_size = octet_length(data)),
    -- The database itself recomputes the SHA-256 of the bytes. An image whose
    -- hash doesn't match its content can't be stored at all.
    CONSTRAINT image_hash_matches_bytes
        CHECK (sha256 = encode(sha256(data), 'hex')),
    -- ...and that hash must equal the one inside the (signed) record.
    CONSTRAINT image_hash_matches_record
        FOREIGN KEY (record_id, sha256)
        REFERENCES test_records (record_id, sha256_original_image)
);

GRANT SELECT, INSERT ON test_records TO ${app_user};
GRANT SELECT, INSERT ON test_images  TO ${app_user};
