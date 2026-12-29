import assert from 'node:assert/strict';
import { test } from 'node:test';
import { baselineOf, baselineRuns, median } from './perf-baseline.mjs';

test('the median is the middle value, or the mean of the two middle values', () => {
  assert.equal(median([302, 900, 280]), 302);
  assert.equal(median([4, 1, 3, 2]), 2.5);
});

test('each number is its median over the green runs; one outlier does not move it', () => {
  const runs = [
    { commit: 'a', date: 'd1', runnerFactor: 1, battleStartColdMs: 331, battleStartWarmP95Ms: 302, p95FrameCpuMs: 7.5 },
    { commit: 'b', date: 'd2', runnerFactor: 1, battleStartColdMs: 1288, battleStartWarmP95Ms: 310, p95FrameCpuMs: 7.9 },
    { commit: 'c', date: 'd3', runnerFactor: 1, battleStartColdMs: 340, battleStartWarmP95Ms: 295, p95FrameCpuMs: 7.1 },
  ];
  const baseline = baselineOf(runs);
  assert.equal(baseline.battleStartColdMs, 340);
  assert.equal(baseline.battleStartWarmP95Ms, 302);
  assert.equal(baseline.p95FrameCpuMs, 7.5);
  assert.deepEqual(baseline.runs.map((run) => run.commit), ['a', 'b', 'c']);
});

test('each run counts at reference speed, by its own runner factor (P-76)', () => {
  const night = (runnerFactor, battleStartColdMs, p95FrameCpuMs) => ({ runnerFactor, battleStartColdMs, battleStartWarmP95Ms: battleStartColdMs, p95FrameCpuMs });
  const baseline = baselineOf([night(1, 300, 6), night(1.44, 432, 7.2), night(0.25, 75, 3)]);
  assert.equal(baseline.battleStartColdMs, 300);
  assert.equal(baseline.p95FrameCpuMs, 6);
  assert.deepEqual(baseline.runs.map((run) => run.runnerFactor), [1, 1.44, 0.25]);
});

const firstRuns = [280, 300, 320].map((ms) => ({ runnerFactor: 1, battleStartColdMs: ms, battleStartWarmP95Ms: ms, p95FrameCpuMs: 7 }));
const calibrated = (ms) => ({ commit: `c${ms}`, runnerFactor: 1, battleStartColdMs: ms, battleStartWarmP95Ms: ms, p95FrameCpuMs: 7 });

test('nights without a runner factor are left out, and the first runs fill the gap (P-76)', () => {
  const old = { commit: 'old', battleStartColdMs: 100, battleStartWarmP95Ms: 100, p95FrameCpuMs: 3 };
  const runs = baselineRuns([calibrated(310), old, old], firstRuns);
  assert.equal(runs.length, 5);
  assert.ok(!runs.some((run) => run.commit === 'old'));
  assert.equal(baselineOf(runs).battleStartColdMs, 300);
  assert.equal(baselineOf(baselineRuns([], firstRuns)).battleStartColdMs, 300);
});

test('five calibrated nights leave no room for the first runs', () => {
  const runs = baselineRuns([310, 320, 330, 340, 350, 900].map(calibrated), firstRuns);
  assert.deepEqual(runs.map((run) => run.commit), ['c310', 'c320', 'c330', 'c340', 'c350']);
});

test('a broken runner factor is an error, not an old night', () => {
  assert.throws(() => baselineOf(baselineRuns([{ ...calibrated(310), runnerFactor: null }], firstRuns)), /No runner factor/);
});
