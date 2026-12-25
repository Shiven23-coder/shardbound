import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { baselineOf, baselineRuns } from './perf-baseline.mjs';
import { LIMITS, REFERENCE_CALIBRATION_MS, regressionLimit, runnerFactor } from './perf-limits.mjs';

const MAX_REGRESSION = JSON.parse(readFileSync(new URL('../../content/balance.json', import.meta.url), 'utf8')).budgets.performance.maxRegression;
const FIRST_RUNS = JSON.parse(readFileSync(new URL('./perf-first-runs.json', import.meta.url), 'utf8')).runs;

// The nights of December 2026. Their times are measured: from the perf-numbers artifacts, and for the red 23 and 25
// from the failure traces (warm p95) and the log. Their factors are estimated, because no night timed the benchmark:
// from how long the 11 ordinary desktop tests took, which on 14 runners followed the benchmark with r = 0.95. Cold is
// the one sample those nights took.
const NIGHTS = {
  6: { runnerFactor: 0.93, battleStartColdMs: 440, battleStartWarmP95Ms: 432, p95FrameCpuMs: 7.67 },
  12: { runnerFactor: 0.82, battleStartColdMs: 381, battleStartWarmP95Ms: 368, p95FrameCpuMs: 6.88 },
  16: { runnerFactor: 0.91, battleStartColdMs: 417, battleStartWarmP95Ms: 446, p95FrameCpuMs: 7.71 },
  18: { runnerFactor: 0.89, battleStartColdMs: 429, battleStartWarmP95Ms: 438, p95FrameCpuMs: 7.3 },
  19: { runnerFactor: 1.27, battleStartColdMs: 422, battleStartWarmP95Ms: 511, p95FrameCpuMs: 9.02 },
  20: { runnerFactor: 0.77, battleStartColdMs: 261, battleStartWarmP95Ms: 261, p95FrameCpuMs: 5.91 },
  21: { runnerFactor: 0.92, battleStartColdMs: 282, battleStartWarmP95Ms: 302, p95FrameCpuMs: 6.37 },
  22: { runnerFactor: 0.94, battleStartColdMs: 275, battleStartWarmP95Ms: 301, p95FrameCpuMs: 6.62 },
  23: { runnerFactor: 1.27, battleStartColdMs: 483, battleStartWarmP95Ms: 469 },               // the frame test passed; its number is lost
  24: { runnerFactor: 0.75, battleStartColdMs: 220, battleStartWarmP95Ms: 247, p95FrameCpuMs: 4.97 },
  25: { runnerFactor: 1.26, battleStartColdMs: 383, battleStartWarmP95Ms: 449, p95FrameCpuMs: 8.119 },
};
const nights = (...days) => days.map((day) => NIGHTS[day]);

/** The fields of `run` that are over their limit. */
function regressions(run, baseline) {
  return Object.keys(LIMITS).filter((field) => run[field] !== undefined
    && run[field] > regressionLimit(field, baseline[field], run.runnerFactor, MAX_REGRESSION));
}

function slowedDown(run, by) {
  return { ...run, ...Object.fromEntries(Object.keys(LIMITS).filter((field) => run[field]).map((field) => [field, run[field] * by])) };
}

/** The baseline's own times on a runner of this factor: a night when the game did not change. */
function nightAt(factor, baseline) {
  return { runnerFactor: factor, ...Object.fromEntries(Object.keys(LIMITS).map((field) => [
    field, baseline[field] * factor ** LIMITS[field].followsRunner])) };
}

test('23 December, red on a slow runner with no slowdown, passes', () => {
  assert.deepEqual(regressions(NIGHTS[23], baselineOf(nights(22, 21, 20, 19, 18))), []);
});

test('25 December, red on a slow runner with no slowdown, passes', () => {
  assert.deepEqual(regressions(NIGHTS[25], baselineOf(nights(24, 22, 21, 20, 19))), []);
});

test('23 and 25 December pass against the first runs too, and fail with a 30 % slowdown', () => {
  const baseline = baselineOf(baselineRuns([], FIRST_RUNS));
  for (const night of nights(23, 25)) {
    assert.deepEqual(regressions(night, baseline), []);
    assert.notDeepEqual(regressions(slowedDown(night, 1.3), baseline), []);
  }
});

test('the green nights stay green', () => {
  assert.deepEqual(regressions(NIGHTS[24], baselineOf(nights(22, 21, 20, 19, 18))), []);
  const baseline = baselineOf(baselineRuns([], FIRST_RUNS));
  for (const day of [19, 20, 21, 22, 24]) assert.deepEqual(regressions(NIGHTS[day], baseline), [], `${day} December`);
});

// Up to 18 December the nightly ran older code (ac398bf), whose battles started slower at the same speed: against
// today's first runs that night would be red, so it is held to its own code's green nights.
test('18 December, green on older code, stays green against that code', () => {
  assert.deepEqual(regressions(NIGHTS[18], baselineOf(nights(16, 12, 6))), []);
});

test('a 30 % slowdown fails every check, on the reference runner and on slower and faster ones', () => {
  const baseline = baselineOf(baselineRuns([], FIRST_RUNS));
  for (const factor of [0.6, 1, 1.25, 2]) {
    assert.deepEqual(regressions(nightAt(factor, baseline), baseline), [], `no slowdown at factor ${factor}`);
    assert.deepEqual(regressions(slowedDown(nightAt(factor, baseline), 1.3), baseline), Object.keys(LIMITS), `30 % at factor ${factor}`);
  }
});

test('the smallest increases hide no 30 % slowdown, at the nightly\'s baselines or a fast desktop\'s', () => {
  const december = { p95FrameCpuMs: 6.37, battleStartColdMs: 275, battleStartWarmP95Ms: 301 };     // 25 December's, before P-76
  const desktop = { p95FrameCpuMs: 7.2, battleStartColdMs: 182, battleStartWarmP95Ms: 163 };
  for (const baseline of [december, desktop]) {
    for (const [field, ms] of Object.entries(baseline)) assert.ok(ms * 1.3 > regressionLimit(field, ms, 1, MAX_REGRESSION), field);
  }
});

test('on a very fast baseline the smallest increase is the limit, not 25 %', () => {
  assert.equal(regressionLimit('p95FrameCpuMs', 4, 1, 0.25), 5.5);
  assert.equal(regressionLimit('battleStartColdMs', 100, 1, 0.25), 145);
});

test('the factor is the calibration time over the reference; battle start follows it fully, frame CPU by its root', () => {
  assert.equal(runnerFactor(REFERENCE_CALIBRATION_MS * 1.44), 1.44);
  assert.equal(regressionLimit('battleStartColdMs', 400, 1.44, 0.25), 720);
  assert.equal(regressionLimit('p95FrameCpuMs', 8, 1.44, 0.25), 12);
});

test('a missing factor, calibration or baseline is an error, never a passed check', () => {
  assert.throws(() => regressionLimit('p95FrameCpuMs', 7, undefined, 0.25), /No runner factor/);
  assert.throws(() => regressionLimit('p95FrameCpuMs', 7, NaN, 0.25), /No runner factor/);
  assert.throws(() => regressionLimit('battleStartColdMs', undefined, 1, 0.25), /baseline has no battleStartColdMs/);
  assert.throws(() => runnerFactor(0), /no runner speed/);
});
