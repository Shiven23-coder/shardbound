// The nightly's performance baseline (P-38, P-70, P-72): each time the nightly
// compares is the median over the last green main nightlies' perf.json files,
// so one lucky or unlucky run never sets the bar. The nights ran on runners of
// different speeds, so each counts as the reference runner would have measured
// it, by its own runner factor (P-76, perf-limits.mjs).
//
// Nights from before P-76 have no factor and cannot be compared: they are left
// out and named in the log. Until five nights have one, the median of the
// calibrated runs in perf-first-runs.json stands in for each night that is
// missing, so there is always a baseline.
//
//   node tools/ci/perf-baseline.mjs <out.json> [<perf.json>...]   newest first
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { atReferenceSpeed, LIMITS } from './perf-limits.mjs';

const NIGHTS = 5;

/** The middle value; for an even count, the mean of the two middle values. */
export function median(values) {
  const sorted = [...values].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
}

/** The five runs the baseline is made of: the nights with a runner factor, and the first runs' median for each one missing. */
export function baselineRuns(nights, firstRuns) {
  const calibrated = nights.filter((night) => night.runnerFactor !== undefined);
  const standIn = { ...baselineOf(firstRuns), date: 'median of perf-first-runs.json', runnerFactor: 1 };
  return [...calibrated, ...Array(NIGHTS).fill(standIn)].slice(0, NIGHTS);
}

/** Each compared time's median at reference speed, and the runs it came from. */
export function baselineOf(runs) {
  const times = Object.fromEntries(Object.keys(LIMITS).map((field) => [
    field, median(runs.filter((run) => run[field] !== undefined).map((run) => atReferenceSpeed(field, run[field], run.runnerFactor))),
  ]));
  return { ...times, runs: runs.map(({ commit = null, date = null, runnerFactor }) => ({ commit, date, runnerFactor })) };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [out, ...files] = process.argv.slice(2);
  if (!out) {
    console.error('usage: node tools/ci/perf-baseline.mjs <out.json> [<perf.json>...]');
    process.exit(2);
  }
  const nights = files.map((file) => JSON.parse(readFileSync(file, 'utf8')));
  const firstRuns = JSON.parse(readFileSync(new URL('./perf-first-runs.json', import.meta.url), 'utf8')).runs;
  for (const night of nights.filter((n) => n.runnerFactor === undefined)) console.log(`Left out, no runner factor: the night of ${night.date}`);
  const baseline = baselineOf(baselineRuns(nights, firstRuns));
  writeFileSync(out, `${JSON.stringify(baseline, null, 2)}\n`);
  console.log(`Baseline, times at reference speed:\n${JSON.stringify(baseline, null, 2)}`);
}
