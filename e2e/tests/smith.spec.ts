import { expect, test, type Page } from '@playwright/test';
import * as backend from '../support/backend';
import { expectTouchTargets } from '../support/touch';
import {
  battleScreen, choose, inArea, newGame, openBag, press, readyForTheSmith, toTheSmithPanel, walkTo, winBattle, type Controls,
} from '../support/world';

// The smith and the quick slots through the real UI in each layout (V6b, P-73,
// P-74): Brann's lesson, a step paid with Shards and Grit after a question
// whose Cancel spends nothing, a tonic bound to a slot, the draught from the
// first row of the battle's BAG page taking the turn, and the tonic drunk from
// its slot in the world. The battle's dice are the run's own, so nothing here
// expects a roll: the test waits for the enemy to land a blow, and counts the
// tonics it holds instead of assuming what the enemy dropped.

test.beforeAll(async () => {
  await backend.start();
});

test.afterAll(async () => {
  await backend.stop();
});

/** The requests sent to temper a weapon since this was called. */
function temperRequests(page: Page): string[] {
  const sent: string[] = [];
  page.on('request', (request) => {
    if (request.url().endsWith('/api/smith/temper')) sent.push(request.postData() ?? '');
  });
  return sent;
}

/** Presses a key twice from inside the page, the second time the moment `shown` appears: no slow machine can put a pause between them. */
async function mash(page: Page, key: string, shown: string): Promise<void> {
  await page.evaluate(([pressed, selector]) => new Promise<void>((resolve) => {
    const press = () => document.body.dispatchEvent(new KeyboardEvent('keydown', { key: pressed, bubbles: true, cancelable: true }));
    const observer = new MutationObserver(() => {
      if (!document.querySelector(selector)) return;
      observer.disconnect();
      press();
      resolve();
    });
    observer.observe(document.body, { childList: true, subtree: true });
    press();
  }), [key, shown] as const);
}

/** Plays one round: the buttons to press from the battle's root menu, then its text to the next menu. */
async function playRound(page: Page, ...buttons: RegExp[]): Promise<void> {
  const box = page.locator('.battle-box');
  for (const name of buttons) await press(box.locator('.battle-menu').getByRole('button', { name }));
  await expect.poll(async () => {
    const screen = await battleScreen(page);
    if (screen.state === 'text') await press(box.locator('.battle-text'));
    return screen.state === 'menu' && screen.menuPage === 'Battle menu';
  }, { timeout: 30_000 }).toBe(true);
}

test('Brann tempers the hatchet, and the quick slots serve in the world and in battle', async ({ page }, testInfo) => {
  test.setTimeout(300_000);
  const controls: Controls = testInfo.project.use.hasTouch ? 'touch' : 'keyboard';
  const tempered = temperRequests(page);
  await newGame(page, `e2e-smith-${testInfo.project.name.slice(0, 7)}-${Date.now() % 1e9}`);
  await choose(page, 'Help Corvin lash down his wagon before the wind takes it');
  await inArea(page, 'Cottage Lane');
  await readyForTheSmith(page);                                       // 500 Shards, 6 Grit, the hatchet at +0
  await toTheSmithPanel(page, controls);                              // his free lesson: +1 for 2 Grit

  const smith = page.locator('.smith-box');
  const hatchet = smith.locator('.weapon-card', { hasText: "Woodcutter's Hatchet" });
  const shards = smith.locator('.lantern-shards');
  const temper = smith.getByRole('button', { name: "Temper the Woodcutter's Hatchet" });
  await expect(hatchet).toContainText('+1 → +2');
  await expect(hatchet).toContainText('Cinder Grit 4 / 4');
  await expect(shards).toHaveText('◆ 500 Shards');
  const change = (await hatchet.locator('.smith-change').textContent())!.match(/AR (\d+) → (\d+)/)!;
  const [attack, nextAttack] = [Number(change[1]), Number(change[2])];
  expect(nextAttack).toBeGreaterThan(attack);
  if (controls === 'touch') await expectTouchTargets(page, `the smith (${testInfo.project.name})`);

  // Cancel spends nothing.
  const question = smith.locator('.smith-question');
  if (controls === 'keyboard') await page.keyboard.press('e');
  else await press(temper);
  await expect(question).toHaveText('Temper to +2 for 400 Shards and 4 Cinder Grit?');
  if (controls === 'keyboard') {
    await page.waitForTimeout(400);                                   // keys count only after a quiet moment
    await page.keyboard.press('ArrowRight');
    await page.keyboard.press('e');
  } else {
    await press(smith.getByRole('button', { name: 'Cancel' }));
  }
  await expect(question).toBeHidden();
  await expect(shards).toHaveText('◆ 500 Shards');
  await expect(hatchet).toContainText('+1 → +2');
  await expect(hatchet).toContainText('Cinder Grit 4 / 4');
  expect(tempered, 'only Confirm asks the server').toEqual([]);

  // Confirm spends exactly what it said, once.
  if (controls === 'keyboard') {
    await mash(page, 'e', '.smith-question');                         // mashing on does not confirm
    await page.waitForTimeout(400);
    await expect(question).toBeVisible();
    expect(tempered).toEqual([]);
    await page.keyboard.press('e');
  } else {
    await press(temper);
    await press(smith.getByRole('button', { name: 'Confirm' }));
  }
  await expect(smith.locator('.smith-notice')).toHaveText("The Woodcutter's Hatchet is now +2.");
  await expect(shards).toHaveText('◆ 100 Shards');
  await expect(hatchet).toContainText('+2 → +3');
  await expect(hatchet).toContainText(`AR ${nextAttack}`);
  await expect(hatchet).toContainText('Cinder Grit 0 / 6');
  await expect(hatchet.locator('.smith-refusal')).toHaveText('Not enough Shards or Cinder Grit.');
  await expect(temper).toHaveCount(0);
  expect(tempered).toHaveLength(1);
  await press(smith.getByRole('button', { name: 'Leave' }));
  await expect(smith).toBeHidden();

  // The Bag shows the same card, and puts the tonic in slot 2.
  await openBag(page, controls);
  const bag = page.getByRole('complementary', { name: 'Character' });
  await expect(bag.locator('.weapon-card', { hasText: "Woodcutter's Hatchet" }).first()).toContainText('+2');
  await press(bag.getByRole('group', { name: 'Quick slot for Azure Tonic' }).getByRole('button', { name: '2' }));
  await expect(page.getByRole('button', { name: /^Quick slot 2: Azure Tonic, 1/ })).toBeAttached();
  await press(bag.getByRole('button', { name: 'Close' }));
  if (controls === 'touch') await expectTouchTargets(page, `the quick slots (${testInfo.project.name})`);

  // In battle there is no strip; the BAG page lists the slotted items first, and the draught takes the turn.
  await walkTo(page, controls, 'to_mill');
  await inArea(page, 'Mill Road');
  await walkTo(page, controls, 'field_creep_a');
  const menu = page.locator('.battle-box .battle-menu');
  await expect(menu).toBeVisible({ timeout: 20_000 });
  await expect(page.locator('.quick-slots')).toHaveCount(0);
  await playRound(page, /^Skills/, /^Rending Cut/);                   // one cut never fells the mole
  for (let wait = 0; wait < 12; wait++) {
    const { hp, maxHp } = await battleScreen(page);
    if (hp < maxHp) break;
    await playRound(page, /^Attack/, /^Guard/);                       // the enemy has not struck yet
  }
  await press(menu.getByRole('button', { name: /^Bag/ }));
  await expect(menu).toHaveAttribute('aria-label', 'bag');
  const rows = menu.locator('button .battle-option-label');
  await expect(rows.nth(0)).toHaveText('Lantern Draught 3/3');
  await expect(rows.nth(1)).toHaveText('Azure Tonic ×1');
  if (controls === 'touch') await expectTouchTargets(page, `the battle Bag (${testInfo.project.name})`);
  const answer = page.waitForResponse((response) => response.url().endsWith('/api/battle/action'));
  await press(rows.nth(0));
  const view = await (await answer).json();
  const round = JSON.stringify(view.battle);
  expect(round, 'the draught is drunk').toContain('Lantern Draught');
  expect(round, 'and the enemy still acts').toMatch(/The Furrow Mole \w+/);
  await playRound(page);
  await press(menu.getByRole('button', { name: /^Bag/ }));
  await expect(rows.nth(0)).toHaveText('Lantern Draught 2/3');
  await press(menu.getByRole('button', { name: 'Back' }));
  await press(menu.getByRole('button', { name: /^Skills/ }));         // a second cut: a win gives back more FP than one costs
  await press(menu.getByRole('button', { name: /^Rending Cut/ }));
  await winBattle(page);                                              // from whatever the cut left standing

  // In the world the slot gives back the FP the skills took: key 2, or a tap.
  const tonic = page.getByRole('button', { name: /^Quick slot 2: Azure Tonic, \d+$/ });
  await expect(tonic).toBeEnabled({ timeout: 15_000 });
  const tonics = Number((await tonic.getAttribute('aria-label'))!.match(/\d+$/)![0]);   // the mole may drop another
  const fp = async () => Number((await page.getByLabel(/^Level \d+, HP/).getAttribute('aria-label'))!.match(/FP (\d+)/)![1]);
  const before = await fp();
  if (controls === 'keyboard') await page.keyboard.press('2');
  else await press(tonic);
  await expect(page.getByRole('button', { name: new RegExp(`^Quick slot 2: Azure Tonic, ${tonics - 1}(,|$)`) })).toBeAttached();
  await expect.poll(fp).toBeGreaterThan(before);
});
