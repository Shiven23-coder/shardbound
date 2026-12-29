package com.shardbound.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The ground a player has walked, per area, in {@link Cell}s (P-87). An area with an entry is discovered, even
 * when none of its cells is known: a save from before format 6 knows which areas, not where in them.
 *
 * <p>Saved as text rows from the top, {@code #} for a cell walked and {@code .} for one not, each row and the list
 * ending with its last {@code #}.
 */
public final class ExploredCells {

    private static final char WALKED = '#';
    private static final char UNKNOWN = '.';

    private final Map<String, List<BitSet>> areas = new TreeMap<>();

    /** The area is known, whatever is known of its ground. */
    public void discover(String areaId) {
        areas.computeIfAbsent(areaId, id -> new ArrayList<>());
    }

    /** A cell inside the area's map was walked; the area is discovered. */
    public void reveal(String areaId, Cell cell) {
        discover(areaId);
        List<BitSet> rows = areas.get(areaId);
        while (rows.size() <= cell.y()) {
            rows.add(new BitSet());
        }
        rows.get(cell.y()).set(cell.x());
    }

    public boolean isDiscovered(String areaId) {
        return areas.containsKey(areaId);
    }

    public boolean isExplored(String areaId, Cell cell) {
        List<BitSet> rows = areas.getOrDefault(areaId, List.of());
        return cell.y() >= 0 && cell.y() < rows.size() && cell.x() >= 0 && rows.get(cell.y()).get(cell.x());
    }

    /** Area id → its rows, for snapshots. */
    public Map<String, List<String>> rowsView() {
        Map<String, List<String>> view = new TreeMap<>();
        areas.forEach((areaId, rows) -> view.put(areaId, rows.stream().map(ExploredCells::text).toList()));
        return view;
    }

    /** Puts an area's stored rows back; cells outside a map that has changed since are left out. */
    public void restore(String areaId, List<String> rows, AreaMap map, int cellTiles) {
        discover(areaId);
        for (int y = 0; y < rows.size(); y++) {
            for (int x = 0; x < rows.get(y).length(); x++) {
                if (rows.get(y).charAt(x) == WALKED && x * cellTiles < map.width() && y * cellTiles < map.height()) {
                    reveal(areaId, new Cell(x, y));
                }
            }
        }
    }

    private static String text(BitSet row) {
        StringBuilder text = new StringBuilder(row.length());
        for (int x = 0; x < row.length(); x++) {
            text.append(row.get(x) ? WALKED : UNKNOWN);
        }
        return text.toString();
    }
}
