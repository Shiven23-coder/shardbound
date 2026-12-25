// Quick slots (P-74): which key uses one, and where an item is bound. Pure.
import type { Mode } from '../api/types';

export const QUICK_SLOTS = 4;

/** A key press, as far as the quick slots care. */
export interface KeyPress {
  key: string;
  ctrlKey: boolean;
  metaKey: boolean;
  altKey: boolean;
  repeat: boolean;
}

/** What is on screen when the key is pressed. */
export interface QuickKeyGate {
  mode: Mode | undefined;
  /** A battle is on screen, a finished one being read included. */
  battle: boolean;
  bagOpen: boolean;
  /** The pause menu's list is open. */
  menuOpen: boolean;
  /** Save/Load, Controls, Settings or any other dialog over the game. */
  modalOpen: boolean;
  /** The key goes to a text field. */
  typing: boolean;
}

/**
 * The quick slot (0–3) that keys 1–4 use, or null. Only while walking freely with nothing open:
 * everywhere else the numbers keep picking the entry of the menu or dialogue on screen.
 */
export function quickSlotOfKey(press: KeyPress, gate: QuickKeyGate): number | null {
  if (gate.mode !== 'WORLD' || gate.battle || gate.bagOpen || gate.menuOpen || gate.modalOpen || gate.typing) return null;
  if (press.ctrlKey || press.metaKey || press.altKey || press.repeat) return null;
  return /^[1-4]$/.test(press.key) ? Number(press.key) - 1 : null;
}

/** The slots after choosing `slot` for `itemId`: an item sits in one slot, so it moves; choosing its own slot clears it. */
export function bound(slots: (string | null)[], slot: number, itemId: string): (string | null)[] {
  const clearing = slots[slot] === itemId;
  return slots.map((current, index) => {
    if (index === slot) return clearing ? null : itemId;
    return current === itemId ? null : current;
  });
}
