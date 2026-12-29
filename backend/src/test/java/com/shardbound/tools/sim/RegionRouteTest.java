package com.shardbound.tools.sim;

import com.shardbound.engine.TestEngines;
import com.shardbound.progression.Attribute;
import com.shardbound.world.World;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A route has to play or explain everything its region holds, and name only what is there (P-78). */
class RegionRouteTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> PROFILES = SkillProfile.read(JSON, SkillProfile.FILE).keySet();
    private static final World WORLD = TestEngines.content().world();

    private static String eldmere() throws IOException {
        return Files.readString(RegionRoute.FOLDER.resolve("eldmere.json")).replace("\r\n", "\n");
    }

    private static List<String> problems(String route) {
        return RegionRoute.parse(JSON, route).problems(WORLD, PROFILES);
    }

    private static String without(String route, String step) {
        assertTrue(route.contains(step), step);
        return route.replace(step, "");
    }

    @Test
    void everyRouteFitsTheContent() throws IOException {
        try (Stream<Path> files = Files.list(RegionRoute.FOLDER)) {
            List<String> regions = files.map(f -> f.getFileName().toString())
                    .filter(f -> f.endsWith(".json") && !f.endsWith(".schema.json")).map(f -> f.replace(".json", "")).toList();
            assertTrue(regions.contains("eldmere"));
            for (String region : regions) {
                RegionRoute route = RegionRoute.read(JSON, region);
                assertEquals(region, route.region());
                assertEquals(List.of(), route.problems(WORLD, PROFILES));
            }
        }
    }

    @Test
    void aForgottenCreepChestOrBossIsNamed() throws IOException {
        String noCreep = eldmere().replace("{ \"fight\": \"field_creep_a\" },", "");
        assertEquals(List.of("the route leaves out the creep spawn field_creep_a in eldmere_mill_road:"
                + " play it or add it to skipped with the reason"), problems(noCreep));
        String noChest = without(eldmere(), "    { \"open\": \"stream_chest\", \"builds\": [\"strongest\"] },\n");
        assertEquals(List.of("the route leaves out the chest stream_chest in eldmere_mill_road:"
                + " play it or add it to skipped with the reason"), problems(noChest));
        String noBoss = without(eldmere(), ",\n    { \"boss\": \"herald_trigger\" }");
        assertEquals(List.of("the route leaves out the trigger herald_trigger in eldmere_ash_rise:"
                + " play it or add it to skipped with the reason"), problems(noBoss));
    }

    @Test
    void namesThatAreNotThereAreReported() throws IOException {
        assertEquals(List.of("open: there is no old_chest in eldmere_square",
                        "the route leaves out the chest square_chest in eldmere_square: play it or add it to skipped with the reason"),
                problems(eldmere().replace("\"open\": \"square_chest\"", "\"open\": \"old_chest\"")));
        assertTrue(problems(eldmere().replace("\"builds\": [\"dexterity\", \"strongest\"]", "\"builds\": [\"archer\"]"))
                .contains("a step: there is no build archer"));
        assertTrue(problems(eldmere().replace("\"object\": \"corvin_stall\"", "\"object\": \"square_chest\""))
                .contains("skipped: square_chest in eldmere_square is on the route"));
    }

    @Test
    void aTargetForAPaceItsBuildCannotPlayIsReported() throws IOException {
        String grindingHatchet = eldmere().replaceFirst("\"build\": \"strength\", \"pace\": \"level-4\"",
                "\"build\": \"strength\", \"pace\": \"grind\"");
        assertEquals(List.of("target \"Guarding, the Herald falls at the first attempt\": the build strength does not play the pace grind"),
                problems(grindingHatchet));
    }

    @Test
    void theSchemaNamesTheStepThatIsWrong() throws IOException {
        String typo = eldmere().replaceFirst("\"fight\": \"meadow_creep_b\"", "\"fights\": \"meadow_creep_b\"");
        String message = assertThrows(IllegalArgumentException.class, () -> RegionRoute.parse(JSON, typo)).getMessage();
        assertTrue(message.contains("/steps/1"), message);
    }

    @Test
    void onlyTheBuildThatWantsTheUpgradePlaysTheGrindForIt() {
        RegionRoute route = RegionRoute.read(JSON, "eldmere");
        assertTrue(route.plays(route.builds().get("strongest"), "grind"));
        assertFalse(route.plays(route.builds().get("strength"), "grind"));
        assertFalse(route.plays(route.builds().get("underlevelled"), "level-4"));
        assertTrue(route.plays(route.builds().get("underlevelled"), "one-lap"));
    }

    @Test
    void theFirstRaiseOfABuildIsBoughtAtLevelOne() {
        Build build = new Build("b", "b", List.of(Attribute.VIGOR, Attribute.STRENGTH), null, 10, 0);
        assertEquals(List.of(Attribute.VIGOR, Attribute.STRENGTH, Attribute.VIGOR),
                Stream.of(1, 2, 3).map(build::raiseAt).toList());
    }
}
