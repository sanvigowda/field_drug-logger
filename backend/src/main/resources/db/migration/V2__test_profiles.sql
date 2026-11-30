-- Test profiles: the "chemistry" of each kit (decision 8). A profile is never
-- edited in place. A change becomes a NEW row with version + 1, so an old test
-- record always points at exactly the profile it was classified with
-- (decision 10).

CREATE TABLE test_profiles (
    profile_id   text        NOT NULL CHECK (profile_id ~ '^[A-Z0-9-]+$'),
    version      integer     NOT NULL CHECK (version >= 1),
    name         text        NOT NULL,
    target       text        NOT NULL,          -- what drug(s) it screens for
    mode         text        NOT NULL
                             CHECK (mode IN ('COLOUR', 'STRIP', 'INSTRUMENT')),
    phase        smallint    NOT NULL CHECK (phase IN (1, 2, 3)),  -- 3 = deferred
    definition   jsonb       NOT NULL,          -- reference colours, read window, thresholds
    profile_hash char(64)    NOT NULL,          -- set by trigger below, never by the app
    enabled      boolean     NOT NULL DEFAULT false,
    verified     boolean     NOT NULL DEFAULT false,  -- true only after real kit data
    created_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        REFERENCES users (id),   -- null for seed data

    PRIMARY KEY (profile_id, version),
    -- Lets test_records reference (id, version, hash) together, so a record
    -- can't claim a hash that doesn't belong to that profile version.
    UNIQUE (profile_id, version, profile_hash)
);

-- profile_hash = SHA-256 of the definition, computed HERE, in one place.
-- Postgres stores jsonb in a normalised form (key order, whitespace), so the
-- same content always produces the same text and therefore the same hash.
-- (A generated column would be neater, but Postgres only allows IMMUTABLE
-- functions there, and convert_to() is only STABLE.)
CREATE FUNCTION set_profile_hash() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.profile_hash := encode(sha256(convert_to(NEW.definition::text, 'UTF8')), 'hex');
    RETURN NEW;
END
$$;

CREATE TRIGGER test_profiles_set_hash
    BEFORE INSERT ON test_profiles
    FOR EACH ROW EXECUTE FUNCTION set_profile_hash();

-- The app may add new versions and switch the enabled/verified flags.
-- Changing a definition in place is impossible (no column grant, and the
-- guard trigger in V4).
GRANT SELECT, INSERT ON test_profiles TO ${app_user};
GRANT UPDATE (enabled, verified) ON test_profiles TO ${app_user};
