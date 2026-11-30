import { expect, test } from '@playwright/test';
import * as backend from '../support/backend';
import { choose, fleeBattle, inArea, newGame, walkTo, walkToTile } from '../support/world';

// A creep's aggro radius asks the server for a battle once per approach (P-71):
// not on every step or frame inside it, and after a refusal not again until the
// answer's reason no longer applies. Fleeing the same creep twice and standing
// by it starts no further battle; walking away and back starts one.

/** The Mire Slime in Cottage Lane (aggro 1) and a tile well out of its reach. */
const SLIME = 'meadow_creep_b';
const AWAY_FROM_THE_SLIME: [number, number] = [7, 10];
/** The second flee is the one the client used to miss (P-71). */
const BATTLES = 2;
const STAND_BY_MS = 3_000;

test.beforeAll(async () => {
  await backend.start();
});

test.afterAll(async () => {
  await backend.stop();
});

test('at most two encounter requests per battle: fleeing, standing by the creep, then walking away and back', async ({ page }) => {
  test.setTimeout(240_000);
  const answers: number[] = [];
  page.on('response', (response) => {
    if (response.url().includes('/api/world/encounter')) answers.push(response.status());
  });
  await newGame(page, `enc-${Date.now() % 1e9}`);
  await choose(page, 'Ignore the shouting and follow the light');
  await inArea(page, 'Cottage Lane');
  const box = page.locator('.battle-box');

  for (let battle = 0; battle < BATTLES; battle++) {
    await walkTo(page, 'keyboard', SLIME);
    await expect(box.locator('.battle-menu')).toBeVisible({ timeout: 30_000 });
    await fleeBattle(page);
    await page.waitForTimeout(STAND_BY_MS);                           // standing by the creep it fled from
    await expect(box, 'a creep just fled from does not attack the player standing by it').toBeHidden();
    await walkToTile(page, 'keyboard', AWAY_FROM_THE_SLIME);
  }

  expect(answers.filter((status) => status === 200), `battles started (answers: ${answers.join(', ')})`).toHaveLength(BATTLES);
  expect(answers.length, `encounter requests (answers: ${answers.join(', ')})`).toBeLessThanOrEqual(2 * BATTLES);
});
