import { describe, expect, it } from 'vitest';
import { makeView } from '../testing/fixtures';
import type { WorldView } from '../api/types';
import { sendWithWalk, WalkedCells } from './walkedCells';

function worldAt(areaId: string, x: number, y: number): WorldView {
  const { world } = makeView();
  return { ...world, areaId, player: { ...world.player, x, y } };
}

function inTheLane(): WalkedCells {
  const walked = new WalkedCells(4);
  walked.follow(worldAt('lane', 120, 168));
  return walked;
}

describe('WalkedCells (P-87)', () => {
  it('reports each cell crossed once, and starts empty after that', () => {
    const walked = inTheLane();
    for (let x = 7; x <= 12; x++) walked.add({ x, y: 10 });
    walked.add({ x: 11, y: 10 });
    expect(walked.take()).toEqual({ areaId: 'lane', cells: [{ x: 1, y: 2 }, { x: 2, y: 2 }, { x: 3, y: 2 }] });
    expect(walked.take().cells).toEqual([]);
  });

  it('keeps the walk while the server has not moved the player, such as after using an item', () => {
    const walked = inTheLane();
    walked.add({ x: 0, y: 0 });
    walked.follow(worldAt('lane', 120, 168));
    expect(walked.take().cells).toHaveLength(1);
  });

  it('forgets the walk when the server puts the player elsewhere, such as another save', () => {
    const walked = inTheLane();
    walked.add({ x: 0, y: 0 });
    walked.follow(worldAt('lane', 8, 8));
    expect(walked.take().cells).toEqual([]);
  });
});

describe('sendWithWalk', () => {
  it('sends the same cells when the action is retried (P-56)', async () => {
    const walked = inTheLane();
    walked.add({ x: 5, y: 5 });
    const sent: unknown[] = [];
    const retrying = async (action: (key: string) => Promise<void>) => {
      await action('key-1');
      walked.add({ x: 20, y: 20 });
      await action('key-1');
      return true;
    };
    await sendWithWalk(walked, async (cells, key) => void sent.push([key, cells]), retrying);
    expect(sent).toEqual([['key-1', [{ x: 1, y: 1 }]], ['key-1', [{ x: 1, y: 1 }]]]);
    expect(walked.take().cells).toEqual([{ x: 5, y: 5 }]);
  });

  it('puts the cells back for the next event when the server refused this one', async () => {
    const walked = inTheLane();
    walked.add({ x: 5, y: 5 });
    await sendWithWalk(walked, async () => undefined, async () => false);
    expect(walked.take().cells).toEqual([{ x: 1, y: 1 }]);
  });

  it('drops them when the player is in another area by then', async () => {
    const walked = inTheLane();
    walked.add({ x: 5, y: 5 });
    await sendWithWalk(walked, async () => undefined, async () => {
      walked.follow(worldAt('ruins', 8, 8));
      return false;
    });
    expect(walked.take().cells).toEqual([]);
  });
});
