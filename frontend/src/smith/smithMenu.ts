// The smith panel (P-73): the weapons carried, then Leave; choosing a weapon
// asks first, and only Confirm tempers it. Pure, so the keyboard, the gamepad
// and taps share one set of rules.
import type { Intent } from '../dialogue/dialogueInput';

/** A weapon of the list: `ready` when the server would temper it now. */
export interface SmithRow {
  id: string;
  ready: boolean;
}

/** The list (its last row is Leave), or the question for `itemId` with its buttons Confirm (0) and Cancel (1). */
export type SmithState =
  | { page: 'list'; highlight: number }
  | { page: 'confirm'; highlight: number; itemId: string };

export const SMITH_START: SmithState = { page: 'list', highlight: 0 };

export type SmithAction = { kind: 'temper'; itemId: string } | { kind: 'leave' };

const CONFIRM = 0;
const CANCEL = 1;

export function smithStep(state: SmithState, intent: Intent, rows: SmithRow[]): { state: SmithState; action?: SmithAction } {
  return state.page === 'list' ? listStep(state, intent, rows) : confirmStep(state, intent, rows);
}

function listStep(
  state: Extract<SmithState, { page: 'list' }>, intent: Intent, rows: SmithRow[],
): { state: SmithState; action?: SmithAction } {
  const leave = rows.length;
  const highlight = Math.min(state.highlight, leave);
  switch (intent.kind) {
    case 'up':
      return { state: { page: 'list', highlight: Math.max(0, highlight - 1) } };
    case 'down':
      return { state: { page: 'list', highlight: Math.min(leave, highlight + 1) } };
    case 'left':
    case 'right':
      return { state: { page: 'list', highlight } };
    case 'back':
      return { state: { page: 'list', highlight }, action: { kind: 'leave' } };
    case 'pick':
    case 'primary': {
      const index = intent.kind === 'pick' ? intent.index : highlight;
      if (index > leave) return { state: { page: 'list', highlight } };
      const row = rows[index];
      if (!row) return { state: { page: 'list', highlight: index }, action: { kind: 'leave' } };
      return { state: row.ready ? { page: 'confirm', highlight: CONFIRM, itemId: row.id } : { page: 'list', highlight: index } };
    }
  }
}

function confirmStep(
  state: Extract<SmithState, { page: 'confirm' }>, intent: Intent, rows: SmithRow[],
): { state: SmithState; action?: SmithAction } {
  const toList: SmithState = { page: 'list', highlight: Math.max(0, rows.findIndex((row) => row.id === state.itemId)) };
  switch (intent.kind) {
    case 'up':
    case 'left':
      return { state: { ...state, highlight: CONFIRM } };
    case 'down':
    case 'right':
      return { state: { ...state, highlight: CANCEL } };
    case 'back':
      return { state: toList };
    case 'pick':
    case 'primary': {
      const button = intent.kind === 'pick' ? intent.index : state.highlight;
      if (button === CONFIRM) return { state: toList, action: { kind: 'temper', itemId: state.itemId } };
      return button === CANCEL ? { state: toList } : { state };
    }
  }
}
