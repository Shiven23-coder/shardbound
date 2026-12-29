# CLAUDE.md — Shardbound

## Vision
Shardbound is a 2D top-down, walkable dark-fantasy RPG on 32×32 pixel art: carry the Heartshard across six regions of Valdren.
Visible foes start server-authoritative, turn-based battles in a classic monster-battler layout, with elements, statuses, skills and two-phase bosses.
Souls-like progression: rest at Lanterns, spend Shards on six attributes and weapon upgrades, and risk them as Lost Shards on every death.
It is a public, mobile-first web game and a flagship portfolio piece: guest and Google accounts, anonymous telemetry, a balance simulator and a playtest bot.

**Specs:** `docs/V2_SPEC.md` is the source of truth. `docs/PROJECT_SPEC.md` is the historical v1 spec; its engine rules (conditions, ConditionGroup, effects, quest state machine, combat, endings) still apply where V2_SPEC does not override them. Read the sections for the current phase before writing code. If a spec and a request conflict, ask before acting.
Decision history: `docs/DECISIONS.md` (P-01 … P-75 win over older entries).

## Tech
- Backend: **Spring Boot 4.2** on **Java 25**; **JdbcClient** with hand-written SQL; **Flyway via Spring**; springdoc-openapi; JUnit 5, **Testcontainers**, ArchUnit.
- Database: **PostgreSQL 17**, player data only (JSONB saves, `active_run`). Content is JSON in `content/`, validated against `content/schema/` and loaded at startup.
- Frontend: **TypeScript**, React (HUD, menus, dialogue, auth), Phaser 4 (world and battle, lazy-loaded; own build, P-60), Vite, Vitest, Playwright. The API client is **generated from `api/openapi.json`** (openapi-typescript + openapi-fetch).
- Ops: **Docker Compose** (postgres + mailpit for dev), GitHub Actions, Dependabot, gitleaks, release-please, Cloudflare Turnstile, Sentry.

## Why the rules below exist
The project is judged as a product: players on phones, and reviewers reading a public repo. The rules keep it correct, secure, maintainable and pleasant to play.

## Rules
1. **The server owns the game rules.** The client renders server views, sends intents and moves the player tile by tile (P-51); the server validates every event (V2_SPEC §4.11). No damage math, encounter rolls, loot or quest logic in the frontend.
2. **Engine packages are framework-free.** No Spring, `jakarta.*` or `java.sql` in `engine`, `combat`, `quest`, `rules`, `dialogue`, `world`, `item`, `model`, `ds`, `event`, `achievement`, `content`, `exception`, `save`, `view`. ArchUnit enforces it; persistence goes through `engine/port/`.
3. **JdbcClient + hand-written SQL.** No JPA, Hibernate or other ORM. Never edit a merged migration; add a new one.
4. **Multi-row writes run in one transaction** (`@Transactional`), including every account change with its `email_outbox` row.
5. **Content and balance are data:** schema-validated JSON (and Tiled `.tmj`) in `content/`. Never hardcode content or balance in Java or TypeScript.
6. **Production-quality code.** Clear names, small units, no dead code. Complexity notes only on non-obvious algorithms.
7. **Tests cover behaviour.** A bug fix starts with a failing test. Never weaken or delete a test to make it pass.
8. **Security:** OWASP ASVS 5.0 Level 1. No secrets in git; configuration comes from environment variables (`.env.example` lists them); gitleaks runs in CI.
9. **Conventional Commits**, one branch and one PR per phase, green CI before merge, semver releases with a CHANGELOG.
10. **Libraries are chosen on merit.** Name every new runtime dependency with its reason and get my OK before adding it.
11. **Mobile-first UI:** touch controls, landscape responsive layout, touch targets ≥ 48 px, the V2_SPEC §4.13 performance budget.
13. **Phaser is our own build (P-60).** Any Phaser class, game object, factory or plugin used for the first time must be added to `frontend/src/world/phaserBuild.cjs` and covered by an e2e or scene test: a missing module fails only at runtime.
12. **Report every phase:** files changed and why, how to run it, what was verified, and known gaps.

## Environment
- Windows, PowerShell
- JDK 25, Maven wrapper (`mvnw.cmd`), Node 24, Docker Desktop (needed for `npm run dev` and `mvnw verify`)
- Branches: `main` is the trunk; v1 is tag `v1-archive`; each phase gets one branch and one PR into `main`

## Common commands
```powershell
# Everything for local dev (repo root): PostgreSQL + Mailpit via compose, API on :8080, Vite on :5173
npm install; npm run dev

# Backend
cd backend; .\mvnw.cmd test               # unit tests, ArchUnit, content schemas, OpenAPI export (no Docker)
cd backend; .\mvnw.cmd verify             # + Testcontainers integration tests (needs Docker)
cd backend; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"   # API only; starts compose itself

# Frontend (types are generated from api/openapi.json first)
cd frontend; npm run typecheck; npm test; npm run build

# End-to-end (build the jar first: cd backend; .\mvnw.cmd -DskipTests package)
npm run e2e                               # Playwright; own backend on :18080; RESUME_CYCLES=20 for the nightly depth

# Dev services only
docker compose up -d
```

## Workflow
- **Phase gates:** finish one phase at a time (V2_SPEC §12). A phase is done when its acceptance criteria pass, all tests are green and the game is playable. Do not start the next phase until I say so.
- Start each phase in plan mode: list the files you will create or change, then wait for my OK.
- Don't add features outside the spec. Put ideas under a "Suggestions" heading instead.
- Commit after each working step with a Conventional Commit message (e.g. `feat(world): validate exit events with a speed check`).
- Run the tests before saying something is done.
- End each phase with the rule 12 report.
- **Merging without asking:** once all checks are green, you may merge Dependabot minor/patch PRs and test-only, CI-only or docs-only PRs. Report each merge in your next status.
- **Ask me first** before merging anything that changes gameplay, `content/`, saves, the API, security or repo settings, and every major version bump.

## Parallel streams
Three phases run at the same time, each in its own session, branch and worktree. This revises P-66's order: V8 starts before PLAYTEST 1. For these three, small PRs replace rule 9's one PR per phase. Everything else above still applies: start in plan mode and wait for my OK, and ask me first before the merges listed under Workflow.

| Stream (session) | Branch | Worktree | Decisions | May change | Must not change |
|---|---|---|---|---|---|
| **A (Tools): V10a content tools** | `v10a-content-tools` | `S:\Shardbound-wt\v10a` | P-78 to P-81 | the tools, and new tool configs | the save format, the API, `content/` schemas |
| **B (Staging): S1 private staging** | `s1-staging` | `S:\Shardbound-wt\s1` | P-82 to P-86 | the feedback API, deployment files and database migrations | the save format, gameplay |
| **C (Map): V8 navigation** | `v8-navigation` | `S:\Shardbound-wt\v8` | P-87 to P-91 | the save format and `content/` schemas; until it merges, no other stream may | |

The coordinator session is **Main**.

Rules for all three:
- Merge `main` into your branch at least daily. Keep PRs small.
- Never hand-merge `api/openapi.json` or the generated client: merge `main`, then regenerate them.
- A V2_SPEC section belongs to the stream whose phase it describes.
- Entries in `docs/DECISIONS.md` stay in P-number order. Use only your own numbers.
- Database migrations are owned by Staging for now: no other session adds a Flyway migration without asking.
- If you need something another stream owns, stop and tell the owner instead of doing it.
- Each stream reports to the owner separately. Main owns the merges of release PRs and Dependabot PRs.

## Current phase
**V10a, S1 and V8, in parallel** (see Parallel streams; V6b merged via PR #41 and released as 0.6.0; its phone checks are deferred and must pass before PLAYTEST 1, see `docs/REAL_DEVICE_CHECKLIST.md`) (update this line as we progress)
