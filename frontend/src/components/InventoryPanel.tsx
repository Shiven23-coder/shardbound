import type { ReactNode } from 'react';
import WeaponCard from './WeaponCard';
import WeaponCompare from './WeaponCompare';
import type { BagRow, BagState } from '../bag/bagMenu';
import { refusalLabel } from '../bag/itemRefusal';
import { QUICK_SLOTS } from '../quick/quickSlots';
import type { InventoryView, ItemView, WeaponView } from '../api/types';

// Lists the items in the order the server sent them (weapons by tier first)
// with the materials last (P-73), or Compare for a weapon (P-65). `usable` and `equipped` come from Java; the
// keyboard and gamepad highlight comes from the Bag menu (bag/bagMenu.ts).
interface InventoryPanelProps {
  inventory: InventoryView | null;
  equipped: WeaponView | null;
  /** The item in each quick slot, or null (P-74). */
  quickSlots: (string | null)[];
  state: BagState;
  busy: boolean;
  onCompare: (itemId: string) => void;
  onEquip: (itemId: string) => void;
  onUse: (itemId: string) => void;
  onBind: (itemId: string, slot: number) => void;
  onBack: () => void;
}

/** The items as listed: what the smith takes comes last, under its own heading. */
function listed(inventory: InventoryView | null): ItemView[] {
  const items = inventory?.items ?? [];
  return [...items.filter((item) => !isMaterial(item)), ...items.filter(isMaterial)];
}

const isMaterial = (item: ItemView) => item.type === 'MATERIAL';
/** What a quick slot takes; the server checks it again. */
const fitsQuickSlot = (item: ItemView) => item.type === 'FLASK' || item.type === 'CONSUMABLE';

/** The menu's view of the items. */
export function bagRows(inventory: InventoryView | null): BagRow[] {
  return listed(inventory).flatMap((item): BagRow[] => {
    const row = { id: item.id, weapon: item.weapon != null, equipped: item.equipped, usable: item.usable };
    return fitsQuickSlot(item) ? [row, { id: item.id, weapon: false, equipped: false, usable: false, binding: true }] : [row];
  });
}

export default function InventoryPanel({
  inventory, equipped, quickSlots, state, busy, onCompare, onEquip, onUse, onBind, onBack,
}: InventoryPanelProps) {
  if (!inventory) return <p className="empty">No inventory yet.</p>;
  const { usedSlots, capacity } = inventory;
  const items = listed(inventory);

  if (state.page === 'compare') {
    const candidate = items.find((item) => item.id === state.itemId)?.weapon;
    if (candidate) {
      return (
        <WeaponCompare
          current={equipped}
          candidate={candidate}
          highlight={state.highlight}
          busy={busy}
          onEquip={() => onEquip(candidate.id)}
          onBack={onBack}
        />
      );
    }
  }

  const row = state.page === 'list' ? bagRows(inventory)[state.highlight] : undefined;
  const firstMaterial = items.find(isMaterial)?.id;
  return (
    <div className="inventory">
      <p className="panel-meta">
        Slots: {usedSlots}/{capacity}
      </p>
      {items.length === 0 && <p className="empty">Your pack is empty.</p>}
      <ul className="item-list">
        {items.map((item) => (
          <li key={item.id} className={row?.id === item.id && !row.binding ? 'bag-highlighted' : undefined}>
            {item.id === firstMaterial && <h3 className="bag-heading">Materials</h3>}
            {item.weapon ? (
              <WeaponCard weapon={item.weapon} equipped={item.equipped}>
                {!item.equipped && (
                  <button type="button" className="btn btn-small" disabled={busy} onClick={() => onCompare(item.id)}>
                    Compare
                  </button>
                )}
              </WeaponCard>
            ) : (
              <ItemRow item={item} onUse={onUse} busy={busy}>
                {fitsQuickSlot(item) && (
                  <QuickSlotPicker
                    item={item}
                    current={quickSlots.indexOf(item.id)}
                    highlighted={row?.id === item.id && row.binding === true}
                    choosing={state.page === 'bind' && state.itemId === item.id ? state.highlight : null}
                    busy={busy}
                    onBind={(slot) => onBind(item.id, slot)}
                  />
                )}
              </ItemRow>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

interface ItemRowProps {
  item: ItemView;
  onUse: (itemId: string) => void;
  busy: boolean;
  children?: ReactNode;
}

function ItemRow({ item, onUse, busy, children }: ItemRowProps) {
  return (
    <div className="item-row">
      <div className="item-row-head">
        <strong>{item.name}</strong>
        {item.maxQty ? <span className="item-qty">{item.qty}/{item.maxQty}</span>
          : item.qty > 1 && <span className="item-qty">×{item.qty}</span>}
        <span className="tag">{item.type}</span>
      </div>
      <p className="weapon-stats">
        {item.heal != null && item.heal > 0 && <span>Heals {item.heal}</span>}
        {item.fp != null && item.fp > 0 && <span>FP +{item.fp}</span>}
      </p>
      {item.description && <p className="item-desc">{item.description}</p>}
      {item.usable && (
        <button type="button" className="btn btn-small" disabled={busy} onClick={() => onUse(item.id)}>
          Use
        </button>
      )}
      {item.refusal && (
        <button type="button" className="btn btn-small" disabled>{refusalLabel(item.refusal)}</button>
      )}
      {children}
    </div>
  );
}

interface QuickSlotPickerProps {
  item: ItemView;
  /** The slot the item is in now, or -1. */
  current: number;
  /** The Bag's highlight is on this line. */
  highlighted: boolean;
  /** The slot highlighted while choosing one by keyboard or gamepad, or null. */
  choosing: number | null;
  busy: boolean;
  onBind: (slot: number) => void;
}

/** "Quick slot 1 2 3 4": choosing one moves the item there; choosing its own slot clears it (P-74). */
function QuickSlotPicker({ item, current, highlighted, choosing, busy, onBind }: QuickSlotPickerProps) {
  return (
    <div className={highlighted ? 'slot-picker bag-highlighted' : 'slot-picker'} role="group" aria-label={`Quick slot for ${item.name}`}>
      <span className="slot-picker-label">Quick slot</span>
      {Array.from({ length: QUICK_SLOTS }, (_, slot) => (
        <button key={slot} type="button" disabled={busy} aria-pressed={slot === current}
          className={`btn btn-small slot-choice${slot === choosing ? ' bag-highlighted' : ''}`} onClick={() => onBind(slot)}>
          {slot + 1}
        </button>
      ))}
    </div>
  );
}
