// The nightly's performance baseline (P-38, P-70): each number is the median
// of that number over the last green main nightlies' perf.json files, so one
// lucky or unlucky run never sets the bar. A run without a number (an older
// perf.json) is left out of that number's median.
//
//   node tools/ci/perf-baseline.mjs <out.json> <perf.json>...
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

/** The middle value; for an even count, the mean of the two middle values. */
export function median(values) {
  const sorted = [...values].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
}

/** Each numeric field's median across the runs that have it, and the runs it came from. */
export function baselineOf(runs) {
  const fields = [...new Set(runs.flatMap((run) => Object.keys(run).filter((key) => typeof run[key] === 'number')))];
  const baseline = Object.fromEntries(fields.map((field) => [
    field, median(runs.filter((run) => typeof run[field] === 'number').map((run) => run[field])),
  ]));
  return { ...baseline, runs: runs.map((run) => ({ commit: run.commit ?? null, date: run.date ?? null })) };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [out, ...files] = process.argv.slice(2);
  if (!out || files.length === 0) {
    console.error('usage: node tools/ci/perf-baseline.mjs <out.json> <perf.json>...');
    process.exit(2);
  }
  const baseline = baselineOf(files.map((file) => JSON.parse(readFileSync(file, 'utf8'))));
  writeFileSync(out, `${JSON.stringify(baseline, null, 2)}\n`);
  const runs = files.length === 1 ? '1 green nightly' : `${files.length} green nightlies`;
  console.log(`Baseline: the median of ${runs}\n${JSON.stringify(baseline, null, 2)}`);
}
