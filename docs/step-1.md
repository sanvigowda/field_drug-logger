# Step 1: Database

_Built 2026-11-30._

## Goal

Create every table the app needs, make test records **impossible to edit or
delete**, and load the 15 test profiles, all tested against a real Postgres.

## What was built

| Piece | File(s) | What it does |
|---|---|---|
| DB libraries | `backend/pom.xml` | Spring JDBC (plain SQL, no JPA), Flyway, Postgres driver. Testcontainers for tests. |
| Config | `backend/src/main/resources/application.properties` | Reads `../.env` directly. Two DB logins: the **app user** for queries, the **owner** for Flyway only. |
| App DB user | `db/migration/beforeMigrate.sql` | Creates `fdl_app` (no superuser rights) and keeps its password in sync with `.env`. |
| Users | `V1__users.sql` | Login, BCrypt hash (Step 2), role, `enabled`. Never deleted, only disabled. |
| Test profiles | `V2__test_profiles.sql` | Versioned kit definitions (`profile_id` + `version`). A trigger sets `profile_hash` = SHA-256 of the definition. |
| Records + images | `V3__test_records_and_images.sql` | Every field from PROJECT_CONTEXT section 6, chain columns (`seq`, `prev_hash`, `record_hash`, `signature`, `key_id`), correction link, and search indexes. |
| Append-only guards | `V4__append_only_guards.sql` | Triggers that reject UPDATE/DELETE/TRUNCATE, even for the owner. |
| Seed data | `V5__seed_test_profiles.sql` | All 15 profiles: 6 enabled (phase 1), 9 disabled, none verified. **Placeholder colours.** |
| UTC | `BackendApplication.java`, surefire `argLine` | The backend always runs in UTC (see "Problems hit" below). |
| Tests | `DatabaseTestBase.java`, `db/DatabaseSchemaTests.java` | 13 database tests on a throwaway Postgres 17 container. |

Migrations live in `backend/src/main/resources/db/migration/`, so they're
packed into the backend jar and run automatically on every startup. Flyway
records what's applied in `flyway_schema_history` and runs only new files.

> **Rule from now on:** never edit a migration that has already run. Flyway
> checksums each file and will refuse to start if one changes. Changes go in a
> new file (`V6__...sql`).

## The tables

```
users ──< test_records >── test_profiles (profile_id, version, profile_hash)
               │  └── amends_record_id → test_records  (corrections)
               └──── test_images (1:1, the original photo)
```

## Append-only: the three layers (decision 15)

| Layer | Where | Stops | Proven by test |
|---|---|---|---|
| 1. App code | Backend (Step 6) | Bugs: the code simply never issues UPDATE/DELETE on records | (Step 6) |
| 2. Grants | `GRANT SELECT, INSERT` in V1-V3 | The running app, even if hacked (SQL injection), can't change history | `appUserCannotUpdateRecords`, `appUserCannotDeleteRecordsOrImages` |
| 3. Triggers | V4 | Anyone with table rights, e.g. the owner in DBeaver | `ownerCannotUpdateDeleteOrTruncateRecords` |

**Honest limit:** a Postgres *superuser* can switch triggers off. Nothing in
a database can stop the person who controls the database. That's exactly what
Step 6 is for: the hash chain and signatures don't *prevent* tampering, they
*detect* it, and that holds even against a superuser.

## Integrity rules the database enforces itself

- **Photo hash:** `test_images` recomputes SHA-256 of the bytes on insert
  (`image_hash_matches_bytes`). A swapped photo is rejected.
- **Photo ↔ record:** the image's hash must equal the record's
  `sha256_original_image` (`image_hash_matches_record`).
- **Profile ↔ record:** a record's `(profile_id, version, profile_hash)`
  must exist together (`record_profile_version_and_hash_exist`), so it can't
  claim a profile hash that never existed.
- **Corrections:** `amends_record_id` and `amend_reason` are both set or both
  empty (`correction_needs_reason`).
- **Chain can't fork:** `seq` is UNIQUE, so two records can't take the same
  position.
- **Profiles:** only `enabled` / `verified` may change. A new definition means
  a new version.

## Seed data warning

The 15 profiles use **textbook reference colours and guessed read windows**,
each marked `"placeholder": true` and `verified = false`. They're good enough to
build and demo with. Before results mean anything, follow PROJECT_CONTEXT
section 10 and publish measured values as **version 2** of each profile.

## Problems hit (and fixes)

1. **Postgres can't compute the hash in a generated column.** Generated columns
   only accept `IMMUTABLE` functions, and `convert_to()` is `STABLE`. Fix: a
   `BEFORE INSERT` trigger sets `profile_hash`. The database is still the only
   place that computes it.
2. **`invalid value for parameter "TimeZone": "Asia/Calcutta"`.** Windows
   gives Java the legacy name for IST, Java passes it to Postgres when
   connecting, and Postgres 17 rejects it (it wants `Asia/Kolkata`). Fix: the
   backend runs in UTC. That's also the right choice for a server: store UTC,
   and let the frontend display IST.

## How to test it

```powershell
# Automated (Docker must be running; a temporary Postgres is started for you)
cd backend; .\mvnw.cmd test        # 15 tests, all should pass

# Against your dev DB
docker compose --env-file .env -f deploy/docker-compose.dev.yml up -d
cd backend; .\mvnw.cmd spring-boot:run
# Log shows: Successfully applied 5 migrations ... now at version v5
# http://localhost:8080/actuator/health now includes the DB check
```

**Look around in DBeaver:** New connection → PostgreSQL, host `localhost`,
port `5432`, database `fdl`. Connect once as `fdl_app` (password from `.env`
→ `DB_APP_PASSWORD`) and try `DELETE FROM test_profiles;`. You'll get
*permission denied*. Then connect as `fdl_owner` and try the same thing:
the trigger stops you with *profiles are versioned, never removed*.

## Next: Step 2 (Login & operator identity)

Spring Security, BCrypt password hashing, JWT tokens, the three roles, and
creating the first ADMIN from `.env` on first startup.
