// The ground walked since the last world event, for the map's fog (P-87). The
// client moves the player tile by tile (P-51), so only it knows the way taken
// between two events; the next event carries the cells crossed, and the server
// keeps those the player can have reached. No Phaser here.
import type { WalkedCell, WorldView } from '../api/types';
import type { Tile } from './stepper';

/** The cells one event carries, and the area they lie in. */
export interface WalkedBatch {
  areaId: string;
  cells: WalkedCell[];
}

export class WalkedCells {
  private areaId = '';
  private validated = '';
  private readonly cells = new Map<string, WalkedCell>();

  /** @param cellTiles tiles along each side of a cell (balance.json) */
  constructor(private readonly cellTiles: number) {}

  /**
   * The server's latest world. Once it has moved the player (an event it accepted, a respawn, another save), the
   * walk from the old position is over: what it did not record then is not part of this one.
   */
  follow(view: WorldView): void {
    const validated = `${view.areaId}:${view.player.x},${view.player.y}`;
    if (validated === this.validated) return;
    this.validated = validated;
    this.areaId = view.areaId;
    this.cells.clear();
  }

  /** The player arrived on a tile. */
  add(tile: Tile): void {
    this.put({ x: Math.floor(tile.x / this.cellTiles), y: Math.floor(tile.y / this.cellTiles) });
  }

  /** Every cell walked so far, for the event about to be sent; the next event starts empty. */
  take(): WalkedBatch {
    const batch = { areaId: this.areaId, cells: [...this.cells.values()] };
    this.cells.clear();
    return batch;
  }

  /** An event was not applied: its cells wait for the next one, unless the player is somewhere else by now. */
  putBack(batch: WalkedBatch): void {
    if (batch.areaId === this.areaId) batch.cells.forEach((cell) => this.put(cell));
  }

  private put(cell: WalkedCell): void {
    this.cells.set(`${cell.x},${cell.y}`, cell);
  }
}

/**
 * Sends a world event with the cells walked. They are taken once, so a retry inside `run` sends the same body: the
 * server tells a repeat from a new request by its hash (P-56).
 */
export async function sendWithWalk<View>(
  walked: WalkedCells,
  event: (cells: WalkedCell[], key: string) => Promise<View>,
  run: (action: (key: string) => Promise<View>) => Promise<boolean>,
): Promise<void> {
  const batch = walked.take();
  const applied = await run((key) => event(batch.cells, key));
  if (!applied) walked.putBack(batch);
}
