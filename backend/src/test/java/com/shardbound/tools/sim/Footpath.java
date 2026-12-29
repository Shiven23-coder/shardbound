package com.shardbound.tools.sim;

import com.shardbound.world.CollisionGrid;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;

/** Shortest walks on an area's tiles, around what the player keeps away from. */
final class Footpath {

    record Tile(int x, int y) { }

    interface TileTest {
        boolean test(int x, int y);
    }

    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private Footpath() {
    }

    /**
     * The shortest 4-way walk from {@code from} (included) to the nearest tile that is a {@code goal}, never over an
     * {@code avoided} tile (indexed y · width + x); the tile the player stands on is allowed. Breadth-first search, O(width · height).
     */
    static Optional<List<Tile>> find(CollisionGrid grid, Tile from, TileTest goal, BitSet avoided) {
        int[] cameFrom = new int[grid.width() * grid.height()];
        Arrays.fill(cameFrom, -1);
        int start = from.y() * grid.width() + from.x();
        cameFrom[start] = start;
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            int cell = queue.poll();
            int x = cell % grid.width();
            int y = cell / grid.width();
            if (goal.test(x, y) && !avoided.get(cell)) {
                return Optional.of(trace(cameFrom, cell, grid.width()));
            }
            for (int[] step : STEPS) {
                int nx = x + step[0];
                int ny = y + step[1];
                int next = ny * grid.width() + nx;
                if (grid.walkable(nx, ny) && cameFrom[next] < 0 && !avoided.get(next)) {
                    cameFrom[next] = cell;
                    queue.add(next);
                }
            }
        }
        return Optional.empty();
    }

    private static List<Tile> trace(int[] cameFrom, int end, int width) {
        List<Tile> path = new ArrayList<>();
        for (int cell = end; ; cell = cameFrom[cell]) {
            path.add(new Tile(cell % width, cell / width));
            if (cameFrom[cell] == cell) {
                return path.reversed();
            }
        }
    }
}
