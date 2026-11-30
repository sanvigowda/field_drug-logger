# db/

The Flyway migrations live in
[`backend/src/main/resources/db/migration/`](../backend/src/main/resources/db/migration/),
so they ship inside the backend jar and run automatically on startup.

| File | What |
|---|---|
| `beforeMigrate.sql` | Callback: creates the restricted `fdl_app` login, syncs its password |
| `V1__users.sql` | Users and roles |
| `V2__test_profiles.sql` | Versioned test profiles + `profile_hash` trigger |
| `V3__test_records_and_images.sql` | Test records (hash-chain columns) and original photos |
| `V4__append_only_guards.sql` | Triggers blocking UPDATE / DELETE / TRUNCATE |
| `V5__seed_test_profiles.sql` | The 15 test profiles (placeholder colours) |

Never edit a migration that has already run. Add a new `V<n>__...sql` instead.
Details and reasoning: [docs/step-1.md](../docs/step-1.md).
