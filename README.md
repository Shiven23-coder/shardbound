# Shardbound

[![CI](https://github.com/Shiven23-coder/shardbound/actions/workflows/ci.yml/badge.svg)](https://github.com/Shiven23-coder/shardbound/actions/workflows/ci.yml)
[![Nightly](https://github.com/Shiven23-coder/shardbound/actions/workflows/nightly.yml/badge.svg)](https://github.com/Shiven23-coder/shardbound/actions/workflows/nightly.yml)
[![Release](https://img.shields.io/github/v/release/Shiven23-coder/shardbound?sort=semver)](CHANGELOG.md)

Designed and built by Shiven, with Claude Code as an AI pair programmer; every change goes through review, tests and the decision log.

A dark-fantasy RPG for phone and desktop browsers. You carry the Heartshard across the six regions of Valdren. You see every foe coming, and walking into one starts a turn-based battle. You rest at Lanterns and spend Shards on attributes and weapons. You drop every Shard you hold when you die, and can win them back where you fell. **The server decides every outcome; the browser only renders it.**

![The Ashen Herald: the boss bar warns of a telegraphed blow, and Guard is the answer](docs/media/desktop-herald.png)

| Phone, upright | Phone, sideways |
|---|---|
| <img src="docs/media/portrait-battle.png" width="220" alt="A battle on a phone held upright: the arena above, the battle menu in the control deck below"> | <img src="docs/media/landscape-compare.png" width="560" alt="A phone held sideways: Compare in the Bag, the Woodcutter's Hatchet at +2 against the Rusty Shortsword"> |

**Built so far (latest release):** Eldmere, the first region, from the storm night to its boss, the Ashen Herald. It has 7 creeps, 2 Lanterns, chests with gear, a smith who tempers weapons, a two-phase boss with telegraphs and an intro cutscene, the merchant's secret ending, and the epilogue after the Herald. It [runs locally](#run-it-locally) for now; there is no hosted build until staging. The other five regions follow ([roadmap](#status)).

## What to look at

| | Where |
|---|---|
| **Server-authoritative rules.** The client sends intents and walks tile by tile; the server validates every step, exit, encounter, chest and battle action (speed check, range, mode). The frontend contains no damage maths, encounter rolls or loot. | [§4.11](docs/V2_SPEC.md#411-server-validated-world-events) · [P-51](docs/DECISIONS.md#p-51--tile-step-movement) · [`GameEngine`](backend/src/main/java/com/shardbound/engine/GameEngine.java) |
| **A framework-free engine.** The engine, combat, quest, rules and save packages import no Spring, `jakarta.*` or `java.sql`. An ArchUnit test enforces it, and persistence goes through ports. | [`ArchitectureTest`](backend/src/test/java/com/shardbound/ArchitectureTest.java) |
| **Retries are safe.** Every request that changes a run carries an `Idempotency-Key`. A request resent after a dropped connection is applied once, and a key reused with a different body is refused. | [P-56](docs/DECISIONS.md#p-56--idempotency-keys-in-detail) |
| **Hand-written SQL.** JdbcClient, Flyway migrations and no ORM. Saves are versioned JSONB documents, upgraded step by step on load and pinned by golden fixtures. | [`SaveUpgrader`](backend/src/main/java/com/shardbound/save/SaveUpgrader.java) · [schema](docs/V2_SPEC.md#6-schema-flyway-hand-written-sql-player-data-only) |
| **Content is data.** Creeps, skills, bosses, dialogue, cutscenes, balance and Tiled maps are JSON, schema-validated and cross-checked at startup (dead flags, unreachable nodes, map objects). | [`content/`](content) |
| **Balance is tested.** Battles are seeded and reproducible. A simulated player goes through Eldmere on the real engine, 1,000 times for each kind of player, and CI holds the difficulty bands: creep fights of 3–6 turns, and 70–85 % first-try wins against the Herald when guarding (35–50 % when not). The same player also goes through the real server over HTTP. | [`eldmere.json`](tools/balance/regions/eldmere.json) · [`RegionBalanceTest`](backend/src/test/java/com/shardbound/tools/sim/RegionBalanceTest.java) · [P-78](docs/DECISIONS.md#p-78--the-balance-simulator-regions-are-played-targets-judged-by-their-range) · [§10](docs/V2_SPEC.md#10-playtime-budget-and-progression) |
| **One contract.** The OpenAPI document is generated from the server, and the TypeScript client is generated from it. CI fails if they drift. | [P-07](docs/DECISIONS.md#p-07--openapi-contract-and-generated-typescript-client) · [`api/openapi.json`](api/openapi.json) |
| **Tested at every level.** Backend unit tests and Testcontainers integration tests on PostgreSQL 17, Vitest, and Playwright end-to-end tests in three layouts (desktop, phone upright, phone sideways). Some tests kill and restart the backend mid-game. A nightly run measures frame time and battle start at 4× CPU throttle and fails on a regression against the median of the last five green nights. | [`e2e/`](e2e) · [P-36](docs/DECISIONS.md#p-36--predictable-checks-gate-prs-performance-runs-nightly) · [P-72](docs/DECISIONS.md#p-72--the-nightlys-baseline-the-median-of-the-last-five-green-nightlies) |
| **Mobile first.** Each orientation has its own layout, every touch target is at least 48 px, controls follow the input in use (keyboard, gamepad, touch), and a reduce-motion setting is honoured everywhere. | [§4.16](docs/V2_SPEC.md#416-mobile-and-pwa) |
| **A lean client.** Phaser is lazy-loaded from a custom build that ships only the modules the game uses. Bundle, asset and audio budgets are checked in CI. | [P-60](docs/DECISIONS.md#p-60--shardbounds-own-phaser-build) · [`check-bundle.mjs`](tools/ci/check-bundle.mjs) |
| **Supply-chain hygiene.** Secret scanning (gitleaks), third-party actions pinned to commit SHAs, Dependabot, Conventional Commits and release-please. The target is OWASP ASVS 5.0 Level 1. | [`.github/workflows`](.github/workflows) |

Every design choice is written down with its reasons: [docs/DECISIONS.md](docs/DECISIONS.md) holds 70+ numbered decisions. [docs/V2_SPEC.md](docs/V2_SPEC.md) is the specification.

## Architecture

```mermaid
flowchart LR
  subgraph Browser
    UI["React: HUD, menus, dialogue, battle box"]
    Scene["Phaser 4: world and battle scenes"]
  end
  subgraph Server["Spring Boot 4.2 · Java 25"]
    Web["REST controllers · idempotency · sessions"]
    Engine["Engine (framework-free): world, battle, quests, saves"]
    Content["Content loader: JSON + Tiled maps, validated"]
    Ports["Ports → JdbcClient"]
  end
  DB[("PostgreSQL 17: players, JSONB saves, active runs")]
  UI -- "intents (keyed POSTs)" --> Web
  Web -- "the game view" --> UI
  UI <--> Scene
  Web --> Engine --> Ports --> DB
  Content --> Engine
```

## Tech

Spring Boot 4.2 on Java 25 · JdbcClient and Flyway · PostgreSQL 17 · springdoc-openapi · JUnit 5, Testcontainers, ArchUnit · TypeScript, React, Phaser 4, Vite, Vitest, Playwright · Docker Compose · GitHub Actions. Why each was chosen: [docs/TECH_STACK.md](docs/TECH_STACK.md).

## Status

Each phase is one branch, one squash-merged PR and a `0.x` release. The game launches once, complete, as 1.0 ([P-66](docs/DECISIONS.md#p-66--no-public-alpha-one-launch-complete-as-10)).

| Done | Next |
|---|---|
| Platform, world and dialogue, battles, Lanterns and death, the gear slice, the Eldmere boss, Gear II (smithing, quick slots) | Content tools → private staging and the first playtest → the other five regions → accounts → polish → **1.0** |

## Run it locally

You need JDK 25, Node 24 and Docker Desktop.

```powershell
npm install
npm run dev
```

This starts PostgreSQL and Mailpit (Docker Compose), the API on :8080 and Vite on http://localhost:5173. The developer guide (tests, end-to-end runs, configuration, CI) is in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Credits and licence

Art and sound are from CC0 packs, listed in [CREDITS.md](CREDITS.md). The code, story and original art are © 2026 Shiven23-coder, all rights reserved. They are published to be read and reviewed as a portfolio. No licence is granted beyond what GitHub's Terms of Service allow (viewing and forking on GitHub).
