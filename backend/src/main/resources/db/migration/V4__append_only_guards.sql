-- Layer 3 of append-only (decision 15). Layers 1 and 2 are the app code and
-- the GRANTs in V1-V3. These triggers stop even a user WITH table rights
-- (for example the owner, connected through DBeaver) from editing history.
--
-- Honest limit: a database superuser can still disable a trigger. That's why
-- Step 6 adds the hash chain and signatures. Those don't PREVENT tampering,
-- they DETECT it, so even a superuser can't change history unnoticed.

-- test_records and test_images: no UPDATE, no DELETE, no TRUNCATE. Ever.
CREATE FUNCTION reject_modification() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on % is not allowed: test records are append-only. Corrections are new records with amends_record_id.',
        TG_OP, TG_TABLE_NAME
        USING ERRCODE = 'FDL01';
END
$$;

CREATE TRIGGER test_records_append_only
    BEFORE UPDATE OR DELETE ON test_records
    FOR EACH ROW EXECUTE FUNCTION reject_modification();
CREATE TRIGGER test_records_no_truncate
    BEFORE TRUNCATE ON test_records
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();

CREATE TRIGGER test_images_append_only
    BEFORE UPDATE OR DELETE ON test_images
    FOR EACH ROW EXECUTE FUNCTION reject_modification();
CREATE TRIGGER test_images_no_truncate
    BEFORE TRUNCATE ON test_images
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();


-- test_profiles: rows can't be deleted, and only the enabled/verified flags
-- may change. Everything that affects classification is frozen.
CREATE FUNCTION guard_test_profile() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION '% on test_profiles is not allowed: profiles are versioned, never removed.', TG_OP
            USING ERRCODE = 'FDL01';
    END IF;
    IF (NEW.profile_id, NEW.version, NEW.name, NEW.target, NEW.mode, NEW.phase,
        NEW.definition, NEW.profile_hash, NEW.created_at, NEW.created_by)
       IS DISTINCT FROM
       (OLD.profile_id, OLD.version, OLD.name, OLD.target, OLD.mode, OLD.phase,
        OLD.definition, OLD.profile_hash, OLD.created_at, OLD.created_by) THEN
        RAISE EXCEPTION 'Only enabled/verified may change on a test profile. Create a new version instead.'
            USING ERRCODE = 'FDL01';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER test_profiles_guard
    BEFORE UPDATE OR DELETE ON test_profiles
    FOR EACH ROW EXECUTE FUNCTION guard_test_profile();
CREATE TRIGGER test_profiles_no_truncate
    BEFORE TRUNCATE ON test_profiles
    FOR EACH STATEMENT EXECUTE FUNCTION guard_test_profile();


-- users: never deleted (they're referenced by signed records); disable instead.
CREATE FUNCTION reject_user_delete() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on users is not allowed: disable the account instead (enabled = false).', TG_OP
        USING ERRCODE = 'FDL01';
END
$$;

CREATE TRIGGER users_no_delete
    BEFORE DELETE ON users
    FOR EACH ROW EXECUTE FUNCTION reject_user_delete();
CREATE TRIGGER users_no_truncate
    BEFORE TRUNCATE ON users
    FOR EACH STATEMENT EXECUTE FUNCTION reject_user_delete();
