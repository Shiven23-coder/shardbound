import { describe, expect, it } from 'vitest';
import { renderToStaticMarkup } from 'react-dom/server';
import { useHeldBattle } from './useHeldBattle';
import type { BattleView } from '../api/types';

function Round({ current }: { current: BattleView | null }) {
  const [held] = useHeldBattle(current);
  return <p>{held ? `round ${held.round}` : 'none'}</p>;
}

describe('useHeldBattle', () => {
  it('shows a round in the same render that brings it, never a frame of the last round', () => {
    const round = { round: 3 } as BattleView;
    expect(renderToStaticMarkup(<Round current={round} />)).toBe('<p>round 3</p>');
  });

  it('holds nothing before the first battle', () => {
    expect(renderToStaticMarkup(<Round current={null} />)).toBe('<p>none</p>');
  });
});
