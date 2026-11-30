-- Flyway CALLBACK (not a numbered migration): runs before every migrate,
-- as the OWNER user.
--
-- It makes sure the restricted runtime login exists and its password matches
-- .env. This lives in a callback and not in V1 because a numbered migration
-- runs only once: if the password in .env changed later, a V-file could never
-- apply the new one.
--
-- The role gets no table rights here. Each migration grants exactly what the
-- app needs, table by table.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '${app_user}') THEN
        CREATE ROLE ${app_user} LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

ALTER ROLE ${app_user} WITH LOGIN PASSWORD '${app_password}';
