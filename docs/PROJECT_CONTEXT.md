# Field Drug-Testing Logger — Project Context

_Last updated: 2026-12-06. Single source of truth for what this project is, what's decided, and what's still open._

---

## 1. What this project is

A **mobile-first web app** that makes field colour-test drug kits **objective and verifiable**.

**Problem.** Field kits work by colour change. An officer judges the colour by eye. That's subjective: people see colours differently and lighting changes them. There's also no digital proof of who ran the test, where, or when. Paper records are hard to keep and search.

**Solution.** The officer photographs the used test kit next to a printed **reference colour card**. The system:
1. detects the card and **calibrates** the image colours against it,
2. **classifies** the result as `POSITIVE` / `NEGATIVE` / `INCONCLUSIVE`,
3. records server time, GPS and operator identity,
4. stores a **SHA-256 hash** of the original photo,
5. saves a **digitally signed, hash-chained, append-only** record that can't be silently altered,
6. makes every record **searchable** and **verifiable**.

**Who / why:** College project, built by one person (Sanvi). **The main learning goal is deploying it to a real live HTTPS server**, not just getting it running on localhost. Sanvi wants to understand each part, not just generate code.

**Scope limit:** Prototype only, not forensically certified. A lab test is still the legal standard.

**Deadline:** 2026-12-30 (moved on 2026-12-18). **Full scope, no cuts.**

---

## 2. Must-demonstrate features

- [x] User authentication and operator identification (backend + login screen)
- [x] Camera-based image capture
- [x] Reference colour card detection and calibration (CV service; wired in Step 6)
- [x] Automated result classification (CV service; wired in Step 6)
- [x] Timestamp and GPS capture
- [x] SHA-256 hash of the original image
- [x] Digitally signed, tamper-evident records
- [x] Searchable test history

---

## 3. Tech stack & environment

| Layer | Choice | Notes |
|---|---|---|
| Frontend | React + CSS (Vite), **JavaScript** | Mobile-first |
| Backend | Java Spring Boot 4.0, **Maven (via `mvnw` wrapper)** | System of record |
| Image processing | Python + OpenCV + FastAPI, **venv** locally | Stateless, internal only. **Python 3.14 locally and in Docker** (`python:3.14-slim`), exact versions pinned in `requirements.txt` |
| Database | PostgreSQL 17 + Flyway, **runs in Docker locally** | Never exposed publicly |
| Deployment | Docker, Docker Compose, Caddy (auto HTTPS) | Done after the local build works |
| Tools | VS Code, DBeaver, Postman, Git/GitHub | |

**Developer machine (checked 2026-11-29):**
- OS: Windows 11 Home, 16 GB RAM
- Java: OpenJDK 25.0.5 LTS (Temurin)
- Python: 3.14.10
- Node: 24.15, npm 11.12
- Docker Desktop + WSL2: **installed and working** (took two restarts to finish enabling Virtual Machine Platform)
- Maven: not installed globally (not needed, the project uses `mvnw`)

**Repo:** https://github.com/sanvigowda/field_drug-logger, local clone at `C:\dev\field_drug-logger` (moved out of OneDrive to avoid sync locking build folders)

---

## 4. Decisions made

1. **A real web app, not localhost-only.** Camera and GPS need HTTPS, so production needs a domain and a TLS certificate (Caddy).
2. **Build locally first, then deploy live.** Deployment is the part to understand in depth. Server choice comes later.
3. **Spring Boot is the system of record.** The Python CV service is stateless and internal only. The database is never public.
4. **The server timestamp is authoritative.** The device timestamp is stored but not trusted.
5. **Operator identity comes from the login (JWT),** never from a form field.
6. **Records are append-only, hash-chained and signed.** A verify endpoint detects tampering.
7. **INCONCLUSIVE is a valid outcome.** The system never forces a guess.
8. **Chemistry is configurable** through versioned "test profiles". A dummy colour card is used until real kit data exists.
9. **Roles:** `OPERATOR`, `SUPERVISOR`, `ADMIN`. No more needed.
10. **Profile versioning:** every record stores `profile_id + profile_version + profile_hash`, so old results stay reproducible.
11. **Photos are stored in Postgres** (`test_images` table, `bytea`). One backup covers everything.
12. **Mistakes are fixed with correction records** (`amends_record_id`), never by editing.
13. **`record_id` is a UUID**; chain order uses a sequential `seq` with a UNIQUE constraint.
14. **The first ADMIN password comes from `.env`** on first startup. No default credentials in Git.
15. **Append-only is enforced in 3 layers:** app code, DB grants (INSERT/SELECT only), DB trigger.
16. **Commits:** Claude commits after each piece, and Sanvi reviews and pushes.
17. **Hosting (Step 8):** DuckDNS for the domain. Server: Azure for Students or Oracle Always Free, with a ~$5 VPS as the fallback.
18. **Same Python everywhere (2026-11-29):** the CV service uses Python 3.14 on the laptop and in Docker, with exact versions pinned in `requirements.txt`. This replaces the earlier 3.12-in-Docker plan, so dev and production can't drift apart.
19. **Data access is plain JDBC, not JPA (2026-11-30).** Every SQL statement is visible, which suits an append-only, hash-chained design.
20. **Two DB logins (2026-11-30):** `fdl_owner` runs Flyway only. `fdl_app` runs the app (SELECT/INSERT, plus a few column UPDATEs on users/profiles). Flyway creates `fdl_app` from `.env`.
21. **The backend runs in UTC (2026-11-30).** The DB stores UTC and the frontend shows IST. This also avoids Windows' legacy "Asia/Calcutta" zone name, which Postgres 17 rejects.
22. **The database computes and checks hashes itself (2026-11-30):** `profile_hash` comes from a trigger; image bytes are re-hashed by a CHECK constraint and must match the record.
23. **Login tokens (2026-12-02):** HS256 JWT signed with `JWT_SECRET`, valid 8 hours (one shift), no refresh tokens. The frontend keeps it in `localStorage` (changed from sessionStorage by decision 42) and sends it as `Authorization: Bearer`. No cookies, so no CSRF handling.
24. **Every request re-reads the user from the DB (2026-12-02):** disabling an account or changing a role applies immediately, even to tokens already issued. The `role` inside the token is only for display.
25. **Operators see only their own records; supervisors and admins see all (2026-12-02).** Enforced in Step 6.
26. **Login throttle (2026-12-02):** 5 wrong passwords for one username within 5 minutes blocks it until the oldest failure is 5 minutes old (HTTP 429). Kept in memory.
27. **Profiles: one enabled version at a time (2026-12-02).** Operators get the enabled version. New versions start as disabled drafts; enabling one switches the others off (the V6 unique index enforces it). Rollback = enable the old version.
28. **Profile definitions are checked per mode** before they're published or enabled. Incomplete seeds (LSD, hydroxamic acid) can't be enabled.
29. **Admins can add brand-new kits** (new profile IDs) through the API, not only new versions.
30. **A placeholder definition can't be marked verified.** Verified needs a new version with measured data.
31. **Reference card FDL-CARD-1 (2026-12-06):** 150x100 mm, 4 ArUco markers (4x4_50, IDs 0-3, any 3 suffice), 24 patches (6 neutrals + 18 near kit colours), a sample zone whose centre is the default read area. Layout lives in one JSON file used by both the print generator and the detector. Colours are corrected into "card space" (the designed colours).
32. **Read area:** the sample zone centre by default; the operator can mark a rectangle on the photo instead (required for strips).
33. **Colour correction:** a 3x3 matrix in linear RGB, fitted by least squares on the 24 patches. Residual = mean dE2000 of the corrected patches.
34. **CIEDE2000 is written by hand** (numpy) and checked against the 34 Sharma et al. (2005) test pairs. No colour library.
35. **Demo without real kits:** the card and demo samples (3 swatches, 2 printed strips) are printed on one A4 sheet; DEMO-COLOUR and DEMO-STRIP profiles (V7, `"demo": true`) match them. The UI must label their results DEMO.
36. **Timing uses the phone's own timer (2026-12-06):** elapsed = capture - reagent (same clock). Impossible orders are rejected; clock offset and upload delay are recorded, late uploads are allowed (offline queue).
37. **Signing key is generated on first start** in git-ignored `keys/` (Ed25519; key_id stored per entry; old public keys in `keys/retired/`; public keys at GET /api/keys).
38. **Corrections keep the original:** a correction is a new entry; operators fix their own typed details; supervisors/admins may also change the result (result_source MANUAL). Only the newest entry of a test can be corrected.
39. **CV service down: save and queue.** The test is saved at once as a signed PENDING entry (reason CV_UNAVAILABLE); a worker retries every 30 s and adds an ANALYSIS entry with the result and what happened (received/analysed times, attempts, error). A result entered by hand first is not overridden.
40. **Every row is a chain entry** (TEST / CORRECTION / ANALYSIS) with root_record_id; the canonical form `fdl-entry-v1` (sorted-key JSON, micro-second UTC timestamps, plain numbers) is what gets hashed.
41. **Photos come from the phone's own camera app (2026-12-06):** full resolution and autofocus. A photo whose file time is before "Reagent added" is refused (it was picked from the gallery).
42. **The login is kept in `localStorage` for the 8-hour shift (2026-12-06):** offline mode needs it to survive the app being closed. Removed on logout and at expiry. Logging in needs a connection; tests during the shift don't.
43. **Reagent timer (2026-12-06):** the camera button opens when the read window opens; a countdown shows the time left; after the window a photo is still allowed with a red warning (the CV service marks it INCONCLUSIVE, reason TIMING). The screen is kept awake while the timer runs.
44. **GPS is optional (2026-12-06):** started when the test begins, accuracy shown; with no fix or no permission the test is still submitted and marked "no location".
45. **Dev runs on HTTPS (2026-12-06)** with a self-signed certificate (`@vitejs/plugin-basic-ssl`), so a phone on the same Wi-Fi can use the camera and GPS. The real certificate comes in Step 8.
46. **Offline mode (2026-12-06):** the app is a PWA; finished tests made with no signal are stored on the phone (IndexedDB) and uploaded automatically when the connection returns, only under the same operator's login.
47. **Frontend stack:** React Router 7 for screens; Vitest for logic tests (`npm test`); screens are checked in a real browser and on a phone.
48. **Names in API replies (2026-12-18):** records carry `operatorName` (who made the entry) and `testedByName` (who ran the test). They are looked up for display and are not part of the signed record.
49. **History (2026-12-18):** one row per test with its newest result and a CORRECTED tag; 20 at a time with "Load more"; date filters are whole Indian days.
50. **Corrections are checked before saving (2026-12-18):** the app shows old value → new value first, because a saved correction can't be deleted.
51. **Look (2026-12-18):** purple main colour, no pink; frosted glass on the login screen only; light and dark themes both stay.
52. **Every submit goes through an outbox on the phone (2026-12-18):** saved first, then sent; kept and retried on connection or server problems; given back to the operator if refused.
53. **`clientTestId` (2026-12-18):** an id made on the phone for each test, so a repeated upload returns the existing record (`test_submissions`). Not part of the signed entry.
54. **Kit expiry is judged on the day of the test (2026-12-18)**, so a late upload of a kit that was in date is accepted.
55. **Service worker (2026-12-18):** written by hand, made by the build, keeps only the app's own files and never `/api` replies. Step 8 must serve `sw.js` with `Cache-Control: no-cache`.
56. **Verify remembers its last good result on the phone (2026-12-18)**, to notice newest entries being removed, which the chain alone can't show.
57. **Kit definitions are edited as JSON (2026-12-18)** with colour previews; the server's checks decide what can be published.
58. **Hosting (2026-12-18):** Azure for Students is the main server; the same set on the laptop, through Tailscale Funnel, is the backup for demo day.
59. **Production (2026-12-18):** four containers, only Caddy public; the server makes its own secrets; nightly backups of the database and the signing key, kept 14 days.

---

## 5. Test kits in scope

All 15 profiles are stored in the database. Each has an `enabled` flag and ships with `verified=false`.
NCB doesn't publish exact reagents for NDDK/PCDK/KDK, so profiles are modelled on standard UNODC/NIJ colour tests.

### Phase 1 (enabled)
| Profile ID | Test | Target | Why it's in phase 1 |
|---|---|---|---|
| NDDK-CAN-FBB | Fast Blue BB | Cannabis (ganja/charas) | Most-seized drug in India; one clear colour |
| NDDK-OPI-MARQ | Marquis | Opiates / amphetamines / MDMA | Broad screen; very distinct colours |
| NDDK-HER-MECKE | Mecke | Heroin / "brown sugar" | Key opiate; confirms Marquis |
| NDDK-METH-SIMON | Simon's | Methamphetamine | Separates meth from amphetamine |
| NDDK-COC-COSCN | Cobalt thiocyanate | Cocaine | Distinct blue; classic test |
| UDS-MULTI | Urine multi-panel card | Multiple drugs | Tests the second CV mode (C/T line reading) |

### Phase 2 (enabled once core works)
KDK-KET (ketamine), NDDK-CAN-DL (Duquenois-Levine, a two-layer read), NDDK-OPM-FE (opium / ferric chloride), NDDK-BARB-DK (barbiturates), PCDK-EPH-CHEN (ephedrine precursor).

### Deferred (stored, `enabled=false`)
- NDDK-LSD-EHR, PCDK-AA-HYDROX: colour data not verified from a primary source
- OFT-SOTOXA, RAMAN-HANDHELD: instrument readouts (photo + manually entered result), no colour classification

---

## 6. Data captured per test

- **Server-assigned:** record_id, seq, server_timestamp, operator_id (from JWT)
- **Operator-entered:** profile_id, kit_batch_no, kit_expiry_date, case_ref (FIR / seizure memo / panchnama), sample_id (seal mark), sample_matrix, t_reagent_added (a button that starts the read timer)
- **Device-captured:** photo bytes, capture_timestamp, GPS lat/lng/accuracy, device_info
- **Derived:** sha256_original_image, calibrated ROI Lab, ΔE to each outcome, result, confidence, reason_code, prev_hash, record_hash, signature, key_id

---

## 7. CV service contract (Spring Boot → Python, internal)

**Request**
```json
{ "profile": { }, "image_b64": "...", "elapsed_s": 42,
  "roi_hint": {"x":0.4,"y":0.5,"w":0.1,"h":0.1} }
```
**Response**
```json
{ "card_detected": true, "calibration_residual_dE": 2.1,
  "roi_lab": [38.2, 45.1, -12.0],
  "distances": [{"result":"POSITIVE","class":"OPIATE","dE":6.3},{"result":"NEGATIVE","dE":71.0}],
  "result": "POSITIVE", "class": "OPIATE", "confidence": 0.82, "reason_code": null }
```
`reason_code` ∈ `TIMING | CALIBRATION | NO_CLEAR_MATCH | INVALID_CONTROL | null`.
For STRIP profiles the response returns `panels: [{drug, c_contrast, t_ratio, result}]`.
The full request/response as built (with `card_id`, `correction_matrix`, `roi_mm`, `corrected_hex`, ...) is in [step-5.md](step-5.md).

### Classification rules
1. Photo taken outside the read window → INCONCLUSIVE (TIMING)
2. Card not found, or calibration residual > 6 ΔE → INCONCLUSIVE (CALIBRATION)
3. Nearest outcome ΔE2000 ≤ 15 **and** gap to second-nearest ≥ 5 → that outcome
4. Otherwise → INCONCLUSIVE (NO_CLEAR_MATCH)
5. Strips: no C line → INVALID; C+T → NEGATIVE; C only → POSITIVE; faint T (ratio 0.05–0.10) → INCONCLUSIVE

---

## 8. Build plan & status

| Step | What | Status |
|---|---|---|
| 0 | Foundation: monorepo, skeleton apps, env config, README | **Done 2026-11-29** ([step-0.md](step-0.md)) |
| 1 | Database: tables, Flyway migrations, append-only rules, seed data | **Done 2026-11-30** ([step-1.md](step-1.md)) |
| 2 | Login & operator identity: Spring Security, JWT, BCrypt, roles | **Done 2026-12-02** ([step-2.md](step-2.md)) |
| 3 | Test profiles: seed JSON, versioning, admin API | **Done 2026-12-02** ([step-3.md](step-3.md)) |
| 4 | Reference colour card: printable ArUco markers + colour patches | **Done 2026-12-06** ([step-4.md](step-4.md)) |
| 5 | CV service: card detection, colour correction, ΔE2000, rules, strip reading | **Done 2026-12-06** ([step-5.md](step-5.md)) |
| 6 | Backend core: create-test flow, SHA-256, hash chain, Ed25519 signing, verify, search | **Done 2026-12-06** ([step-6.md](step-6.md)) |
| 7 | Frontend: login, test wizard + timer + camera + GPS, result, history, admin | **Done 2026-12-18**, except trying it on a real phone ([step-7.md](step-7.md)) |
| 8 | Deployment: Docker images, Compose, Caddy HTTPS, domain, hosting, backups | **In progress**: packaged and tested on the laptop; Azure server next ([step-8.md](step-8.md)) (**key learning goal**) |
| 9 | Testing & handover: unit tests, Postman collection, demo data, docs | Not started |

How we work: before building each step, go through it together and answer that step's questions. Each step gets a `docs/step-N.md` (what was built, why, how to test it).

**Repo layout**
```
backend/  cv-service/  frontend/  db/  deploy/  docs/  .env.example  README.md
```

---

## 9. Open questions

- [x] Server provider: Azure for Students (2026-12-18)
- [x] Reference colour card design (Step 4): FDL-CARD-1, decision 31
- [ ] Real kit data: colour charts, read-time windows from the leaflets, sample photos (positive, negative, blank). Needed before results mean anything.
- [x] What's due: a live demo (2026-12-18)

---

## 10. Before go-live (from the spec)
- Photograph real kits with positive controls, blanks and each batch, in 3 lighting conditions, with at least 10 shots per outcome. Replace placeholder `ref_hex` values with measured Lab means and spread, then tune thresholds.
- Copy read times from the kit leaflets.
- Fill in PCDK-AA-HYDROX and NDDK-LSD-EHR from their leaflets.

## Sources (from the spec)
NIJ-STD-0605.00 / 0604.01 colour tables; UNODC Bulletins (1969, 1974, 1975); FDA 510(k) K232228, K142800, K153050, K243365; Abbott SoToxa product page; PMC7938318; NCB Annual Report 2023 §2.3.
