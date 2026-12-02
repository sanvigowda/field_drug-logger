-- Step 3: at most ONE enabled version per profile.
--
-- The enabled version is the one operators get for new tests. Enabling
-- version 2 switches version 1 off (the backend does both in one
-- transaction). Rolling back = enabling version 1 again. Turning a kit off
-- = disabling its one enabled version.
--
-- This index is the database's guarantee of that rule: even if two admins
-- enable different versions at the same moment, the second one fails
-- instead of leaving two "current" versions.
CREATE UNIQUE INDEX test_profiles_one_enabled_version
    ON test_profiles (profile_id)
    WHERE enabled;
