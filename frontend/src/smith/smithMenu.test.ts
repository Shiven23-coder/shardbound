import { describe, expect, it } from 'vitest';
import { SMITH_START, smithStep, type SmithRow, type SmithState } from './smithMenu';

const ROWS: SmithRow[] = [
  { id: 'woodcutter_hatchet', ready: true },
  { id: 'rusty_shortsword', ready: false },
];
const ASKING: SmithState = { page: 'confirm', highlight: 0, itemId: 'woodcutter_hatchet' };

describe('the smith panel (P-73)', () => {
  it('asks before it tempers: choosing a weapon sends nothing', () => {
    expect(smithStep(SMITH_START, { kind: 'primary' }, ROWS)).toEqual({ state: ASKING });
    expect(smithStep(SMITH_START, { kind: 'pick', index: 0 }, ROWS)).toEqual({ state: ASKING });
  });

  it('tempers on Confirm only', () => {
    const list = { page: 'list', highlight: 0 };
    const temper = { state: list, action: { kind: 'temper', itemId: 'woodcutter_hatchet' } };
    expect(smithStep(ASKING, { kind: 'primary' }, ROWS)).toEqual(temper);
    expect(smithStep(ASKING, { kind: 'pick', index: 0 }, ROWS)).toEqual(temper);
    const onCancel = smithStep(ASKING, { kind: 'right' }, ROWS).state;
    expect(smithStep(onCancel, { kind: 'primary' }, ROWS)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'pick', index: 1 }, ROWS)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'back' }, ROWS)).toEqual({ state: list });
    expect(smithStep(ASKING, { kind: 'pick', index: 3 }, ROWS)).toEqual({ state: ASKING });
  });

  it('does not ask about a weapon the smith cannot temper now', () => {
    expect(smithStep({ page: 'list', highlight: 1 }, { kind: 'primary' }, ROWS)).toEqual({ state: { page: 'list', highlight: 1 } });
  });

  it('leaves from its last row or with Esc', () => {
    const last = smithStep({ page: 'list', highlight: 1 }, { kind: 'down' }, ROWS).state;
    expect(last.highlight).toBe(2);
    expect(smithStep(last, { kind: 'down' }, ROWS).state.highlight).toBe(2);
    expect(smithStep(last, { kind: 'primary' }, ROWS).action).toEqual({ kind: 'leave' });
    expect(smithStep(SMITH_START, { kind: 'back' }, ROWS).action).toEqual({ kind: 'leave' });
    expect(smithStep(SMITH_START, { kind: 'pick', index: 3 }, ROWS)).toEqual({ state: SMITH_START });
  });
});
