# Developing Shardbound

How to run, test and build the game locally. The [README](../README.md) says what the project is; [V2_SPEC.md](V2_SPEC.md) is the specification and [DECISIONS.md](DECISIONS.md) the reasons behind it.

## Prerequisites
- JDK 25 (`JAVA_HOME` set). Maven is downloaded by the wrapper.
- Node 24 and npm.
- Docker Desktop, running. It provides PostgreSQL and Mailpit for development and the Testcontainers database for integration tests.

## Quick start
From the repo root:
```powershell
npm install
npm run dev
```
This starts PostgreSQL 17 and Mailpit with Docker Compose, the API on http://localhost:8080 (Spring `dev` profile; Flyway migrates the schema on startup) and Vite on http://localhost:5173, which proxies `/api` to the API. Open http://localhost:5173. Mailpit's inbox is at http://localhost:8025.

Only need the database and mail server? Run `docker compose up -d`.

## Backend
```powershell
cd backend
.\mvnw.cmd test               # unit tests, ArchUnit, content schemas, OpenAPI export (no Docker needed)
.\mvnw.cmd verify             # + Testcontainers integration tests (needs Docker)
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"    # API only, on :8080; starts the compose services
```
`test` also exports the OpenAPI contract to `api/openapi.json`. Commit it when it changes; CI fails on drift.

## Frontend
```powershell
cd frontend
npm run gen:api      # regenerate TypeScript types from api/openapi.json (runs automatically before dev, build, typecheck and test)
npm run typecheck
npm test             # Vitest
npm run build
```

## End-to-end tests (Playwright)
```powershell
cd backend; .\mvnw.cmd -DskipTests package; cd ..
npm run e2e                     # starts PostgreSQL (compose) and its own backend on :18080
```
`resume.spec` kills and restarts the backend while reloading the page; `RESUME_CYCLES` sets how many times (5 by default, 20 in the nightly run).

## Configuration
Settings come from environment variables bound to Spring properties. [.env.example](../.env.example) lists them. The dev profile needs none: the compose file's localhost-only credentials are wired in automatically and are not secret. Never commit real secrets.

## Tools
```powershell
node tools/balance/progression.mjs     # progression model (V2_SPEC §10.2)

npm run content:check                  # every problem in content/, with file and line; content nobody can reach
npm run content:graph                  # dialogues as Mermaid charts in reports/dialogue/ (add -- brann for one)
npm run balance                        # every region against V2_SPEC §10.3; report in reports/balance/
npm run balance -- eldmere --build strength --skill average --seeds 5000
```
The first two need only the JDK. A full balance report takes one to two minutes; exit code 1 means that a gating target was missed.

- **A new region** needs a route file in `tools/balance/regions/`; copy `eldmere.json`. The tool names every creep, chest and Lantern the route forgets.
- **Content for a later phase** that nobody can reach yet goes into `tools/content/parked.json`.

## CI
GitHub Actions ([.github/workflows/ci.yml](../.github/workflows/ci.yml)) on every push and PR:
- backend `mvnw verify` on Java 25 with Testcontainers, then the OpenAPI drift check;
- frontend typecheck, Vitest, build, and the bundle and asset budgets on Node 24;
- the Playwright end-to-end suite in three layouts, with 5 backend restart cycles;
- a check that CREDITS.md covers every asset;
- gitleaks secret scanning and a Conventional Commits PR-title check.

A nightly run ([nightly.yml](../.github/workflows/nightly.yml)) adds 20 restart cycles and the performance budgets at 4× CPU throttle. It fails on a regression of more than 25 % against the median of the last five green nightlies, and a red nightly on `main` opens a `nightly-red` issue.

A second one ([balance.yml](../.github/workflows/balance.yml)) plays every region at 5,000 seeds and sends the playtest bot through the real server 20 times; a red night on `main` opens a `balance-red` issue. On a PR the backend job plays the targets at 1,000 seeds and shows the report in its summary.

Dependabot keeps dependencies current. release-please tags semver releases and writes `CHANGELOG.md`.

## Branches
`main` is the trunk. Each phase is one branch and one squash-merged PR. v1 is preserved at tag `v1-archive`.
