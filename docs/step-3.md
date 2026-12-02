# Step 3: Test profiles

_Built 2026-12-02._

## Goal

The app can list which kits are available, and an admin can change a kit's
chemistry (colours, read time, thresholds) **without breaking any record
already saved**.

## What was built

| Piece | File(s) | What it does |
|---|---|---|
| One current version | `V6__one_enabled_version_per_profile.sql` | Unique index: at most one enabled version per profile. |
| Model | `profiles/Profile.java`, `ProfileMode.java` | One stored version. `definition` is kept as JSON. |
| SQL | `profiles/ProfileRepository.java` | Plain JDBC. Only INSERTs, plus updates of the two flags. |
| Definition check | `profiles/ProfileDefinitionValidator.java` | The rules each mode's JSON must follow (below). |
| Rules | `profiles/ProfileService.java` | Publish a version, enable it (others switch off), verify. |
| API | `profiles/ProfileController.java`, `SecurityConfig.java` | Endpoints below; POST/PATCH are admin only. |
| Tests | `profiles/ProfileTests.java`, `ApiTestBase.java` | 13 new tests (49 in total). Shared login helpers moved to `ApiTestBase`. |

## The API

| Method | Path | Who | What |
|---|---|---|---|
| GET | `/api/profiles` | logged in | The kits operators can use now: the one enabled version of each |
| GET | `/api/profiles?all=true` | ADMIN | Every version of every profile |
| GET | `/api/profiles/{id}/versions` | logged in | Version history |
| GET | `/api/profiles/{id}/versions/{v}` | logged in | One exact version (Step 6 uses it to re-check old records) |
| POST | `/api/profiles/{id}/versions` | ADMIN | Publish the next version (or version 1 of a new kit) |
| PATCH | `/api/profiles/{id}/versions/{v}` | ADMIN | `{enabled?, verified?}` |

Each profile in a response has: `profileId, version, name, target, mode,
phase, definition, profileHash, enabled, verified, createdAt, createdBy,
placeholder`. `placeholder: true` means textbook colours, so the UI must show a
warning on results.

Publishing a new version of an existing kit only needs a definition:

```json
POST /api/profiles/NDDK-OPI-MARQ/versions
{ "definition": { "read_window_s": {...}, "outcomes": [...], "thresholds": {...} } }
```

A brand-new kit also needs `name`, `target`, `mode` and `phase`.

## The life of a profile version

```
publish ──► v2 (draft: disabled, unverified)
              │  operators still get v1
              ▼
enable v2 ──► v2 current, v1 switched off   (one transaction + V6 index)
              │
enable v1 ──► rolled back: v1 current again
disable  ──► kit switched off: no version current
```

Old versions are never deleted or changed, so a record made with v1 can
always be re-checked against exactly v1.

## Why these choices

- **Versions, not edits (decision 10).** Every record stores
  `profile_id + version + profile_hash`. If Marquis's purple were edited in
  place, no old Marquis result could be reproduced or checked.
- **The database computes the hash.** The API never accepts one. Postgres
  stores JSON in a normalised form (key order and spaces don't matter), so the
  same content always gives the same hash. A test shows this.
- **One enabled version, enforced in the database too.** Two admins clicking
  "enable" at the same moment get an error, never two current versions.
  Enabling a version switches the others off in the same transaction.
- **Definitions are checked before they're published or enabled.** The CV
  service (Step 5) classifies with this JSON, and a bad definition would crash
  it or misclassify. The checker lists **every** problem at once.

  | Mode | Must have |
  |---|---|
  | COLOUR | `read_window_s` {min < max}; 2+ `outcomes`, exactly one NEGATIVE, at least one POSITIVE (with a `class`), each with `label` and `ref_hex` `#RRGGBB`; `thresholds` max_dE, min_gap_dE, max_calibration_residual_dE > 0 |
  | STRIP | `read_window_s`; distinct `panels`; `rules` with no_control_line / control_and_test / control_only, and `faint_test_ratio` {0 ≤ min < max ≤ 1, result} |
  | INSTRUMENT | `fields`: non-empty list of names |

  INCONCLUSIVE is never a reference colour. It's what the rules return when no
  colour matches well (decision 7).
- **The seeded profiles are checked when they're enabled.** The seed data
  went straight into SQL, so it was never checked. 13 of the 15 pass. The two
  deferred ones (NDDK-LSD-EHR, PCDK-AA-HYDROX) have no colours or read window
  yet, so enabling them is refused (409) until a complete version is
  published.
- **A placeholder can't be marked verified.** "Verified" has to mean "measured
  from real kits". The only route is to publish a new version without
  `"placeholder": true` and verify that.
- **A profile's mode never changes.** A different way of reading a kit is a
  different profile ID.

## How to test it

```powershell
cd backend; .\mvnw.cmd test        # 49 tests (Docker must be running)
```

By hand (log in as admin first, as in step-2.md):

1. `GET /api/profiles` shows the 6 phase-1 kits.
2. `PATCH /api/profiles/NDDK-LSD-EHR/versions/1` with `{"enabled":true}`
   gives **409** with the list of what's missing.
3. `PATCH /api/profiles/NDDK-OPI-MARQ/versions/1` with `{"verified":true}`
   gives **409**, because it's a placeholder.

Verified against the dev database on 2026-12-02 (V6 applied).

## Next: Step 4 (Reference colour card)

A printable card with ArUco corner markers and known colour patches. The CV
service detects it to correct the photo's colours.
