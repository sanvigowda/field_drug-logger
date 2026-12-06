# Step 7: Frontend (the app on the phone)

_Started 2026-12-06. Built in five pieces, each committed and tried on a phone._

| Piece | What | Status |
|---|---|---|
| 1 | Login, app frame, home, my account | **Done 2026-12-06** |
| 2 | New test: kit → details → reagent timer → camera → strip box → submit | Next |
| 3 | Result screen, history, test timeline, corrections | |
| 4 | Offline mode: installable app, tests saved on the phone, auto-upload | |
| 5 | Supervisor (verify) and admin (users, kits) screens | |

## Decisions (PROJECT_CONTEXT 41-47)

| # | Question | Choice |
|---|---|---|
| 41 | How is the photo taken? | The phone's own camera app (full resolution). A photo older than "Reagent added" is refused. |
| 42 | Where is the login kept? | `localStorage` for the 8-hour shift, so offline mode survives the app closing. Cleared on logout and at expiry. |
| 43 | Read window | Camera opens when the window opens; countdown; a late photo is allowed with a red warning (CV marks it INVALID). Screen kept awake. |
| 44 | GPS | Optional: shown with accuracy; with no fix the test is still saved, marked "no location". |
| 45 | Testing on a phone | Dev server on HTTPS with a self-signed certificate. |
| 46 | No signal | Tests saved on the phone and uploaded when the signal returns, under the same operator. |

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
