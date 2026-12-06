# Field Drug-Testing Logger

A mobile-first web app that makes field colour-test drug kits objective and
verifiable. The officer photographs a used kit next to a reference colour card,
and the system calibrates the colours, classifies the result, and saves a signed,
hash-chained, tamper-evident record.

> Prototype for a college project, not forensically certified. A lab test is
> still the legal standard.

Full background, decisions and build plan: [docs/PROJECT_CONTEXT.md](docs/PROJECT_CONTEXT.md).
What each build step added: `docs/step-N.md`.

## Repo layout

| Folder | What | Tech |
|---|---|---|
| `backend/` | System of record: API, auth, records, signing | Java 25, Spring Boot 4.0, Maven wrapper |
| `cv-service/` | Stateless image analysis (internal only) | Python 3.14, FastAPI, OpenCV |
| `frontend/` | Mobile-first web UI | React + Vite (JavaScript) |
| `db/` | Database notes (migrations live in the backend) | PostgreSQL 17, Flyway |
| `deploy/` | Docker Compose files (dev now, production in Step 8) | Docker, Caddy |
| `docs/` | Project context and per-step notes | |

## Prerequisites

- Java 25 (no global Maven needed, the project uses `mvnw`)
- Python 3.14 (`py -3.14`)
- Node 24 + npm
- Docker Desktop (with WSL2)

## First-time setup (Windows, PowerShell)

```powershell
# 1. Config: copy the example and put real passwords in .env (never committed)
copy .env.example .env
#    Then set JWT_SECRET to a random value (the backend won't start without it):
#    python -c "import secrets; print(secrets.token_urlsafe(48))"
#    and set ADMIN_PASSWORD (12+ characters) for the first admin login.

# 2. Python environment for the CV service
cd cv-service
py -3.14 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-dev.txt
cd ..

# 3. Frontend packages
cd frontend
npm install
cd ..
```

## Running locally

Use four terminals, all starting at the repo root:

```powershell
# Terminal 1: database (Docker)
docker compose --env-file .env -f deploy/docker-compose.dev.yml up -d

# Terminal 2: backend on http://localhost:8080
cd backend; .\mvnw.cmd spring-boot:run

# Terminal 3: CV service on http://localhost:8000
cd cv-service; .\.venv\Scripts\python.exe -m uvicorn app.main:app --reload --port 8000

# Terminal 4: frontend on https://localhost:5173
cd frontend; npm run dev
```

Open https://localhost:5173 and accept the certificate warning once (it is a
self-signed development certificate; camera and GPS need HTTPS). Log in with
`ADMIN_USERNAME` / `ADMIN_PASSWORD` from `.env`.

**On your phone:** same Wi-Fi as the laptop, open `https://<laptop-ip>:5173`
(Vite prints the address as "Network"), accept the warning. If it doesn't load,
allow Node.js through Windows Firewall on private networks.

| Check | URL |
|---|---|
| Backend | http://localhost:8080/api/health |
| CV service | http://localhost:8000/health (API docs at `/docs`) |
| Through the frontend proxy | https://localhost:5173/api/health |

Stop the database with `docker compose -f deploy/docker-compose.dev.yml down`.
Your data stays in the named volume. Adding `-v` deletes it.

## Signing key

The backend creates an Ed25519 signing key in `keys/` on first start
(git-ignored). **Back it up.** Records signed with it can always be checked
with its public key (`GET /api/keys`), but without the private key no one can
sign as this server again. See [docs/step-6.md](docs/step-6.md).

## The reference card

Print `docs/card/FDL-CARD-1-print.svg` at **100% (actual size)** on matte
paper, and check that the ruler on the card measures 50 mm. The same sheet
has demo samples for showing the app without real kits. See
[docs/step-4.md](docs/step-4.md).

## Tests

Backend tests need Docker running: they start a temporary Postgres 17
container (Testcontainers) and never touch your dev database.

```powershell
cd backend; .\mvnw.cmd test
cd cv-service; .\.venv\Scripts\python.exe -m pytest
cd frontend; npm test; npm run lint; npm run build
```
