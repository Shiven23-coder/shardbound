import { describe, expect, it } from 'vitest';
import { bound, quickSlotOfKey, type KeyPress, type QuickKeyGate } from './quickSlots';

const press = (key: string, more: Partial<KeyPress> = {}): KeyPress => (
  { key, ctrlKey: false, metaKey: false, altKey: false, repeat: false, ...more }
);
const WALKING: QuickKeyGate = { mode: 'WORLD', battle: false, bagOpen: false, menuOpen: false, modalOpen: false, typing: false };

describe('keys 1–4 (P-74)', () => {
  it('use the quick slots while walking', () => {
    expect(['1', '2', '3', '4'].map((key) => quickSlotOfKey(press(key), WALKING))).toEqual([0, 1, 2, 3]);
    expect(['0', '5', 'e', 'F1', ' ', ''].map((key) => quickSlotOfKey(press(key), WALKING))).toEqual(Array(6).fill(null));
  });

  it.each(['DIALOGUE', 'BATTLE', 'LANTERN', 'SMITH', 'CUTSCENE', 'ENDED', undefined] as const)('do nothing here in %s', (mode) => {
    expect(quickSlotOfKey(press('1'), { ...WALKING, mode })).toBeNull();
  });

  it.each(['battle', 'bagOpen', 'menuOpen', 'modalOpen', 'typing'] as const)('do nothing here with %s', (open) => {
    expect(quickSlotOfKey(press('1'), { ...WALKING, [open]: true })).toBeNull();
  });

  it('leave browser shortcuts and held keys alone', () => {
    for (const more of [{ ctrlKey: true }, { metaKey: true }, { altKey: true }, { repeat: true }]) {
      expect(quickSlotOfKey(press('1', more), WALKING)).toBeNull();
    }
  });
});

describe('binding an item', () => {
  it('puts it in the slot, replacing what was there', () => {
    expect(bound(['draught', null, null, null], 1, 'tonic')).toEqual(['draught', 'tonic', null, null]);
    expect(bound(['draught', null, null, null], 0, 'tonic')).toEqual(['tonic', null, null, null]);
  });

  it('moves an item that is already in a slot, and clears its own slot', () => {
    expect(bound(['draught', 'tonic', null, null], 3, 'draught')).toEqual([null, 'tonic', null, 'draught']);
    expect(bound(['draught', 'tonic', null, null], 1, 'tonic')).toEqual(['draught', null, null, null]);
  });
});
