// What a finished nightly on main means (P-77). One time over its limit may be
// a noisy runner, so the first red night for it is a warning; the same check red
// on the next night confirms it. Everything else that fails (a test, an absolute
// budget, a comparison that could not be made) is confirmed at once.
//
//   node tools/ci/nightly-verdict.mjs <dir> <run id>:<conclusion>...   newest first, tonight included
//
// Reads <dir>/<run id>/night.json (perf-compare.mjs) of each run that left one,
// and prints the verdict as a step's outputs: state=green|warning|confirmed and
// summary=<one line>.
import { existsSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { LIMITS } from './perf-limits.mjs';

const NAMES = { p95FrameCpuMs: 'frame CPU p95', battleStartColdMs: 'cold battle start', battleStartWarmP95Ms: 'warm battle start p95' };

/** The checks that were over their limit on a night, or null for a night that compared nothing. */
function overLimit({ conclusion, night }) {
  if (conclusion === 'success') return [];
  if (!Array.isArray(night?.regressions)) return null;
  return night.regressions.filter(({ check }) => Object.hasOwn(LIMITS, check));
}

/**
 * The verdict on tonight. The night before is the last one that compared its times: a cancelled night, or one that
 * failed before the comparison, says nothing about them, so it neither confirms nor clears a warning.
 */
export function verdict([tonight, ...before]) {
  if (tonight.conclusion === 'success') return { state: 'green', summary: 'The nightly is green.' };
  const over = overLimit(tonight);
  if (!over || over.length === 0 || tonight.night.testsPassed !== true) {
    return { state: 'confirmed', summary: 'A test failed, or the times could not be compared. That is not noise, so one night confirms it.' };
  }
  const list = (results) => results.map(({ check, ms, limitMs }) => `${NAMES[check]} ${Number(ms)} ms (limit ${Number(limitMs)} ms)`).join(', ');
  const lastNight = before.map(overLimit).find((checks) => checks !== null) ?? [];
  const again = over.filter(({ check }) => lastNight.some((last) => last.check === check));
  if (again.length > 0) return { state: 'confirmed', summary: `Over the limit two nights in a row: ${list(again)}.` };
  return { state: 'warning', summary: `Over the limit tonight: ${list(over)}. It may be a noisy runner; the same check over its limit on the next night confirms it.` };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [dir, ...runs] = process.argv.slice(2);
  const { state, summary } = verdict(runs.map((run) => {
    const [id, conclusion] = run.split(':');
    const file = path.join(dir, id, 'night.json');
    return { conclusion, night: existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')) : null };
  }));
  console.log(`state=${state}\nsummary=${summary}`);
}
