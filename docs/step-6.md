# Step 6: Backend core (records, hash chain, signatures)

_Built 2026-12-06._

## Goal

An operator submits a test, and the backend saves a record that **can't be
changed, removed or reordered without it showing**. Supervisors can verify
the whole history at any time.

## What was built (all in `backend/`)

| Piece | File | What it does |
|---|---|---|
| Migration | `V8__chain_entries_and_pending_analysis.sql` | Entry types, root link, `roi_hint`, PENDING result, retry queue |
| Entry | `records/TestRecord.java` | One row of `test_records` |
| **Canonical form** | `records/Canonical.java` | The exact bytes that get hashed (rules below) |
| **Chain writer** | `records/ChainWriter.java` | The only place entries are added: lock, number, link, hash, sign, save |
| **Signing** | `records/SigningKeys.java` | Ed25519 key: created on first start, signs, verifies |
| Submit | `records/TestSubmissionService.java`, `ImageType.java` | Input checks, photo SHA-256, CV call, PENDING when CV is down |
| CV client | `records/CvClient.java` | Calls the CV service; "down" vs "refused" |
| Retry queue | `records/PendingAnalysisWorker.java` | Every 30 s, analyses tests saved while CV was down |
| Corrections | `records/CorrectionService.java` | Fixes are new entries; the original stays |
| **Verify** | `records/VerifyService.java` | Walks the chain and lists every problem |
| Access | `records/RecordAccess.java` | Operators see their own tests; supervisors and admins see all |
| API | `records/RecordController.java` | Endpoints below |
| Tests | `records/RecordTests.java`, `CanonicalTests.java`, `FakeCvService.java` | 19 new tests (69 in total) |

## The API

| Method | Path | Who | What |
|---|---|---|---|
| POST | `/api/tests` | logged in | Submit a test: multipart with `photo` (file) and `data` (JSON) |
| GET | `/api/records` | logged in | Search: `caseRef, profileId, result, operatorId, from, to, latestOnly (default true), page, size`. The reply has `items` and `hasMore` |
| GET | `/api/records/{id}` | owner / sup / admin | One entry |
| GET | `/api/records/{id}/history` | owner / sup / admin | All entries of that test, plus retry status |
| GET | `/api/records/{id}/image` | owner / sup / admin | The original photo, byte for byte (`X-Content-SHA256` header) |
| POST | `/api/records/{id}/corrections` | see below | `{reason, caseRef?, sampleId?, sampleMatrix?, kitBatchNo?, kitExpiryDate?, result?, resultClass?}` |
| GET | `/api/records/verify?fromSeq=1` | SUPERVISOR, ADMIN | Verify the chain from an entry onwards |
| GET | `/api/records/{id}/verify` | SUPERVISOR, ADMIN | Verify one entry |
| GET | `/api/keys` | **anyone** | The public key(s), to check signatures independently |
| POST | `/api/admin/analysis/retry` | ADMIN | Run the CV retry queue now |

The `data` part of `POST /api/tests` looks like this:

```json
{ "profileId": "DEMO-COLOUR", "kitBatchNo": "B-11", "kitExpiryDate": "2027-12-31",
  "caseRef": "FIR 123/2026", "sampleId": "SEAL-7", "sampleMatrix": "powder",
  "tReagentAdded": "...Z", "captureTimestamp": "...Z", "deviceSentAt": "...Z",
  "gpsLat": 12.97, "gpsLng": 77.59, "gpsAccuracyM": 8,
  "deviceInfo": { ... }, "roiHint": { "x":0.4, "y":0.5, "w":0.1, "h":0.1 },
  "manualResult": "NEGATIVE", "manualClass": null,
  "clientTestId": "<uuid made on the phone>" }
```

`clientTestId` is optional (added in Step 7): sending the same test again with the
same id returns the record already saved.

`manualResult` and `manualClass` are only for INSTRUMENT profiles.

## How a test is saved

```
check input ──► SHA-256 of the exact photo bytes ──► CV service (outside any lock)
   │                                                    │ down?  ──► result PENDING + reason, queued
   ▼                                                    ▼
lock chain ──► seq = last + 1, prev_hash = last record_hash ──► server_timestamp = now
           ──► record_hash = SHA-256(canonical form) ──► signature = Ed25519(record_hash)
           ──► INSERT entry + photo (one transaction) ──► unlock
```

- **The operator** is taken from the login (decision 5). **The time** is the
  server's clock (decision 4).
- **The photo type** is read from its first bytes, not from what the browser claims.
- **Timing (decision 1a):** elapsed = capture − reagent, both from the phone's
  clock, so the difference is right even if the clock is off. Impossible
  orders are rejected. `clock_offset_s` and `upload_delay_s` are recorded in
  `deviceInfo` for the reviewer. A late upload isn't rejected, because offline
  queuing (Step 7) makes late uploads legitimate.

## The chain

```
entry 1: hash₁ = SHA-256(canonical₁ incl. prev = 000…0)    signed
entry 2: hash₂ = SHA-256(canonical₂ incl. prev = hash₁)    signed
entry 3: hash₃ = SHA-256(canonical₃ incl. prev = hash₂)    signed
```

| Tampering | Caught by |
|---|---|
| Edit an entry's contents | **hash**: recomputed ≠ stored |
| Edit it *and* recompute its hash | **signature**: needs the private key. The **link** from the next entry also breaks |
| Delete an entry | **seq** gap, and the next entry's **link** |
| Insert or reorder entries | **link** |
| Swap the photo | **photo**: re-hashed bytes ≠ `sha256_original_image` |

All of these are tested by actually tampering as a database superuser
(triggers switched off) and checking that verify reports exactly that.

### The canonical form (the delicate part)

A hash only works if the stored entry turns back into **exactly the same
bytes** years later. The rules:

- **JSON with sorted keys, no spaces.** Postgres reorders keys inside jsonb.
- **Timestamps in UTC with exactly 6 decimals.** Postgres keeps microseconds,
  so values are cut to microseconds *before* saving.
- **Plain numbers with no trailing zeros** (`0.10` → `0.1`, `1.0` → `1`).
- **`real` columns** (confidence, GPS accuracy) at float precision, which is
  what Postgres keeps.
- **A `format` field** (`fdl-entry-v1`) names the rules, so they can evolve
  later without breaking old entries.

## The signing key

- **Ed25519**, built into Java. It is created on first start in `keys/`, which
  is git-ignored. **Back up this folder.**
- `key_id = ed25519-<first 16 hex of SHA-256(public key)>`. It is stored in
  every entry, and old public keys go in `keys/retired/`, so a key can be
  replaced later.
- The public key is published at `GET /api/keys`.

## CV service down: queue, then a separate ANALYSIS entry

As you asked, the test isn't lost and nothing is hidden:

1. The test is saved **immediately**, signed, with `result = PENDING`,
   `reason_code = CV_UNAVAILABLE`, and the error in `cv_output`. The evidence
   (photo hash, time, operator, GPS) is protected from that moment.
2. It goes into `pending_analysis`. Every 30 s the worker retries with the
   same photo, the **same profile version** and the same timings.
3. When that works, it adds an **ANALYSIS** entry that amends the PENDING
   one. Its `cv_output.deferred` holds `received_at`, `analysed_at`,
   `attempts` and `last_error`.
4. If a supervisor has already entered the result by hand, the worker doesn't
   override it. It notes that in the queue instead.
5. If the CV service *refuses* the photo (rather than being down), nothing is
   saved and the operator gets a 400 to retake it.

## Corrections

A correction is a **new entry** that points at the one it corrects and gives
a reason. The original stays unchanged, and the history shows both.

- **The operator who ran the test** can fix the details they typed (case
  reference, sample, kit).
- **Supervisors and admins** can also change the result. That's stored as
  `result_source = MANUAL`: a person's judgement, not the CV reading.
- Only the **newest** entry of a test can be corrected, which keeps the
  sequence of corrections a straight line.
- The search shows each test once, as its newest entry (`latestOnly=true`).
  `latestOnly=false` lists every entry.

## Honest limits

- **Whoever controls the whole server has the private key** and could
  re-sign a rewritten history. The standard fix is **anchoring**: regularly
  publish the chain's head hash (`headHash` from verify) somewhere outside
  the server, such as an email to a supervisor, a printout, or a public
  timestamping service. Then nothing before that point can be rewritten
  unnoticed. That's described here but not automated.
- **The phone's own timestamps can be faked** by a modified app. The server
  time, the photo hash and the chain can't.
- **Verification re-reads every photo**, which is fine for thousands of tests.
  Very large histories would verify in ranges (`fromSeq`).

## How to test it

```powershell
cd backend; .\mvnw.cmd test        # 69 tests (Docker must be running)
```

Checked end to end on 2026-12-06 against the dev DB and the **real** CV service:
- the purple swatch came out POSITIVE (residual 0.39) and the pale one NEGATIVE;
- with the CV service stopped, a test was saved as PENDING; after restarting
  it, the retry added an ANALYSIS entry (POSITIVE, 2 attempts);
- `verify?fromSeq=1` checked 4 entries: OK.

**Tamper demo for the viva** (DBeaver, connected as `fdl_owner`):

```sql
ALTER TABLE test_records DISABLE TRIGGER test_records_append_only;
UPDATE test_records SET result = 'NEGATIVE' WHERE seq = 1;
ALTER TABLE test_records ENABLE TRIGGER test_records_append_only;
```

Then `GET /api/records/verify` reports `seq 1: hash, contents changed`.
This permanently marks your dev chain as tampered, so do it on a throwaway
database, or reset the dev database afterwards with
`docker compose -f deploy/docker-compose.dev.yml down -v`.

## Next: Step 7 (Frontend)

Login, the test wizard (profile, kit details, reagent timer, camera, GPS),
the result screen with DEMO / UNVERIFIED labels, history with corrections,
and offline queuing on the phone.
