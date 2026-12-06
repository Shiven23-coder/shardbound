import assert from 'node:assert/strict';
import { test } from 'node:test';
import { baselineOf, median } from './perf-baseline.mjs';

test('the median is the middle value, or the mean of the two middle values', () => {
  assert.equal(median([302, 900, 280]), 302);
  assert.equal(median([4, 1, 3, 2]), 2.5);
});

test('each number is its median over the green runs; one outlier does not move it', () => {
  const runs = [
    { commit: 'a', date: 'd1', battleStartColdMs: 331, battleStartWarmP95Ms: 302, p95FrameCpuMs: 7.5 },
    { commit: 'b', date: 'd2', battleStartColdMs: 1288, battleStartWarmP95Ms: 310, p95FrameCpuMs: 7.9 },
    { commit: 'c', date: 'd3', battleStartColdMs: 340, battleStartWarmP95Ms: 295, p95FrameCpuMs: 7.1 },
  ];
  const baseline = baselineOf(runs);
  assert.equal(baseline.battleStartColdMs, 340);
  assert.equal(baseline.battleStartWarmP95Ms, 302);
  assert.equal(baseline.p95FrameCpuMs, 7.5);
  assert.deepEqual(baseline.runs.map((run) => run.commit), ['a', 'b', 'c']);
});

test('a run without a number is left out of that number only', () => {
  const baseline = baselineOf([
    { commit: 'old', p95FrameCpuMs: 9 },
    { commit: 'new', p95FrameCpuMs: 7, battleStartColdMs: 330 },
  ]);
  assert.equal(baseline.battleStartColdMs, 330);
  assert.equal(baseline.p95FrameCpuMs, 8);
});
