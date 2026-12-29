import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { SmithView, SmithWeaponView } from '../api/types';
import { keyIntent } from '../dialogue/dialogueInput';
import type { Intent } from '../dialogue/dialogueInput';
import { SMITH_START, smithStep } from '../smith/smithMenu';
import type { SmithRow, SmithState } from '../smith/smithMenu';
import { useGamepadIntents } from './gamepadChoices';
import WeaponCard from './WeaponCard';

// The smith panel (P-73): every weapon carried, with its next step (the attack
// rating and the price are the server's) and Temper, or why it cannot be
// tempered. Temper asks first; only Confirm sends the request. Keyboard,
// gamepad and taps share the rules in smith/. Every target is at least 48 px.
interface SmithBoxProps {
  smith: SmithView;
  busy: boolean;
  layout: 'portrait' | 'landscape' | 'desktop';
  onTemper: (itemId: string) => void;
  onLeave: () => void;
}

export default function SmithBox({ smith, busy, layout, onTemper, onLeave }: SmithBoxProps) {
  const [state, setState] = useState<SmithState>(SMITH_START);
  /** The weapon last confirmed and its level then: once the server has raised it, the panel says so. */
  const [asked, setAsked] = useState<{ itemId: string; from: number } | null>(null);
  const rows: SmithRow[] = useMemo(() => smith.weapons.map((w) => ({ id: w.weapon.id, ready: !w.refusal })), [smith.weapons]);
  const entry = (itemId: string | undefined) => smith.weapons.find((w) => w.weapon.id === itemId);
  const chosen = state.page === 'confirm' ? entry(state.itemId) : undefined;
  const raised = asked ? entry(asked.itemId)?.weapon : undefined;

  const handle = (intent: Intent, tapped = false) => {
    if (busy && (intent.kind === 'primary' || intent.kind === 'pick' || intent.kind === 'back')) return;
    const step = smithStep(state, intent, rows, performance.now(), tapped);
    setState(step.state);
    if (step.action?.kind === 'leave') onLeave();
    if (step.action?.kind === 'temper') {
      const { itemId } = step.action;
      setAsked({ itemId, from: entry(itemId)?.weapon.upgrade ?? 0 });
      onTemper(itemId);
    }
  };
  const latest = useRef(handle);
  latest.current = handle;

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.ctrlKey || event.metaKey || event.altKey) return;
      if (document.querySelector('[aria-modal="true"]')) return;
      if (document.querySelector('.side-panels')) return;          // the Bag, opened at the smith, has the keys
      const intent = keyIntent(event.key);
      if (!intent) return;
      event.preventDefault();          // no pause menu on Esc; the world scene ignores it
      event.stopPropagation();
      if (!event.repeat || intent.kind === 'up' || intent.kind === 'down') latest.current(intent);
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, []);
  useGamepadIntents(useCallback((intent: Intent, held: boolean) => { if (!held) latest.current(intent); }, []));

  // The highlighted row stays in view on a short screen.
  useEffect(() => {
    document.querySelector('.smith-box .smith-highlighted')?.scrollIntoView({ block: 'nearest' });
  }, [state]);

  const highlighted = (index: number) => state.highlight === index;
  return (
    <section className={`lantern-box lantern-${layout} lantern-page-root smith-box`} aria-label={smith.name} aria-busy={busy} role="dialog">
      <header className="lantern-head">
        <h2 className="lantern-title">{smith.name}</h2>
        <p className="lantern-summary"><span className="lantern-shards">◆ {smith.shards} Shards</span></p>
      </header>
      <p className="smith-notice" role="status">
        {asked && raised && raised.upgrade > asked.from ? `The ${raised.name} is now +${raised.upgrade}.` : ''}
      </p>
      {chosen?.cost ? (
        <Confirm
          entry={chosen} busy={busy} highlight={state.highlight}
          onConfirm={() => handle({ kind: 'pick', index: 0 }, true)}
          onCancel={() => handle({ kind: 'pick', index: 1 }, true)}
        />
      ) : (
        <>
          <ul className="smith-list" aria-label="Weapons">
            {smith.weapons.map((w, index) => (
              <li key={w.weapon.id} className={highlighted(index) ? 'smith-highlighted' : undefined} aria-current={highlighted(index)}>
                <WeaponCard weapon={w.weapon} equipped={w.equipped}>
                  <NextStep entry={w} shards={smith.shards} />
                  {w.refusal ? <p className="smith-refusal">{refusalText(w)}</p> : (
                    <button type="button" className="btn btn-primary" disabled={busy}
                      aria-label={`Temper the ${w.weapon.name}`} onClick={() => handle({ kind: 'pick', index }, true)}>
                      Temper
                    </button>
                  )}
                </WeaponCard>
              </li>
            ))}
          </ul>
          <button type="button" className={`btn smith-leave${highlighted(smith.weapons.length) ? ' smith-highlighted' : ''}`}
            disabled={busy} onClick={onLeave}>
            Leave
          </button>
        </>
      )}
    </section>
  );
}

/** The step the smith would take: +N → +N+1, the attack rating it gives, and its price as have / need. */
function NextStep({ entry, shards }: { entry: SmithWeaponView; shards: number }) {
  const { cost } = entry;
  if (!cost) return null;
  return (
    <div className="smith-step">
      <StepChange entry={entry} />
      <p className="smith-cost">
        <span className={shards < cost.shards ? 'smith-short' : undefined}>◆ {cost.shards} Shards</span>
        <span className={cost.have < cost.qty ? 'smith-short' : undefined}>{cost.materialName} {cost.have} / {cost.qty}</span>
      </p>
    </div>
  );
}

function StepChange({ entry: { weapon, nextAttack } }: { entry: SmithWeaponView }) {
  return (
    <p className="smith-change">
      <span>+{weapon.upgrade} → <b>+{weapon.upgrade + 1}</b></span>
      <span>AR {weapon.attack} → <b>{nextAttack}</b></span>
    </p>
  );
}

interface ConfirmProps {
  entry: SmithWeaponView;
  busy: boolean;
  highlight: number;
  onConfirm: () => void;
  onCancel: () => void;
}

function Confirm({ entry, busy, highlight, onConfirm, onCancel }: ConfirmProps) {
  const cost = entry.cost!;
  return (
    <div className="smith-confirm" role="group" aria-label={`Temper the ${entry.weapon.name}`}>
      <WeaponCard weapon={entry.weapon} equipped={entry.equipped}>
        <StepChange entry={entry} />
      </WeaponCard>
      <p className="smith-question">
        Temper to +{entry.weapon.upgrade + 1} for {cost.shards} Shards and {cost.qty} {cost.materialName}?
      </p>
      <div className="lantern-actions">
        <button type="button" className={`btn btn-primary${highlight === 0 ? ' smith-highlighted' : ''}`} disabled={busy} onClick={onConfirm}>
          Confirm
        </button>
        <button type="button" className={`btn${highlight === 1 ? ' smith-highlighted' : ''}`} disabled={busy} onClick={onCancel}>
          Cancel
        </button>
      </div>
    </div>
  );
}

function refusalText({ refusal, cost }: SmithWeaponView): string {
  switch (refusal) {
    case 'MAX_LEVEL':
      return 'Fully tempered.';
    case 'NOT_ENOUGH_SHARDS':
      return 'Not enough Shards.';
    case 'NOT_ENOUGH_SHARDS_OR_MATERIAL':
      return `Not enough Shards or ${cost?.materialName ?? 'material'}.`;
    case 'NOT_ENOUGH_MATERIAL':
      return `Not enough ${cost?.materialName ?? 'material'}.`;
    default:
      return 'The smith cannot temper this.';
  }
}
