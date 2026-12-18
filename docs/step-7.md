# Step 7: Frontend (the app on the phone)

_Started 2026-12-06, finished 2026-12-18. Built in five pieces plus the new look. Checked in a
phone-sized desktop browser; **not yet tried on a real phone**._

| Piece | What | Status |
|---|---|---|
| 1 | Login, app frame, home, my account | **Done 2026-12-06** |
| 2 | New test: kit → details → reagent timer → camera → strip box → submit, result screen | **Done 2026-12-06** |
| 3 | History, test timeline, corrections | **Done 2026-12-18** |
| 4 | Offline mode: installable app, tests saved on the phone, auto-upload | **Done 2026-12-18** |
| 5 | Supervisor (verify) and admin (users, kits) screens | **Done 2026-12-18** |
| Look | Purple, light and dark, glass login (decision 51) | **Done 2026-12-18** |

## Decisions (PROJECT_CONTEXT 41-47)

| # | Question | Choice |
|---|---|---|
| 41 | How is the photo taken? | The phone's own camera app (full resolution). A photo older than "Reagent added" is refused. |
| 42 | Where is the login kept? | `localStorage` for the 8-hour shift, so offline mode survives the app closing. Cleared on logout and at expiry. |
| 43 | Read window | Camera opens when the window opens; countdown; a late photo is allowed with a red warning (CV marks it INCONCLUSIVE, reason TIMING). Screen kept awake. |
| 44 | GPS | Optional: shown with accuracy; with no fix the test is still saved, marked "no location". |
| 45 | Testing on a phone | Dev server on HTTPS with a self-signed certificate. |
| 46 | No signal | Tests saved on the phone and uploaded when the signal returns, under the same operator. |

## The look

All colours are variables at the top of `frontend/src/index.css`, once for light
and once for dark; the app follows the phone's setting. Icons are drawn in
`components/Icon.jsx`, the login background in `pages/Login.jsx` (no image files).

- **Frosted glass only on the login.** Every other screen is solid: glare makes
  see-through panels hard to read.
- **Results are white text on a solid colour**, shaped like a ticket, the same in both themes.
- **The DEMO tag is teal now**, so it stands out from the purple.
- Checked: every screen in both themes (login by eye, the others measured: all
  text at least 4.5:1 contrast), and the main screens at 320 px width. All
  browser checks were run again on the new look: new test 6/6, history 22/22,
  admin 28/28, offline 21/21.

## Piece 5: verify, users, test kits

| File (in `frontend/src/admin/`) | What it does |
|---|---|
| `Verify.jsx` | Supervisor, admin: checks the whole chain; OK, or what is wrong with a link to each test |
| `Users.jsx` | Admin: add, edit, switch off, set a new password |
| `Kits.jsx` | Admin: all kits and versions, switch on/off, mark verified, publish a version or a new kit |
| `logic.js` | Their rules, as plain tested functions |

- **Removed newest entries:** a chain can't show that its last entries are gone.
  The phone remembers the last good check and warns if there are fewer entries
  now. The screen also shows the newest number and hash, to be noted elsewhere.
- **Accounts are switched off, not deleted**; old records point to them. Admins
  can't change their own role or switch themselves off.
- **Kit definitions are edited as JSON**, starting from the newest version or a
  template, with the colours shown while typing. The server lists everything
  wrong with it. New versions start off; using one asks first.
- **After "Log out" the next login starts at home**, so the next person doesn't
  land on a screen they may not open. After an expired login you return to your screen.

### How it was checked

41 logic tests, and 28/28 end-to-end checks on a throwaway database. One record
was changed directly in the database (as someone with full access could):
Verify named the record and said its contents had changed.

## Piece 4: offline mode

| File | What it does |
|---|---|
| `frontend/src/outbox/outbox.js` | The outbox: save on the phone, send, retry, refused tests |
| `frontend/src/outbox/hooks.js` | Sends waiting tests on login, when the signal returns, and while the app is open |
| `frontend/src/outbox/Outbox.jsx` | "Saved on this phone": waiting, refused, and just-uploaded tests |
| `frontend/src/newtest/kits.js` | Keeps a copy of the kit list on the phone |
| `frontend/pwa/sw.js`, `scripts/pwa-plugin.js` | Service worker: the app itself is kept on the phone. Made by `npm run build` |
| `frontend/public/manifest.webmanifest`, icons | Lets the phone install it as an app |
| `V9__test_submissions.sql`, `TestSubmissionService.java` | The server recognises a test it already has |

How a submit works:

```
Submit --> saved in the outbox --> sent --> server has it: removed from the phone, result shown
                                    |----> no connection / server problem: stays, tried again by itself
                                    '----> refused (e.g. 400, 409): back to the operator with the reason
```

- **Never lost, never doubled.** Every test gets its own id (`clientTestId`) on
  the phone. If the server saved a test but its reply got lost, sending it again
  returns the same record. The id is in `test_submissions`, outside the signed entry.
- **Retries:** at once when the signal returns, else after 30 s, 1, 2, 4... up to 10 minutes.
- **Only under the same operator's login.** The server takes the operator from
  the login, so another person's login never sends your tests. Logging out warns
  about them, and the login page says whose tests are waiting.
- **Refused later** (e.g. the kit was switched off meanwhile): "Open and fix" puts
  it back in the steps; "Delete" asks first. Waiting tests can't be deleted.
- **Kit expiry is judged on the day of the test**, not the day of the upload
  (`captureTimestamp`, corrected by the phone clock's error).
- **The service worker never stores `/api` replies**, so no records end up in a cache.

Limits:

- Uploading needs the app to be open; phones don't let a closed web app send for long.
- Opening the app with no signal needs a trusted certificate. With the
  self-signed development certificate, phones refuse the service worker, so this
  part works on a phone only after Step 8. Saving and retrying work already,
  as long as the page stays open.
- Photos waiting on the phone are not encrypted beyond the phone's own lock.

### How it was checked

- Backend: 74 tests (3 new: same test sent again and by another operator, four
  copies at once, late upload after the kit expired). Frontend: 36 logic tests.
- End to end with the built app in headless Edge, on a throwaway database: 21/21.
  Offline submit, automatic upload once, lost reply then retry gives one record,
  refused now and refused later, 503, another operator's login, and the app
  opening with the web server stopped. That last check first failed: the
  server's `Vary` header stopped cached files from matching (fixed with `ignoreVary`).

## Piece 3: history, timeline, corrections

| File (in `frontend/src/`) | What it does |
|---|---|
| `history/logic.js` | The rules, as plain tested functions: search query, paging, what changed, correction checks, timeline rows |
| `history/History.jsx` | Search by case, result, kit and dates; one row per test; "Load more" |
| `history/Timeline.jsx` | "What happened": each entry with who, when, why, and old value → new value |
| `history/Correct.jsx` | The correction form, then a before → after check, then save |
| `pages/RecordView.jsx` | Now also shows who tested, the timeline, and "Correct this test" |

Backend (`records/RecordController.java`, `RecordRepository.java`): replies
carry `operatorName` and `testedByName`, and the search says `hasMore`. The
names are added on the way out; the stored, signed entries are unchanged.

Details worth knowing:

- **The filters are in the address**, so going back from a test keeps the search.
- **Dates are whole Indian days**, including the last one.
- **Only what changed is sent.** Sending a result marks it as entered by hand,
  so an untouched result is never sent.
- **Two people correcting the same test:** the second is refused (409) with a
  message to look at the newest version first. Nothing is overwritten.
- **A late analysis is shown as "Automatic"**, because no person made that entry.
- **If automatic analysis gave up** (the CV service refused the photo), the
  result page says so instead of waiting for ever.
- The kit filter lists the kits that are switched on. Old tests of a
  switched-off kit still appear in the list, under the kit's ID.

### How it was checked

- `npm test`: 33 logic tests (8 new). Backend: 71 tests (2 new: names without
  touching the signed record, and paging).
- End to end in headless Edge (phone size) on a throwaway database with the
  real backend and CV service: 22/22 checks, covering 22 tests over two pages,
  every filter, an operator's and an admin's correction, a clash between two
  people, and the chain still verifying afterwards.

## Piece 2: the new-test steps

| Steps by kit type | |
|---|---|
| Colour test | Kit → Details → Test (timer + photo) → Submit |
| Strip | Kit → Details → Test → **Strip box** → Submit |
| Instrument | Kit → Details → Photo of its screen → **Result typed in** → Submit |

| File (in `frontend/src/`) | What it does |
|---|---|
| `newtest/logic.js` | The rules, as plain tested functions: steps per kit type, timer phases, photo type and time checks, strip box, best GPS fix, detail checks, the upload |
| `newtest/NewTest.jsx` | The step-by-step screen; saves the unfinished test on the phone after every change; GPS runs from the start |
| `newtest/FormSteps.jsx` | Choose kit (DEMO / UNVERIFIED tags; list cached for offline), details, instrument result |
| `newtest/TestStep.jsx` | "Reagent added" → countdown → camera; photo preview and timing verdict |
| `newtest/StripBoxStep.jsx` | Drag a box over the strip's result window; panels numbered left to right |
| `newtest/ReviewStep.jsx` | Everything on one screen with Edit links; Submit |
| `newtest/hooks.js` | Clock, screen wake lock, GPS watch, photo preview |
| `db.js` | Storage on the phone (IndexedDB): the unfinished test now, the offline outbox in piece 4 |
| `pages/RecordView.jsx`, `labels.js` | The result: big coloured verdict, DEMO / UNVERIFIED banners, reason in plain words, "presumptive" note, panels, photo, details, photo SHA-256. A PENDING result re-checks every 15 s |

Details worth knowing:

- **Nothing is lost on a reload.** Some phones close the browser while the
  camera app is open; the test (with its photo) is saved on the phone after
  every change, per user, and deleted after a successful submit or "Discard".
- **Gallery photos are refused**: the photo's file time must not be before
  "Reagent added" (2 s tolerance). The capture time sent is that file time.
- **HEIC (iPhone "High Efficiency")** is refused with instructions to switch the
  camera to "Most Compatible" (JPEG); the backend accepts only JPEG, PNG, WebP.
- **The strip box matches what the CV service sees**: both the browser and
  OpenCV apply the camera's rotation tag (checked).
- **Kit batch and expiry are remembered** per kit on the phone, since the same
  box of kits is used all shift.
- **No location** (refused or no fix) still submits; the reason goes in `deviceInfo.gps`.
- **The location is not linked to an online map**: clicking a link would send
  evidence coordinates to an outside site.
- With no connection, Submit says so and keeps the test; piece 4 makes it
  upload by itself.

### How it was checked

- `npm test`: 25 logic tests (13 new: timer phases, photo type/time, strip
  box, GPS, details, upload contents).
- End to end in headless Edge (phone size, fake GPS) against the real backend
  and CV service, with synthetic card photos: 20/20 checks. Colour test →
  POSITIVE DEMO-PURPLE (calibration ΔE 0.39); strip with a dragged box →
  POSITIVE MOR, panel table; CV service stopped → PENDING with explanation,
  restarted → the page updated to the late ANALYSIS by itself; expired kit,
  empty fields and a gallery photo refused; draft survived a reload; no
  console errors. Chain verify afterwards: OK, 12 entries.

## Piece 1: login and the app frame

| File (in `frontend/src/`) | What it does |
|---|---|
| `session.js` | The saved login `{ token, expiresAt, user }`; drops it when expired or corrupt |
| `api.js` | Every backend call: adds the token, turns errors into readable text, "no connection" = status 0, a 401 logs out |
| `auth.jsx` | `AuthProvider` (login, logout, auto-logout at expiry, refresh name/role on start) and `RequireAuth` (role guard) |
| `hooks.js` | `useAuth`, `useOnline`, `useTick` |
| `format.js` | UTC → IST display, timer `m:ss` |
| `components/Layout.jsx` | Top bar with Online/Offline, name and role, log out, "login ends soon" warning (30 min before) |
| `pages/Login.jsx`, `Home.jsx`, `Account.jsx` | Login, a big button per task (by role), account details and password change |
| `App.jsx` | The screens and who may open them |

- **Home shows only what you may do.** Operators: New test, History, My account.
  Supervisors also: Verify. Admins also: Users, Test kits. The backend enforces
  the same rules; hiding buttons is only for convenience.
- **Look:** large text, 48 px+ touch targets, high contrast for sunlight, light
  and dark themes follow the phone's setting.
- **Logging in with no signal** gives a clear message: login needs the
  network, tests during the shift don't.

### How it was checked

- `npm test`: 12 logic tests (session expiry and garbage, error messages,
  IST times, timer format).
- Real browser (headless Edge, phone-sized, against the real backend): redirect
  to login, wrong password message, login → home, admin sees all tiles, still
  logged in after reload, account page, log out clears the saved login,
  protected page after logout → login. 9/9 passed.

**Windows note:** `npm test` goes through `scripts/test.mjs`, because Vitest
breaks when the terminal path starts with a lower-case `c:` (as VS Code opens it).

### Try it on your phone

1. Start the database, backend and frontend (README, "Run it").
2. Phone on the same Wi-Fi; open `https://<laptop-ip>:5173` (Vite prints it as
   "Network"); accept the certificate warning.
3. Log in. If the page doesn't load, allow Node.js through Windows Firewall
   for private networks.
