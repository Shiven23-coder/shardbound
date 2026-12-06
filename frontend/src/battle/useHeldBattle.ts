import { useState } from 'react';
import type { BattleView } from '../api/types';

/**
 * The battle on screen: it stays from its first round until the player has read the round
 * that ended it, even after the server is back in WORLD mode. `release` lets it go.
 *
 * A new round is adopted while rendering, not in an effect: an effect runs after paint, so the
 * frame that clears the busy flag would still show the last round's menu, enabled, and a tap
 * on it would act on a round that is already over.
 */
export function useHeldBattle(current: BattleView | null | undefined): [BattleView | null, () => void] {
  const [held, setHeld] = useState<BattleView | null>(current ?? null);
  const [seen, setSeen] = useState(current);
  if (current !== seen) {
    setSeen(current);
    if (current) setHeld(current);
  }
  return [held, () => setHeld(null)];
}
