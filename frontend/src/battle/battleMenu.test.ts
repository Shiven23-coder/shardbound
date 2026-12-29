import { describe, expect, it } from 'vitest';
import type { MenuView } from '../api/types';
import { menuItems, menuStep, ROOT } from './battleMenu';

const menu: MenuView = {
  canFlee: true, fp: 30, maxFp: 30,
  skills: [
    { slot: 0, id: 'rending_cut', name: 'Rending Cut', element: 'PHYSICAL', fpCost: 5, usable: true },
    { slot: 1, id: 'crystal_pulse', name: 'Crystal Pulse', element: 'CRYSTAL', fpCost: 6, usable: false },
    { slot: 2, fpCost: 0, usable: false },
    { slot: 3, fpCost: 0, usable: false },
  ],
  bag: [{ id: 'healing_draught', name: 'Healing Draught', qty: 3, heal: 40, fp: 0 }],
};

describe('battle menu (P-57)', () => {
  it('has ATTACK, SKILLS, BAG and FLEE, and FLEE follows the server', () => {
    expect(menuItems('root', menu).map((i) => i.label)).toEqual(['Attack', 'Skills', 'Bag', 'Flee']);
    expect(menuItems('root', { ...menu, canFlee: false })[3]!.disabled).toBe(true);
    expect(menuItems('root', { ...menu, bag: [] })[2]!.disabled).toBe(true);
  });

  it('shows four skill slots with FP cost, an empty slot as a dash, and Back', () => {
    const skills = menuItems('skills', menu);
    expect(skills.map((i) => i.label)).toEqual(['Rending Cut', 'Crystal Pulse', '—', '—', 'Back']);
    expect(skills[0]!.detail).toBe('5 FP · Physical');
    expect(skills[1]!.disabled).toBe(true);
  });

  it('opens a page with E or a number, and takes an action from it', () => {
    let step = menuStep(ROOT, menu, { kind: 'primary' });
    expect(step.state.page).toBe('attack');
    step = menuStep(step.state, menu, { kind: 'pick', index: 1 });
    expect(step.action).toEqual({ kind: 'GUARD', slot: 0 });
    expect(step.state).toEqual(ROOT);
  });

  it('moves the highlight past disabled entries and goes back with Esc or B', () => {
    const skills = menuStep(ROOT, menu, { kind: 'pick', index: 1 }).state;
    expect(skills).toEqual({ page: 'skills', highlight: 0 });
    expect(menuStep(skills, menu, { kind: 'down' }).state.highlight).toBe(4);       // past the disabled slots to Back
    expect(menuStep(skills, menu, { kind: 'back' }).state).toEqual(ROOT);
    expect(menuStep(skills, menu, { kind: 'pick', index: 1 }).action).toBeUndefined();
  });

  it('uses an item from the bag', () => {
    const bag = menuStep(ROOT, menu, { kind: 'pick', index: 2 }).state;
    expect(menuStep(bag, menu, { kind: 'primary' }).action).toEqual({ kind: 'ITEM', slot: 0, itemId: 'healing_draught' });
  });
});

describe('left and right (P-61)', () => {
  it('are ignored: they are − and + on the level-up screen', () => {
    expect(menuStep(ROOT, menu, { kind: 'left' })).toEqual({ state: ROOT });
    expect(menuStep(ROOT, menu, { kind: 'right' })).toEqual({ state: ROOT });
  });
});

describe('the Lantern Draught in the BAG (P-63)', () => {
  it('shows its charges as 2/3 and cannot be drunk empty', () => {
    const flask = { id: 'lantern_draught', name: 'Lantern Draught', qty: 2, maxQty: 3, heal: 40, fp: 0 };
    const [full] = menuItems('bag', { ...menu, bag: [flask] });
    expect(full!.label).toBe('Lantern Draught 2/3');
    expect(full!.disabled).toBe(false);
    const [empty] = menuItems('bag', { ...menu, bag: [{ ...flask, qty: 0 }] });
    expect(empty!.disabled).toBe(true);
  });

  it('is disabled at full HP, says so, and the page opens on the first item that helps, or on Back (P-74)', () => {
    const flask = { id: 'lantern_draught', name: 'Lantern Draught', qty: 3, maxQty: 3, heal: 40, fp: 0, refusal: 'FULL_HP' } as const;
    const tonic = { id: 'energy_tonic', name: 'Azure Tonic', qty: 1, heal: 0, fp: 10 };
    const hurtFp = { ...menu, bag: [flask, tonic] };
    expect(menuItems('bag', hurtFp)[0]).toMatchObject({ disabled: true, detail: 'Full HP' });
    const openBag = { kind: 'pick', index: 2 } as const;
    expect(menuStep(ROOT, hurtFp, openBag).state).toEqual({ page: 'bag', highlight: 1 });
    const fresh = { ...menu, bag: [flask, { ...tonic, refusal: 'FULL_FP' as const }] };
    expect(menuItems('bag', fresh)[1]!.detail).toBe('Full FP');
    expect(menuStep(ROOT, fresh, openBag).state).toEqual({ page: 'bag', highlight: 2 });
    expect(menuStep({ page: 'bag', highlight: 2 }, fresh, { kind: 'primary' }).state).toEqual(ROOT);
    expect(menuStep({ page: 'bag', highlight: 2 }, fresh, { kind: 'pick', index: 0 }).action).toBeUndefined();
  });
});

describe('the brace cue while a telegraph is pending (P-67)', () => {
  const brace = { warning: 'Cinderfall next turn — Guard to brace', guardDetail: 'Brace — leaves it exposed' };

  it('marks ATTACK and Guard with the cue and gives Guard the server\'s subtitle', () => {
    expect(menuItems('root', menu, brace).find((i) => i.id === 'attack')?.cue).toBe(true);
    const guard = menuItems('attack', menu, brace).find((i) => i.id === 'guard')!;
    expect(guard.cue).toBe(true);
    expect(guard.detail).toBe('Brace — leaves it exposed');
    expect(menuItems('attack', menu, brace).find((i) => i.id === 'strike')?.cue).toBeFalsy();
  });

  it('marks nothing when no blow is pending', () => {
    expect(menuItems('root', menu).some((i) => i.cue)).toBe(false);
    expect(menuItems('attack', menu, null).find((i) => i.id === 'guard')?.detail).toBe('Halve the next hit');
  });
});
