# Step 2: Login & operator identity

_Built 2026-12-02._

## Goal

Every request to the backend comes from a known person with a known role.
From Step 6, a test record's operator is taken from the login itself, never
from a form field (decision 5).

## What was built

| Piece | File(s) | What it does |
|---|---|---|
| Libraries | `backend/pom.xml` | Spring Security, its built-in JWT support (`oauth2-resource-server`), bean validation. No hand-written JWT code. |
| Security rules | `security/SecurityConfig.java` | Who may call what. JWT encoder/decoder (HS256 only), BCrypt. Refuses to start without a real `JWT_SECRET`. |
| Tokens | `security/TokenService.java` | Issues the 8-hour token after login. |
| Per-request check | `security/CurrentUserConverter.java` | Turns a valid token into the logged-in user, **read fresh from the DB**. Rejects disabled accounts. |
| Logged-in user | `security/CurrentUser.java` | What controllers receive with `@AuthenticationPrincipal`. |
| Users | `users/*` | Model, plain-JDBC repository, password policy, admin API. |
| First admin | `users/AdminBootstrap.java` | Creates the ADMIN from `.env` when the users table is empty (decision 14). |
| Login | `auth/AuthController.java` | Login, `me`, change own password. |
| Throttle | `auth/LoginThrottle.java` | 5 wrong passwords in 5 min blocks that username (HTTP 429). |
| Tests | `auth/AuthAndUsersTests.java`, `auth/LoginThrottleTests.java` | 21 new tests (36 in total). |

All paths are under `backend/src/main/java/com/fielddruglogger/`.

## The API

| Method | Path | Who | What |
|---|---|---|---|
| POST | `/api/auth/login` | anyone | `{username, password}` → `{token, tokenType, expiresAt, user}` |
| GET | `/api/auth/me` | logged in | Who this token belongs to |
| POST | `/api/auth/password` | logged in | `{currentPassword, newPassword}` → 204 |
| GET | `/api/users` | ADMIN | List accounts (never password hashes) |
| POST | `/api/users` | ADMIN | `{username, fullName, badgeNo?, password, role}` → 201 |
| PATCH | `/api/users/{id}` | ADMIN | Any of `{fullName, badgeNo, role, enabled, password}` |
| GET | `/api/health`, `/actuator/health` | anyone | Unchanged |

Every other endpoint (all of Steps 3-6) requires a token automatically.
Send it as the header `Authorization: Bearer <token>`.

| Answer | Means |
|---|---|
| 401 | No token, bad token, expired, or account disabled. Log in again. |
| 403 | Logged in, but your role isn't allowed here. |
| 429 | Too many failed logins. Wait for `Retry-After` seconds. |

## How a request is checked

```
request ──► read "Authorization: Bearer <token>"
        ──► signature valid (HS256, our JWT_SECRET)?  issuer right?  not expired?   (JwtDecoder)
        ──► load user by id from DB; exists and enabled?                            (CurrentUserConverter)
        ──► role allowed for this URL?                                              (SecurityConfig)
        ──► controller
```

## Why these choices

- **BCrypt, not SHA-256, for passwords.** SHA-256 is built to be fast, so
  stolen hashes can be guessed billions of times per second. BCrypt cost 12
  takes about 0.25 s per guess, and each hash has its own random salt.
  - Passwords must be 12+ characters. They are capped at **72 bytes**, because
    BCrypt silently ignores anything past that.
  - Tests use cost 4 so they stay fast.
- **The token is readable, not secret.** Decode the middle part of any token
  and you'll see `{"iss":..., "sub": <user id>, "role":..., "exp":...}`. The
  signature stops it being *changed*, not *read*. So it holds identity only.
- **The role inside the token isn't trusted.** The server re-reads the user
  on every request. Disabling an officer or changing a role works
  immediately, even on tokens already issued (both tested). It costs one
  indexed query per request.
- **Two different keys, two different jobs.** `JWT_SECRET` (HS256) proves
  "this request is from someone who logged in". The Ed25519 key in Step 6
  proves "this record wasn't changed". They are never shared.
- **The token goes in a header, not a cookie.** The browser never sends it
  automatically, so a CSRF attack has nothing to ride on, and CSRF
  protection is switched off. The trade-off: a script injected into the page
  (XSS) could read it from `sessionStorage`. React escapes output by default,
  which keeps that unlikely.
- **No refresh tokens.** A token lasts one 8-hour shift, then the officer logs
  in again. That's simpler, and there's no long-lived secret on a field phone.
- **Login doesn't reveal which usernames exist.** An unknown username, a wrong
  password and a disabled account all get the same reply. An unknown user is
  still checked against a dummy BCrypt hash, so even the response *time* is
  the same.
- **An admin can't demote or disable themselves.** Every such change is made
  by an enabled admin to *someone else*, so at least one admin always remains.
- **Users change their own password.** After that, not even the admin who
  created the account knows it. That's what makes "operator X ran this
  test" meaningful.

## Known limits (honest list for the viva)

- **A password reset doesn't cancel tokens already issued.** A stolen token
  works until it expires (at most 8 h) unless the account is *disabled*,
  which does cut it off at once. Fixing this fully needs a
  `password_changed_at` column checked on each request.
- **The throttle lives in memory.** A restart clears it, and it only works
  with one backend instance, which is our setup. Someone who knows a
  username can lock that officer out for 5 minutes.
- **Changing `JWT_SECRET` logs everyone out.** That's sometimes useful
  (emergency "kick everyone").

## How to test it

```powershell
cd backend; .\mvnw.cmd test        # 36 tests (Docker must be running)
```

By hand, with the backend running (`.\mvnw.cmd spring-boot:run`):

1. The first start logs `Created the first ADMIN account 'admin' from .env`.
2. In Postman: `POST http://localhost:8080/api/auth/login` with body
   `{"username":"admin","password":"<ADMIN_PASSWORD from .env>"}`. Copy
   `token`.
3. `GET http://localhost:8080/api/auth/me`. Without a token you get **401**.
   Under Authorization → Bearer Token, paste the token and you get your user.
4. Paste the token into https://jwt.io to see the readable payload. Change a
   letter in the payload and send it again: **401**.
5. `POST /api/users` to create an OPERATOR, log in as them, and try
   `GET /api/users`: **403**.

Verified against the dev database on 2026-12-02.

## Next: Step 3 (Test profiles)

API to list profiles (all users) and publish new versions (admin), using
the versioning from Step 1.
