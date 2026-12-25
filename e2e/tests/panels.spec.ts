import { expect, test, type Locator, type Page } from '@playwright/test';
import * as backend from '../support/backend';
import { expectTouchTargets } from '../support/touch';
import {
  choose, inArea, newGame, openBag, press, readyForTheSmith, toTheSmithPanel, walkTo, type Controls,
} from '../support/world';

// The panels over the world on the smallest phones (V6b): what a player must
// reach stays in view, one overlay shows at a time, and an item that would do
// nothing cannot be used.

const SMALL_PHONE: Record<string, { width: number; height: number }> = {
  'phone-portrait': { width: 375, height: 667 },
  'phone-landscape': { width: 667, height: 375 },
};
/** Upright phone widths, from the narrowest in use to the largest. */
const UPRIGHT_WIDTHS = [360, 375, 390, 412, 430];

test.beforeAll(async () => {
  await backend.start();
});

test.afterAll(async () => {
  await backend.stop();
});

/** A run beside Brann with Shards, Grit, the hatchet and a tonic, on the project's smallest screen. */
async function bySmith(page: Page, project: string): Promise<void> {
  const small = SMALL_PHONE[project];
  if (small) await page.setViewportSize(small);              // before the first tap: it asks for full screen (P-53)
  await newGame(page, `panel-${project.slice(0, 7)}-${Date.now() % 1e9}`);
  await choose(page, 'Help Corvin lash down his wagon before the wind takes it');
  await inArea(page, 'Cottage Lane');
  await readyForTheSmith(page);
}

/** Wholly on screen, and what a finger at its centre would hit. */
async function expectReachable(button: Locator): Promise<void> {
  await expect(button).toBeInViewport({ ratio: 1 });
  expect(await button.evaluate((element) => {
    const box = element.getBoundingClientRect();
    return element.contains(document.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2));
  }), 'nothing covers it').toBe(true);
}

test('the Bag, Compare and the smith fit the smallest phones', async ({ page }, testInfo) => {
  test.setTimeout(240_000);
  const controls: Controls = testInfo.project.use.hasTouch ? 'touch' : 'keyboard';
  await bySmith(page, testInfo.project.name);

  // One overlay at a time: the Bag dismisses the area title card for good.
  const title = page.locator('.area-title');
  await expect(title).toBeVisible();
  await openBag(page, controls);
  await expect(title).toHaveCount(0);
  await expect(page.locator('.objective-line')).toHaveCount(0);
  await expect(page.locator('.hint-bubble')).toHaveCount(0);

  // The Bag's title, its close button and the tabs stay put while the list scrolls under them.
  const bag = page.getByRole('complementary', { name: 'Character' });
  const close = bag.getByRole('button', { name: 'Close' });
  const list = bag.getByRole('tabpanel');
  const firstCard = (await bag.locator('.item-list > li').first().boundingBox())!;
  expect(firstCard.y, 'the list opens on a whole card').toBeGreaterThanOrEqual((await list.boundingBox())!.y);
  const closeAt = await close.boundingBox();
  await list.evaluate((element) => element.scrollTo(0, element.scrollHeight));
  await expect.poll(() => list.evaluate((element) => element.scrollTop)).toBeGreaterThan(0);
  expect(await close.boundingBox()).toEqual(closeAt);
  expect((await list.boundingBox())!.y, 'the list starts below the close button').toBeGreaterThanOrEqual(closeAt!.y + closeAt!.height - 1);
  await expectReachable(close);

  // At full health and FP neither the draught nor the tonic can be used, and each says why.
  for (const [item, why] of [['Lantern Draught', 'Full HP'], ['Azure Tonic', 'Full FP']] as const) {
    const row = bag.locator('.item-row', { hasText: item });
    await expect(row.getByRole('button', { name: why })).toBeDisabled();
    await expect(row.getByRole('button', { name: 'Use' })).toHaveCount(0);
  }

  // Compare: Equip and Back are pinned to the bottom, whatever the rows above need.
  const compareButton = bag.getByRole('button', { name: 'Compare' }).first();
  await compareButton.scrollIntoViewIfNeeded();
  await press(compareButton);
  const compare = bag.locator('.weapon-compare');
  await expectReachable(compare.getByRole('button', { name: 'Equip' }));
  await expectReachable(compare.getByRole('button', { name: 'Back' }));
  if (controls === 'touch') await expectTouchTargets(page, `compare (${testInfo.project.name})`);
  await press(compare.getByRole('button', { name: 'Back' }));
  await press(close);
  await expect(title, 'the title card does not come back').toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Quick slot 1: Lantern Draught, 3/3, Full HP' })).toBeDisabled();

  if (testInfo.project.name === 'phone-portrait') {
    await page.evaluate(() => (document.fullscreenElement ? document.exitFullscreen() : undefined));   // a full-screen window cannot be resized
    for (const width of UPRIGHT_WIDTHS) {
      await page.setViewportSize({ width, height: 800 });
      const gaps = await page.evaluate(() => {
        const box = (selector: string) => document.querySelector(selector)!.getBoundingClientRect();
        return { pad: box('.quick-slots .quick-slot').left - box('.dpad-right').right,
          side: box('.deck-side').left - box('.quick-slots').right, edge: innerWidth - box('.deck-side').right };
      });
      expect(gaps.pad, `D-pad to quick slots at ${width} px`).toBeGreaterThanOrEqual(16);
      expect(gaps.side, `quick slots to Ⓐ at ${width} px`).toBeGreaterThanOrEqual(0);
      expect(gaps.edge, `the deck fits ${width} px`).toBeGreaterThanOrEqual(0);
    }
    await page.setViewportSize(SMALL_PHONE['phone-portrait']!);
  }

  // The smith: as tall as what it shows, and Confirm in reach.
  await toTheSmithPanel(page, controls);
  const smith = page.locator('.smith-box');
  const emptyBelow = async (last: Locator) => {
    const panel = (await smith.boundingBox())!;
    const box = (await last.boundingBox())!;
    return panel.y + panel.height - (box.y + box.height);
  };
  expect(await emptyBelow(smith.getByRole('button', { name: 'Leave' })), 'no empty space under Leave').toBeLessThan(40);
  await press(smith.getByRole('button', { name: "Temper the Woodcutter's Hatchet" }));
  const confirm = smith.getByRole('button', { name: 'Confirm' });
  await expectReachable(confirm);
  await expectReachable(smith.getByRole('button', { name: 'Cancel' }));
  expect(await emptyBelow(confirm), 'no empty space under Confirm').toBeLessThan(40);
  if (controls === 'touch') await expectTouchTargets(page, `the smith's question (${testInfo.project.name})`);
});

test('a battle at full health: the draught is disabled, and the BAG page opens on something else', async ({ page }, testInfo) => {
  test.setTimeout(240_000);
  const controls: Controls = testInfo.project.use.hasTouch ? 'touch' : 'keyboard';
  await bySmith(page, testInfo.project.name);
  await walkTo(page, controls, 'to_mill');
  await inArea(page, 'Mill Road');
  await walkTo(page, controls, 'field_creep_a');
  const menu = page.locator('.battle-box .battle-menu');
  await expect(menu).toBeVisible({ timeout: 20_000 });
  const round = await page.locator('.battle-text').textContent();
  await press(menu.getByRole('button', { name: /^Bag/ }));
  await expect(menu).toHaveAttribute('aria-label', 'bag');
  const draught = menu.getByRole('button', { name: /^Lantern Draught 3\/3/ });
  await expect(draught).toBeDisabled();
  await expect(draught).toContainText('Full HP');
  await expect(menu.getByRole('button', { name: /^Azure Tonic/ })).toBeDisabled();
  await expect(menu.locator('[aria-current="true"]')).toHaveText('Back');
  if (controls === 'keyboard') {
    await page.keyboard.press('1');                                    // the draught's number does nothing either
    await expect(menu).toHaveAttribute('aria-label', 'bag');
    await page.keyboard.press('e');
  } else {
    await press(menu.getByRole('button', { name: 'Back' }));
  }
  await expect(menu).toHaveAttribute('aria-label', 'Battle menu');
  expect(await page.locator('.battle-text').textContent(), 'no round was played').toBe(round);
});
