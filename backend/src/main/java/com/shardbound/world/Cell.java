package com.shardbound.world;

/**
 * A square of {@link WorldRules#cellTiles} × {@code cellTiles} tiles on an area's map, counted from its top-left
 * corner: the grain of the map's fog (P-87).
 */
public record Cell(int x, int y) {

    /** The cell a tile lies in. */
    public static Cell ofTile(int tileX, int tileY, int cellTiles) {
        return new Cell(Math.floorDiv(tileX, cellTiles), Math.floorDiv(tileY, cellTiles));
    }
}
