# Step 0: Foundation

_Built 2026-11-29._

## Goal

Get all three apps, the database and the config pattern running **before** any
real features exist. If something breaks in a later step, you then know the
cause is the new code, not the toolchain.

## What was built

| Piece | Files | What it does |
|---|---|---|
| Backend skeleton | `backend/` | Spring Boot 4.0.10, Java 25, generated from start.spring.io (dependencies: Web MVC, Actuator). Package `com.fielddruglogger`. |
| Backend health endpoint | `backend/src/main/java/com/fielddruglogger/health/HealthController.java` | `GET /api/health` returns `UP`, plus the server clock (the server time is the authoritative one, decision 4). |
| Backend config | `backend/src/main/resources/application.properties` | Port and CV URL read from environment variables, with local defaults. Actuator exposes only `/actuator/health`. |
| CV service skeleton | `cv-service/app/main.py` | FastAPI app. `GET /health` reports the Python, OpenCV and numpy versions, which proves the image libraries load. |
| Pinned Python dependencies | `cv-service/requirements.txt`, `requirements-dev.txt` | Exact versions, so the laptop and Docker install the same thing (decision 18). Test tools are kept separate, out of the production image. |
| Frontend skeleton | `frontend/` | Vite 8 + React 19 (JS). The demo page is replaced with a mobile-first status card that calls `/api/health`. |
| Dev proxy | `frontend/vite.config.js` | Vite forwards `/api/*` to `localhost:8080`, so the browser only ever sees one origin and there's no CORS setup. Caddy plays the same role in production. |
| Dev database | `deploy/docker-compose.dev.yml` | Postgres 17 in Docker, bound to `127.0.0.1` only, with a named volume and a healthcheck. |
| Config pattern | `.env.example`, `.gitignore` | All settings come from `.env`, which is git-ignored. The example file holds only placeholders (decision 14). |
| Tests | `HealthControllerTests.java`, `cv-service/tests/test_health.py` | One smoke test per service. |

## Why these choices

- **Only the DB runs in Docker during dev.** The apps run natively, so a code
  change takes seconds to restart, not an image rebuild. Step 8 containerises
  everything.
- **`127.0.0.1:5432` and not `5432`.** A plain `5432:5432` would publish
  Postgres to your whole Wi-Fi network. Binding to localhost keeps it private.
  This matters even more on the real server.
- **`opencv-python-headless`.** The normal `opencv-python` package bundles GUI
  window code that a server never uses. Headless is smaller and has fewer
  system dependencies in Docker.
- **Python 3.14 everywhere.** All the libraries install fine on 3.14, and
  matching Docker to the laptop removes a whole class of "works locally, breaks
  on deploy" bugs.
- **No database dependency in the backend yet.** If JPA/Flyway were added
  now, the backend would refuse to start without DB config. That gets wired up
  properly in Step 1, together with the migrations.

## How to test it

Follow the README's "Running locally" section, then:

| Check | Expected |
|---|---|
| http://localhost:8080/api/health | `{"status":"UP","service":"backend","serverTime":...}` |
| http://localhost:8000/health | `{"status":"UP","service":"cv-service","python":"3.14.10","opencv":"5.1.0",...}` |
| http://localhost:5173 | Page shows **Backend: UP** and the server time |
| `docker ps` | `fdl-dev-postgres-1 ... (healthy) 127.0.0.1:5432->5432/tcp` |
| `.\mvnw.cmd test` / `pytest` | All pass |

All of the above were verified on 2026-11-29.

## Known notes

- Backend tests print a Mockito "self-attaching agent" warning on JDK 25.
  It's harmless for now. A future JDK will block it, and the fix is a small
  surefire config change.
- `pytest` prints a Starlette warning suggesting `httpx2` instead of `httpx`
  for the test client. It's harmless, and we're staying on `httpx` until that
  package has been checked.

## Next: Step 1 (Database)

Flyway migrations, the tables, the 3-layer append-only rules (app code, grants,
trigger), the restricted app DB user, and seed data. The backend will load
`.env` directly via `spring.config.import`.
