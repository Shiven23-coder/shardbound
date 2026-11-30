// When the world asks the server for a battle (P-71). The server decides every
// encounter; this gate only keeps the client from asking again before the last
// answer can have changed: once per approach (entering a creep's aggro radius),
// and after a refusal not until its retry-after has passed or, without one,
// until the player has left that creep's radius and come back.

/** Until the player leaves the creep's radius. */
const UNTIL_LEFT = Number.POSITIVE_INFINITY;

export class EncounterGate {
  /** Creeps whose aggro radius covered the player at the last check. */
  private readonly inRange = new Set<string>();
  /** Refused creeps: when to ask again (ms), or UNTIL_LEFT. */
  private readonly waiting = new Map<string, number>();

  /**
   * The creep to ask the server about now, or null. `covering` lists the armed
   * creeps whose aggro radius covers the player's tile, in the server's order.
   */
  ask(covering: readonly string[], now: number): string | null {
    for (const id of [...this.inRange]) {
      if (!covering.includes(id)) this.left(id);
    }
    let chosen: string | null = null;
    for (const id of covering) {
      const approached = !this.inRange.has(id);
      this.inRange.add(id);
      if (chosen !== null) continue;
      const until = this.waiting.get(id);
      if (until === undefined ? approached : now >= until) {
        this.waiting.delete(id);
        chosen = id;
      }
    }
    return chosen;
  }

  /** The server refused this creep; `retryAfterMs` says when it may attack, if the reason is time. */
  refused(creepId: string, retryAfterMs: number | undefined, now: number): void {
    this.waiting.set(creepId, retryAfterMs === undefined ? UNTIL_LEFT : now + retryAfterMs);
  }

  private left(creepId: string): void {
    this.inRange.delete(creepId);
    if (this.waiting.get(creepId) === UNTIL_LEFT) this.waiting.delete(creepId);
  }
}
