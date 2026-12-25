import { devices, expect, test, type Page } from '@playwright/test';

// The title's entrance: SHARDBOUND fades in while its letters close up, and
// never leaves the screen on the way. Every frame is read from the first one
// that has the title, in a browser that has just started, as a player's has:
// its first frame comes late, and an animation that starts its clock before
// that frame is half over when it shows. No backend: the title needs none.

interface Frame { opacity: number; spacing: number; left: number; right: number }

/** Opens the title screen and returns every frame of the title until its entrance has ended. */
async function entrance(page: Page): Promise<Frame[]> {
  await page.addInitScript(() => {
    const frames: Frame[] = [];
    Object.assign(window, { titleFrames: frames });
    const read = () => {
      const title = document.querySelector('.game-title');
      if (title) {
        const style = getComputedStyle(title);
        const text = document.createRange();
        text.selectNodeContents(title);
        const { left, right } = text.getBoundingClientRect();
        frames.push({ opacity: Number(style.opacity), spacing: parseFloat(style.letterSpacing) / parseFloat(style.fontSize), left, right });
      }
      requestAnimationFrame(read);
    };
    requestAnimationFrame(read);
  });
  await page.goto('/');
  const frames = () => page.evaluate(() => (window as unknown as { titleFrames: Frame[] }).titleFrames);
  await expect.poll(async () => (await frames()).at(-1)?.opacity, { message: 'the title ends fully visible' }).toBe(1);
  return frames();
}

test('the title fades in, closing its letters, inside the screen', async ({ playwright, baseURL }, testInfo) => {
  const phone = testInfo.project.name === 'phone-portrait';
  const own = testInfo.project.use.viewport!;
  for (const size of phone ? [own, { width: 320, height: 568 }, own] : [own, own, own]) {
    const browser = await playwright.chromium.launch();
    try {
      const page = await browser.newPage({ ...(testInfo.project.use.isMobile ? devices['Pixel 7'] : {}), viewport: size, baseURL });
      const frames = await entrance(page);
      const [first, last] = [frames[0], frames.at(-1)!];
      expect(first.opacity, 'the title starts all but invisible').toBeLessThan(0.2);
      expect(first.spacing, 'with its letters apart').toBeGreaterThan(last.spacing + 0.2);
      expect(Math.min(...frames.map((frame) => frame.left)), `nothing cut off on the left at ${size.width} px`).toBeGreaterThanOrEqual(0);
      expect(Math.max(...frames.map((frame) => frame.right)), `nothing cut off on the right at ${size.width} px`).toBeLessThanOrEqual(size.width);
    } finally {
      await browser.close();
    }
  }
});

test('with reduced motion the title is simply there', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  const frames = await entrance(page);
  expect(frames.filter((frame) => frame.opacity < 1).length, 'no fade to sit through').toBeLessThanOrEqual(2);
});
