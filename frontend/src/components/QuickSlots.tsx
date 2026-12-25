import { forwardRef } from 'react';
import type { QuickSlotView } from '../api/types';
import { refusalLabel } from '../bag/itemRefusal';

// The four quick slots in the world (P-74): tap or click one, or press 1–4 on a
// keyboard, to use its item. The server says what each holds and whether it can
// be used now, and why not (full HP or FP); a slot whose item has run out keeps it,
// dimmed, until there is more.
interface QuickSlotsProps {
  slots: QuickSlotView[];
  busy: boolean;
  /** Shows the number keys where there is a keyboard. */
  keys: boolean;
  /** The player stands under the strip: it fades, and still works. */
  dodge: boolean;
  onUse: (itemId: string) => void;
}

const QuickSlots = forwardRef<HTMLOListElement, QuickSlotsProps>(function QuickSlots({ slots, busy, keys, dodge, onUse }, ref) {
  return (
    <ol ref={ref} className={dodge ? 'quick-slots quick-slots-dodge' : 'quick-slots'} aria-label="Quick slots">
      {slots.map((slot) => {
        const { itemId } = slot;
        const number = slot.slot + 1;
        const refusal = slot.refusal ? refusalLabel(slot.refusal) : null;
        const count = slot.maxQty == null ? String(slot.qty) : `${slot.qty}/${slot.maxQty}`;
        return (
          <li key={slot.slot}>
            <button
              type="button"
              className={`quick-slot${itemId ? '' : ' quick-slot-empty'}${itemId && !slot.usable ? ' quick-slot-spent' : ''}`}
              aria-label={itemId ? `Quick slot ${number}: ${slot.name}, ${count}${refusal ? `, ${refusal}` : ''}` : `Quick slot ${number}: empty`}
              title={slot.name}
              disabled={!slot.usable || busy}
              onClick={() => itemId && onUse(itemId)}
            >
              {itemId && <ItemIcon type={slot.type} />}
              {itemId && <span className="quick-slot-count">{count}</span>}
              {refusal && <span className="quick-slot-refusal">{refusal}</span>}
              {keys && <kbd className="quick-slot-key">{number}</kbd>}
            </button>
          </li>
        );
      })}
    </ol>
  );
});

export default QuickSlots;

/** A flask's round bottle, or a consumable's slim phial. */
function ItemIcon({ type }: { type?: string }) {
  const flask = type === 'FLASK';
  return (
    <svg className={flask ? 'quick-icon quick-icon-flask' : 'quick-icon quick-icon-phial'} viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">
      <path className="quick-icon-glass" d={flask ? 'M9 3h6v5a7 7 0 1 1-6 0z' : 'M8 3h8v3h-1v3l2 3v8a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1v-8l2-3V6H8z'} />
      <path className="quick-icon-fill" d={flask ? 'M6.6 13h10.8a5.6 5.6 0 1 1-10.8 0z' : 'M8.5 13h7v6.5h-7z'} />
    </svg>
  );
}
