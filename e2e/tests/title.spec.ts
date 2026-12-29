import { devices, expect, test, type Page } from '@playwright/test';

// The title's entrance: SHARDBOUND fades in while its letters close up, and
// never leaves the screen on the way. The whole first screen fades in with it, the
// tagline included. Every frame is read from the first one
// that has the title, in a browser that has just started, as a player's has:
// its first frame comes late, and an animation that starts its clock before
// that frame is half over when it shows. No backend: the title needs none.

interface Frame { opacity: number; screen: number; entranceMs: number; spacing: number; left: number; right: number }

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
        const screenStyle = getComputedStyle(title.closest('.screen-frame')!);
        const entranceMs = 1000 * Math.max(...[style, screenStyle].map((of) => parseFloat(of.animationDelay) + parseFloat(of.animationDuration)));
        frames.push({ opacity: Number(style.opacity), screen: Number(screenStyle.opacity), entranceMs, spacing: parseFloat(style.letterSpacing) / parseFloat(style.fontSize), left, right });
      }
      requestAnimationFrame(read);
    };
    requestAnimationFrame(read);
  });
  await page.goto('/');
  const frames = () => page.evaluate(() => (window as unknown as { titleFrames: Frame[] }).titleFrames);
  await expect.poll(async () => (await frames()).at(-1)?.opacity, { message: 'the title ends fully visible' }).toBe(1);
  expect((await frames()).at(-1)!.screen, 'and so does the screen around it').toBe(1);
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
      expect(first.screen, 'and so does the whole screen, tagline and menu').toBeLessThan(0.2);
      expect(first.spacing, 'with its letters apart').toBeGreaterThan(last.spacing + 0.2);
      expect(Math.min(...frames.map((frame) => frame.left)), `nothing cut off on the left at ${size.width} px`).toBeGreaterThanOrEqual(0);
      expect(Math.max(...frames.map((frame) => frame.right)), `nothing cut off on the right at ${size.width} px`).toBeLessThanOrEqual(size.width);
    } finally {
      await browser.close();
    }
  }
});

// How many frames pass before the title shows is not checked: until the browser has
// put its first picture on the screen it holds the animation at its start, for two
// frames on a fast machine and more on a slow one.
test('with reduced motion the title and its screen are simply there', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  const frames = await entrance(page);
  const partWay = (opacity: number) => opacity > 0 && opacity < 1;
  expect(frames.filter((frame) => partWay(frame.opacity) || partWay(frame.screen)), 'never part of the way through a fade').toEqual([]);
  expect(Math.max(...frames.map((frame) => frame.entranceMs)), 'no entrance to sit through, nor a wait before it').toBeLessThan(1);
});
