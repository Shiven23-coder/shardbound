import { describe, expect, it } from 'vitest';
import { renderToStaticMarkup } from 'react-dom/server';
import BattleBox from './BattleBox';
import type { BattleView, FighterView } from '../api/types';

// While an action waits for the server's answer, the battle says so (aria-busy):
// assistive technology and the e2e helpers wait for the answer instead of acting on a stale menu.
const fighter = (name: string): FighterView => ({ name, level: 1, hp: 20, maxHp: 20, sprite: 'creep.storm_rat', statuses: [] });
const battle: BattleView = {
  enemy: fighter('Storm Rat'), player: fighter('You'), hits: [], round: 1, text: ['A Storm Rat attacks!'],
  menu: { bag: [], canFlee: true, fp: 4, maxFp: 4, skills: [] },
};
const render = (busy: boolean) => renderToStaticMarkup(
  <BattleBox battle={battle} busy={busy} placement="overlay" onAction={() => {}} onDone={() => {}} onLine={() => {}} />,
);

describe('BattleBox', () => {
  it('is busy while an action waits for the server, and not otherwise', () => {
    expect(render(true)).toContain('aria-busy="true"');
    expect(render(false)).toContain('aria-busy="false"');
  });
});
