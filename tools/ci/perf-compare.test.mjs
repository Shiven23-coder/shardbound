import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { compare } from './perf-compare.mjs';

const BASELINE = { p95FrameCpuMs: 7, battleStartColdMs: 360, battleStartWarmP95Ms: 370 };
const RUN = { runnerFactor: 1, p95FrameCpuMs: 7.2, battleStartColdMs: 350, battleStartWarmP95Ms: 380 };

/** Runs the script on these files; a missing one is not written. */
function run(perf, { baseline = BASELINE, playwright = 'success' } = {}) {
  const dir = mkdtempSync(path.join(tmpdir(), 'perf-compare-'));
  try {
    const files = ['perf', 'baseline', 'night'].map((name) => path.join(dir, `${name}.json`));
    if (perf) writeFileSync(files[0], JSON.stringify(perf));
    writeFileSync(files[1], JSON.stringify(baseline));
    const script = fileURLToPath(new URL('./perf-compare.mjs', import.meta.url));
    const { status } = spawnSync(process.execPath, [script, ...files], { env: { ...process.env, PLAYWRIGHT_OUTCOME: playwright } });
    return { status, night: JSON.parse(readFileSync(files[2], 'utf8')) };
  } finally {
    rmSync(dir, { recursive: true });
  }
}

test('each time is compared with its own limit on this runner', () => {
  const results = compare({ ...RUN, battleStartColdMs: 451 }, BASELINE, 0.25);
  assert.deepEqual(results.filter((result) => result.over), [{ check: 'battleStartColdMs', ms: 451, limitMs: 450, over: true }]);
  assert.ok(compare({ ...RUN, runnerFactor: 1.22, battleStartColdMs: 451 }, BASELINE, 0.25).every((result) => !result.over));
});

test('a good run exits 0 and leaves an empty list of regressions', () => {
  assert.deepEqual(run(RUN), { status: 0, night: { testsPassed: true, regressions: [] } });
});

test('a regression exits 1 and is kept for the next night', () => {
  const { status, night } = run({ ...RUN, p95FrameCpuMs: 9.5 });
  assert.equal(status, 1);
  assert.deepEqual(night, { testsPassed: true, regressions: [{ check: 'p95FrameCpuMs', ms: 9.5, limitMs: 8.75 }] });
});

test('a failed test is kept apart from the times', () => {
  assert.deepEqual(run(RUN, { playwright: 'failure' }).night, { testsPassed: false, regressions: [] });
});

test('times that cannot be compared exit 1 and are not an empty list', () => {
  const { runnerFactor, ...noFactor } = RUN;
  const { battleStartColdMs, ...noCold } = RUN;
  for (const broken of [run(null), run(noFactor), run(noCold), run(RUN, { baseline: {} })]) {
    assert.deepEqual(broken, { status: 1, night: { testsPassed: true, regressions: null } });
  }
});
