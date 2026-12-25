import { describe, expect, it } from 'vitest';
import { CONFIRM_QUIET_MS, SMITH_START, smithStep, type SmithRow, type SmithState } from './smithMenu';

const ROWS: SmithRow[] = [
  { id: 'woodcutter_hatchet', ready: true },
  { id: 'rusty_shortsword', ready: false },
];
const NOW = 10_000;
const ASKING: SmithState = { page: 'confirm', highlight: 0, itemId: 'woodcutter_hatchet', quietSince: 0 };

describe('the smith panel (P-73)', () => {
  it('asks before it tempers: choosing a weapon sends nothing', () => {
    const asking = { state: { ...ASKING, quietSince: NOW } };
    expect(smithStep(SMITH_START, { kind: 'primary' }, ROWS, NOW)).toEqual(asking);
    expect(smithStep(SMITH_START, { kind: 'pick', index: 0 }, ROWS, NOW)).toEqual(asking);
  });

  it('tempers on Confirm only', () => {
    const list = { page: 'list', highlight: 0 };
    const temper = { state: list, action: { kind: 'temper', itemId: 'woodcutter_hatchet' } };
    expect(smithStep(ASKING, { kind: 'primary' }, ROWS, NOW)).toEqual(temper);
    expect(smithStep(ASKING, { kind: 'pick', index: 0 }, ROWS, NOW)).toEqual(temper);
    const onCancel = smithStep(ASKING, { kind: 'right' }, ROWS, NOW).state;
    expect(smithStep(onCancel, { kind: 'primary' }, ROWS, NOW)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'pick', index: 1 }, ROWS, NOW)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'back' }, ROWS, NOW)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'pick', index: 3 }, ROWS, NOW)).toEqual({ state: ASKING });
  });

  it('ignores E, A, Enter and the numbers until 300 ms after it opened', () => {
    const { state } = smithStep(SMITH_START, { kind: 'primary' }, ROWS, NOW);
    for (const intent of [{ kind: 'primary' }, { kind: 'pick', index: 0 }] as const) {
      const early = smithStep(state, intent, ROWS, NOW + CONFIRM_QUIET_MS - 1);
      expect(early.action).toBeUndefined();
      expect(early.state.page).toBe('confirm');
      expect(smithStep(state, intent, ROWS, NOW + CONFIRM_QUIET_MS).action).toEqual({ kind: 'temper', itemId: 'woodcutter_hatchet' });
    }
  });

  it('is never confirmed by mashing: every press too soon starts the wait again', () => {
    let state: SmithState = SMITH_START;
    for (let press = 0; press < 20; press++) {
      const step = smithStep(state, { kind: 'primary' }, ROWS, NOW + press * 150);
      expect(step.action).toBeUndefined();
      state = step.state;
    }
    expect(state.page).toBe('confirm');
  });

  it('takes a tap at once, moves its highlight and closes with Esc without a wait', () => {
    const { state } = smithStep(SMITH_START, { kind: 'primary' }, ROWS, NOW);
    expect(smithStep(state, { kind: 'pick', index: 0 }, ROWS, NOW, true).action?.kind).toBe('temper');
    expect(smithStep(state, { kind: 'right' }, ROWS, NOW + 1).state.highlight).toBe(1);
    expect(smithStep(state, { kind: 'back' }, ROWS, NOW + 1).state).toEqual({ page: 'list', highlight: 0 });
  });

  it('does not ask about a weapon the smith cannot temper now', () => {
    expect(smithStep({ page: 'list', highlight: 1 }, { kind: 'primary' }, ROWS, NOW)).toEqual({ state: { page: 'list', highlight: 1 } });
  });

  it('leaves from its last row or with Esc', () => {
    const last = smithStep({ page: 'list', highlight: 1 }, { kind: 'down' }, ROWS, NOW).state;
    expect(last.highlight).toBe(2);
    expect(smithStep(last, { kind: 'down' }, ROWS, NOW).state.highlight).toBe(2);
    expect(smithStep(last, { kind: 'primary' }, ROWS, NOW).action).toEqual({ kind: 'leave' });
    expect(smithStep(SMITH_START, { kind: 'back' }, ROWS, NOW).action).toEqual({ kind: 'leave' });
    expect(smithStep(SMITH_START, { kind: 'pick', index: 3 }, ROWS, NOW)).toEqual({ state: SMITH_START });
  });
});
