import type { Browser } from '@playwright/test';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

/** Where a performance run (PERF=1) writes its numbers; the nightly keeps the file as its perf-numbers artifact. */
export const PERF_RESULT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', 'perf', 'perf.json');

/**
 * How fast this machine is (P-76): the median time, in milliseconds, of a fixed piece of single-threaded JavaScript
 * in the browser the budgets are measured in. It does what a frame does: moves sprites, writes their corners to a
 * vertex buffer and sorts them by depth. It touches no game code, so only the machine can change it. Changing the
 * work changes the unit: set REFERENCE_CALIBRATION_MS (tools/ci/perf-limits.mjs) again when you do.
 */
export async function measureRunner(browser: Browser): Promise<number> {
  const page = await browser.newPage();
  try {
    return await page.evaluate(() => {
      const SPRITES = 1500;
      const FRAMES = 500;
      const WARM_UPS = 3;
      const ROUNDS = 15;
      const vertices = new Float32Array(SPRITES * 8);
      const round = (): number => {
        const sprites = Array.from({ length: SPRITES }, (_, i) => ({ x: (i * 37) % 640, y: (i * 53) % 480, turn: i / 100, depth: 0 }));
        const start = performance.now();
        for (let frame = 0; frame < FRAMES; frame++) {
          let at = 0;
          for (const sprite of sprites) {
            sprite.turn += 0.01;
            sprite.x = (sprite.x + 1) % 640;
            sprite.depth = (sprite.y + sprite.x * 7) % 480;
            const cos = Math.cos(sprite.turn) * 16;
            const sin = Math.sin(sprite.turn) * 16;
            vertices[at++] = sprite.x - cos + sin; vertices[at++] = sprite.y - sin - cos;
            vertices[at++] = sprite.x + cos + sin; vertices[at++] = sprite.y + sin - cos;
            vertices[at++] = sprite.x + cos - sin; vertices[at++] = sprite.y + sin + cos;
            vertices[at++] = sprite.x - cos - sin; vertices[at++] = sprite.y - sin + cos;
          }
          if (frame % 10 === 0) sprites.sort((a, b) => a.depth - b.depth);
        }
        return performance.now() - start;
      };
      for (let i = 0; i < WARM_UPS; i++) round();                     // compiled by now
      const times = Array.from({ length: ROUNDS }, round).sort((a, b) => a - b);
      return times[Math.floor(times.length / 2)]!;
    });
  } finally {
    await page.close();
  }
}
