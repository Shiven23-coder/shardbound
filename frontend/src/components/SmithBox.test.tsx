import { describe, expect, it } from 'vitest';
import { renderToStaticMarkup } from 'react-dom/server';
import SmithBox from './SmithBox';
import type { SmithView, WeaponView } from '../api/types';

const weapon = (id: string, name: string, upgrade: number): WeaponView => (
  { id, name, tier: 'E', description: '', base: 28, attack: 34, critPct: 5, str: 'C', upgrade }
);
const smith: SmithView = {
  name: 'Brann the Smith', shards: 450, maxUpgrade: 10,
  weapons: [
    { weapon: weapon('woodcutter_hatchet', "Woodcutter's Hatchet", 1), equipped: true, nextAttack: 36,
      cost: { shards: 400, materialId: 'cinder_grit', materialName: 'Cinder Grit', qty: 4, have: 4 } },
    { weapon: weapon('rusty_shortsword', 'Rusty Shortsword', 2), equipped: false, nextAttack: 30, refusal: 'NOT_ENOUGH_MATERIAL',
      cost: { shards: 900, materialId: 'cinder_grit', materialName: 'Cinder Grit', qty: 6, have: 4 } },
    { weapon: weapon('hunter_longbow', "Hunter's Longbow", 10), equipped: false, refusal: 'MAX_LEVEL' },
  ],
};
const html = renderToStaticMarkup(<SmithBox smith={smith} busy={false} layout="desktop" onTemper={() => {}} onLeave={() => {}} />);

describe('SmithBox (P-73)', () => {
  it('shows the next step with the server\'s attack rating and price', () => {
    expect(html).toContain('AR 34 → <b>36</b>');
    expect(html).toContain('+1 → <b>+2</b>');
    expect(html).toContain('400 Shards');
    expect(html).toContain('Cinder Grit 4 / 4');
  });

  it('offers Temper only where the server would, and says why not elsewhere', () => {
    expect(html.match(/aria-label="Temper the /g)).toHaveLength(1);
    expect(html).toContain('Not enough Cinder Grit.');
    expect(html).toContain('Fully tempered.');
  });
});
