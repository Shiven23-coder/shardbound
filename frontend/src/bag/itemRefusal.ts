// Why the server says an item would do nothing now (P-74): the words for it in
// the Bag, the quick slots and the battle's BAG page.
import type { ItemView } from '../api/types';

type ItemRefusal = NonNullable<ItemView['refusal']>;

const LABELS: Record<ItemRefusal, string> = { FULL_HP: 'Full HP', FULL_FP: 'Full FP' };

export function refusalLabel(refusal: ItemRefusal): string {
  return LABELS[refusal];
}
