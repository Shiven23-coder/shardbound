// What may show over the world right now (P-49): never more than one of the
// area title card, a dialogue, the objective banner and a hint. On arrival the
// title card comes first, then any opening dialogue, then the objective, and a
// hint only when none of them is up. A battle on screen (a finished one too,
// until its Continue) shows none of them: the dialogue that follows a fight
// opens only once the battle is closed (P-57). A cutscene shows none of them
// either (P-68): what waits shows once it has ended. An open panel (the Bag, the
// menu, a Lantern, a smith) is an overlay too: the title card is dismissed for
// it (see useAreaTitle), and the objective and hints wait until it closes.

export type Overlay = 'title' | 'dialogue' | 'objective' | 'hint';

/** Which overlays are waiting to be shown. */
export interface Waiting {
  battle: boolean;
  cutscene: boolean;
  panel: boolean;
  title: boolean;
  dialogue: boolean;
  objective: boolean;
  hint: boolean;
}

export function overlayNow(waiting: Waiting): Overlay | null {
  if (waiting.battle || waiting.cutscene) return null;
  if (waiting.title) return 'title';
  if (waiting.dialogue) return 'dialogue';
  if (waiting.panel) return null;
  if (waiting.objective) return 'objective';
  if (waiting.hint) return 'hint';
  return null;
}
