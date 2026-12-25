// Compares a performance run (PERF=1, e2e/tests/perf.spec.ts) with the green
// nightlies' baseline (P-38, P-72, P-76) and fails on a regression. It is its
// own step, apart from the tests, so the nightly can tell a time over its limit,
// which may be noise, from a failed test, which is not (P-77). What it found
// goes to <night.json>, which the next night reads.
//
//   node tools/ci/perf-compare.mjs <perf.json> <baseline.json> [<night.json>]
//
// PLAYWRIGHT_OUTCOME (success or failure) says how the tests before it went.
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { LIMITS, regressionLimit } from './perf-limits.mjs';

/** Every compared time of `run` with its limit on that run's runner; a missing time, factor or baseline throws. */
export function compare(run, baseline, maxRegression) {
  return Object.keys(LIMITS).map((check) => {
    if (typeof run[check] !== 'number') throw new Error(`The run has no ${check}`);
    const limitMs = Number(regressionLimit(check, baseline[check], run.runnerFactor, maxRegression).toFixed(2));
    return { check, ms: run[check], limitMs, over: run[check] > limitMs };
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [perfFile, baselineFile, nightFile] = process.argv.slice(2);
  const read = (file) => JSON.parse(readFileSync(file, 'utf8'));
  const night = { testsPassed: process.env.PLAYWRIGHT_OUTCOME === 'success', regressions: null };   // null: could not compare
  try {
    const { maxRegression } = read(new URL('../../content/balance.json', import.meta.url)).budgets.performance;
    const run = read(perfFile);
    const results = compare(run, read(baselineFile), maxRegression);
    console.log(`Runner factor ${run.runnerFactor}`);
    for (const { check, ms, limitMs, over } of results) console.log(`${over ? '::error::' : ''}${check}: ${ms} ms, limit ${limitMs} ms`);
    night.regressions = results.filter((result) => result.over).map(({ check, ms, limitMs }) => ({ check, ms, limitMs }));
  } catch (error) {
    console.log(`::error::The times could not be compared: ${error.message}`);
  }
  if (nightFile) writeFileSync(nightFile, `${JSON.stringify(night, null, 2)}\n`);
  process.exitCode = night.regressions?.length === 0 ? 0 : 1;
}
