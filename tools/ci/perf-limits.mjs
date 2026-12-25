// The nightly's regression limits (P-76): how much worse than the green
// nightlies a time may be, on a runner as fast as tonight's. GitHub's runners
// differ in speed by up to two times, so each run first times a fixed benchmark
// (e2e/support/perf.ts). That time over the reference is its runner factor:
// 1 is the reference runner, 1.2 one that needs 20 % longer. Baselines are kept
// at reference speed (perf-baseline.mjs) and scaled back to tonight's runner.

/** The benchmark's time on the reference runner (an AMD EPYC 9V74, the middle of GitHub's range). It only sets the
 *  unit: when the benchmark's work changes, so must this, or old and new nights stop being comparable. */
export const REFERENCE_CALIBRATION_MS = 40;

/**
 * The times the nightly compares. `smallestMs` is the smallest increase, at reference speed, that can fail one: above
 * the spread within one run, and under 30 % of the fastest runs measured, so it hides no 30 % slowdown.
 * `followsRunner` is how strongly a time follows the benchmark from runner to runner, as a power of the factor:
 * battle start fully, frame CPU by about its square root (measured over 29 runs, P-76).
 */
export const LIMITS = {
  p95FrameCpuMs: { smallestMs: 1.5, followsRunner: 0.5 },
  battleStartColdMs: { smallestMs: 60, followsRunner: 1 },
  battleStartWarmP95Ms: { smallestMs: 60, followsRunner: 1 },
};

function requirePositive(value, message) {
  if (typeof value !== 'number' || !Number.isFinite(value) || value <= 0) throw new Error(`${message}: ${value}`);
  return value;
}

/** How much slower than the reference runner this one is. */
export function runnerFactor(calibrationMs) {
  return requirePositive(calibrationMs, 'The calibration gave no runner speed') / REFERENCE_CALIBRATION_MS;
}

/** How much longer `field` takes on a runner of this factor than on the reference one. */
function scaleOf(field, factor) {
  return requirePositive(factor, 'No runner factor to compare times with') ** LIMITS[field].followsRunner;
}

/** A time measured on a runner of this factor, as the reference runner would have measured it. */
export function atReferenceSpeed(field, ms, factor) {
  return ms / scaleOf(field, factor);
}

/**
 * The most `field` may be on a runner of this factor: the baseline plus maxRegression, or plus the smallest increase
 * that counts if that is more. A missing baseline or factor throws: a check that cannot be made must not pass unseen.
 */
export function regressionLimit(field, baselineMs, factor, maxRegression) {
  requirePositive(baselineMs, `The baseline has no ${field}`);
  return Math.max(baselineMs * (1 + maxRegression), baselineMs + LIMITS[field].smallestMs) * scaleOf(field, factor);
}
