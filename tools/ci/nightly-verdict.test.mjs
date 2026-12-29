import assert from 'node:assert/strict';
import { test } from 'node:test';
import { verdict } from './nightly-verdict.mjs';

const COLD = { check: 'battleStartColdMs', ms: 483, limitMs: 447 };
const WARM = { check: 'battleStartWarmP95Ms', ms: 600, limitMs: 568 };
const FRAME = { check: 'p95FrameCpuMs', ms: 8.2, limitMs: 7.3 };

const GREEN = { conclusion: 'success', night: { testsPassed: true, regressions: [] } };
const CANCELLED = { conclusion: 'cancelled', night: null };
const NO_RECORD = { conclusion: 'failure', night: null };
const red = (...regressions) => ({ conclusion: 'failure', night: { testsPassed: true, regressions } });
const testFailed = (...regressions) => ({ conclusion: 'failure', night: { testsPassed: false, regressions } });
const state = (...nights) => verdict(nights).state;

test('the first red night for a time is a warning', () => {
  const { state: first, summary } = verdict([red(COLD), GREEN]);
  assert.equal(first, 'warning');
  assert.match(summary, /cold battle start 483 ms \(limit 447 ms\)/);
});

test('the same check red on the next night is confirmed', () => {
  const { state: second, summary } = verdict([red(COLD, FRAME), red(COLD), GREEN]);
  assert.equal(second, 'confirmed');
  assert.match(summary, /two nights in a row: cold battle start/);
  assert.doesNotMatch(summary, /frame CPU/);
});

test('three red nights in a row stay confirmed', () => {
  assert.equal(state(red(COLD), red(COLD), red(COLD)), 'confirmed');
});

test('a different check red on the next night is a second warning', () => {
  assert.equal(state(red(FRAME), red(COLD), GREEN), 'warning');
  assert.equal(state(red(COLD), red(FRAME), red(COLD)), 'warning');       // only the night before counts
});

test('a green night is green after a warning, and a red one after it starts again', () => {
  assert.equal(state(GREEN, red(COLD)), 'green');
  assert.equal(state(red(COLD), GREEN, red(COLD)), 'warning');
});

test('a failed test, or one with a time over its limit too, is confirmed at once', () => {
  assert.equal(state(testFailed(), GREEN), 'confirmed');
  assert.equal(state(testFailed(COLD), GREEN), 'confirmed');
});

test('a night that could not compare, or left no record, is confirmed at once', () => {
  assert.equal(state({ conclusion: 'failure', night: { testsPassed: true, regressions: null } }, GREEN), 'confirmed');
  assert.equal(state(NO_RECORD, GREEN), 'confirmed');
  assert.equal(state({ conclusion: 'failure', night: { testsPassed: true, regressions: [] } }, GREEN), 'confirmed');
});

test('a night that compared nothing is skipped: it neither confirms nor clears a warning', () => {
  for (const nothing of [CANCELLED, NO_RECORD]) {
    assert.equal(state(red(COLD), nothing, red(COLD)), 'confirmed');
    assert.equal(state(red(COLD), nothing, GREEN), 'warning');
  }
});

test('a night whose test failed still counts as the night before, if it compared its times', () => {
  assert.equal(state(red(WARM), testFailed(WARM)), 'confirmed');
});

test('with no earlier night, a time over its limit is a warning', () => {
  assert.equal(state(red(COLD)), 'warning');
});

test('an unknown check in a record is ignored', () => {
  assert.equal(state(red({ check: 'x`$(id)`', ms: 1, limitMs: 0 }), GREEN), 'confirmed');
});
