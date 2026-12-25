import { expect, test } from '@playwright/test';
import * as backend from '../support/backend';
import { expectTouchTargets } from '../support/touch';
import {
  chests, choose, inArea, interact, leaveLantern, openBag, position, press, restAtLantern, toTheRuinsAtDawn, turnPage, walkTo, type Controls,
} from '../support/world';

// The gear slice through the real UI in each layout (V6a, P-65): the ruins chest
// opens once with the Woodcutter's Hatchet and a loot toast in its tier colour;
// the Bag compares it with the equipped sword by keyboard (desktop) or taps
// (phones) and equips it; walking pauses while the Bag is open.

test.beforeAll(async () => {
  await backend.start();
});

test.afterAll(async () => {
  await backend.stop();
});

test('the ruins chest: opened once, compared and equipped', async ({ page }, testInfo) => {
  const controls: Controls = testInfo.project.use.hasTouch ? 'touch' : 'keyboard';
  await toTheRuinsAtDawn(page, controls, `e2e-chest-${testInfo.project.name.slice(0, 7)}-${Date.now() % 1e9}`);
  await expect.poll(() => chests(page)).toEqual({ crater_cache: 'closed', ruins_chest: 'closed' });

  await walkTo(page, controls, 'ruins_chest');
  await interact(page, controls);
  await expect.poll(() => chests(page)).toEqual({ crater_cache: 'closed', ruins_chest: 'open' });
  const loot = page.locator('.toast[data-kind="LOOT"]');
  await expect(loot.locator('.toast-subject')).toHaveText("Woodcutter's Hatchet");
  await expect(loot).toHaveAttribute('data-tier', 'E');
  await expect(loot.locator('.toast-hint')).toHaveText(
    controls === 'keyboard' ? 'Better than your blade. Press I to compare.' : 'Better than your blade. Tap Bag to compare.');

  await interact(page, controls);                                    // an open chest is not offered again
  await page.waitForTimeout(500);
  await expect(page.locator('.toast[data-kind="ERROR"]')).toHaveCount(0);

  await openBag(page, controls);
  const before = await position(page);
  if (controls === 'keyboard') {
    await page.keyboard.press('s');                                  // moves the highlight, not the player
    await page.keyboard.press('w');
    expect(await position(page)).toEqual(before);
    await page.keyboard.press('e');                                  // the hatchet: best tier first
  } else {
    await press(page.getByRole('button', { name: 'Compare' }));
  }
  const compare = page.getByRole('region', { name: "Compare Woodcutter's Hatchet" });
  await expect(compare).toBeVisible();
  const attack = compare.locator('tr', { has: page.getByRole('rowheader', { name: 'AR', exact: true }) });
  await expect(attack).toHaveClass(/compare-better/);
  await expect(attack.locator('td').first()).toHaveText('20');
  await expect(attack.locator('.compare-after')).toHaveText('31');
  if (controls === 'touch') await expectTouchTargets(page, `compare (${testInfo.project.name})`);

  if (controls === 'keyboard') await page.keyboard.press('e');      // Equip is highlighted first
  else await press(compare.getByRole('button', { name: 'Equip' }));
  await expect(compare).toBeHidden();
  await expect(page.locator('.hud-weapon')).toContainText("Woodcutter's Hatchet");
  await expect(page.locator('.hud-weapon')).toContainText('AR 31');
  await expect(page.locator('.weapon-card', { hasText: 'Rusty Shortsword' }).getByRole('button', { name: 'Compare' })).toBeVisible();
});

test("the secret clearing: through the gap behind the south trees, the Hunter's Longbow", async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== 'desktop', 'one layout is enough for a walk');
  await toTheRuinsAtDawn(page, 'keyboard', `e2e-clearing-${Date.now() % 1e9}`);
  await walkTo(page, 'keyboard', 'to_lane');
  await inArea(page, 'Cottage Lane');
  await walkTo(page, 'keyboard', 'clearing_chest');
  await interact(page, 'keyboard');
  await expect.poll(() => chests(page)).toEqual({ clearing_chest: 'open' });
  await expect(page.locator('.toast[data-kind="LOOT"] .toast-subject')).toHaveText("Hunter's Longbow");
  await expect(page.locator('.toast[data-kind="LOOT"]')).toHaveAttribute('data-tier', 'D');
});

test("the Square chest's Grit and, across the stones, the stream chest's Glimmer Seed", async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== 'desktop', 'one layout is enough for a walk');
  test.setTimeout(240_000);
  await toTheRuinsAtDawn(page, 'keyboard', `e2e-stream-${Date.now() % 1e9}`);
  await walkTo(page, 'keyboard', 'to_lane');
  await inArea(page, 'Cottage Lane');
  await walkTo(page, 'keyboard', 'to_square');
  await inArea(page, 'Eldmere Square');
  await choose(page, 'Look around the square');
  await walkTo(page, 'keyboard', 'square_chest');
  await interact(page, 'keyboard');
  await expect.poll(() => chests(page)).toEqual({ square_chest: 'open' });
  const loot = page.locator('.toast[data-kind="LOOT"]');
  await expect(loot).toContainText('Cinder Grit');
  await expect(loot).toBeHidden({ timeout: 15_000 });

  // The ford's sign tells of the stones; they lead over the stream to the far bank's chest.
  await walkTo(page, 'keyboard', 'to_mill');
  await inArea(page, 'Mill Road');
  await walkTo(page, 'keyboard', 'ford_sign');
  await interact(page, 'keyboard');
  await expect(page.locator('.dialogue-box')).toContainText('The ford is under fast brown water');
  await turnPage(page);
  await turnPage(page);
  await expect(page.locator('.dialogue-box')).toContainText('crossed upstream, by the stones');
  await choose(page, 'Turn back');
  await walkTo(page, 'keyboard', 'stream_chest');
  await interact(page, 'keyboard');
  await expect.poll(async () => (await chests(page)).stream_chest).toBe('open');
  await expect(loot).toContainText('Glimmer Seed');

  // Planted by itself at the next rest: the menu says so, and the draught holds four.
  await walkTo(page, 'keyboard', 'to_square');
  await inArea(page, 'Eldmere Square');
  await walkTo(page, 'keyboard', 'to_lane');
  await inArea(page, 'Cottage Lane');
  await restAtLantern(page, 'keyboard');
  await expect(page.locator('.lantern-notice')).toHaveText('The Glimmer Seed takes root — Lantern Draught now holds 4.');
  await leaveLantern(page);
  await expect(page.getByRole('button', { name: /^Quick slot 1: Lantern Draught, 4\/4/ })).toBeVisible();
});
