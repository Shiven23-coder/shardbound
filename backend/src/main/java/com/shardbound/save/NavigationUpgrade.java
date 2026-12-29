package com.shardbound.save;

import tools.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Format 5 → 6 (V8, P-87): the save remembers which areas are discovered and what was walked in them, and the
 * foes met with their kills. An older save shows where the player has been only through its story flags, lit
 * Lanterns and current area, and nothing of the ground they walked, so those areas are discovered and still
 * fogged. Of the kills it records one: the Herald's. The playtest counters start at zero, whatever the flags say:
 * a guess would spoil the numbers.
 *
 * <p>The values are frozen V6b knowledge: they never change with later content.
 */
final class NavigationUpgrade implements SaveUpgrade {

    private static final String LANE = "eldmere_cottage_lane";
    private static final String RUINS = "eldmere_old_ruins";
    private static final String SQUARE = "eldmere_square";
    private static final String MILL = "eldmere_mill_road";
    private static final String RISE = "eldmere_ash_rise";

    /** Area → the flags that are only ever set there. */
    private static final Map<String, Set<String>> SET_IN = Map.of(
            RUINS, Set.of("dawn", "lantern_lit_ruins", "chest_ruins", "cache_crater"),
            SQUARE, Set.of("_once_eldmere_square_square_dawn", "chest_square", "following_corvin", "brann_taught_ember",
                    "brann_lesson", "brann_lesson_declined", "brann_longsword_line"),
            MILL, Set.of("chest_stream", "cache_millstone"),
            RISE, Set.of("_seen_herald_intro", "herald_defeated"));
    /** Area → the area on the only way to it from the start. */
    private static final Map<String, String> REACHED_THROUGH = Map.of(RUINS, LANE, SQUARE, LANE, MILL, SQUARE, RISE, RUINS);

    @Override
    public int fromVersion() {
        return 5;
    }

    @Override
    public ObjectNode apply(ObjectNode document) {
        Set<String> discovered = new TreeSet<>();
        discover(document.path("world").path("area").asString(LANE), discovered);
        SET_IN.forEach((area, flags) -> {
            if (flags.stream().anyMatch(flag -> isSet(document, flag))) {
                discover(area, discovered);
            }
        });
        ObjectNode explored = document.putObject("explored");
        discovered.forEach(explored::putArray);

        ObjectNode bestiary = document.putObject("bestiary");
        if (isSet(document, "herald_defeated")) {
            bestiary.put("ashen_herald", 1);
        }
        ObjectNode playtest = document.putObject("playtest");
        playtest.putObject("bossAttempts");
        playtest.putObject("creepDeaths");
        return document;
    }

    /** The area, and every area passed on the way there. */
    private static void discover(String area, Set<String> discovered) {
        for (String at = area; at != null; at = REACHED_THROUGH.get(at)) {
            discovered.add(at);
        }
    }

    private static boolean isSet(ObjectNode document, String flag) {
        return document.path("flags").path(flag).asInt(0) != 0;
    }
}
