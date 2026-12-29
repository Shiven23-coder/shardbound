package com.shardbound.tools.content;

import com.shardbound.content.ContentFiles;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.stream.IntStream;

import static com.shardbound.content.ContentEdits.REAL;
import static com.shardbound.content.ContentEdits.withEdit;
import static com.shardbound.content.ContentEdits.withText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The content check (P-80): the real content passes, and each kind of mistake is named with its file and line. */
class ContentCheckTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ParkedContent PARKED = ParkedContent.read(JSON, ContentCli.PARKED);

    private static final String DOOR = "dialogue/cottage_door.json";
    private static final String MAREN = "dialogue/maren.json";
    private static final String LANE = "maps/eldmere_cottage_lane.tmj";

    private static ContentCheck.Report check(ContentFiles files) {
        return ContentCheck.run(JSON, files, PARKED);
    }

    /** The line of the only place a file says {@code words}. */
    private static int lineOf(ContentFiles files, String file, String words) {
        List<String> lines = files.text(file).lines().toList();
        List<Integer> found = IntStream.range(0, lines.size())
                .filter(i -> lines.get(i).contains(words)).mapToObj(i -> i + 1).toList();
        assertEquals(1, found.size(), file + " says " + words);
        return found.getFirst();
    }

    private static void assertFound(ContentCheck.Report report, String file, int line, String message) {
        assertTrue(report.errors().stream().anyMatch(f -> f.file().equals(file) && f.line() == line
                && f.message().contains(message)), "not in " + report.findings());
        assertFalse(report.passed());
    }

    /** The gate in CI: whatever is in content/ is sound, and all that cannot be reached is parked with a reason. */
    @Test
    void theRealContentIsSound() {
        ContentCheck.Report report = check(REAL);
        assertEquals(List.of(), report.findings());
        assertEquals(List.of(), report.skipped());
    }

    @Test
    void everyBrokenFileIsReportedNotOnlyTheFirst() {
        ContentFiles broken = withText(withText(REAL, MAREN, "\"to\": \"p04e\"", "\"to\": \"nowhere\""),
                "creeps.json", "\"baseHp\": 66", "\"baseHp\": \"many\"");
        ContentCheck.Report report = check(broken);
        assertFound(report, "creeps.json", lineOf(broken, "creeps.json", "\"baseHp\": \"many\""), "/creeps/0/baseHp");
        assertEquals(List.of("everything after the schemas: fix the errors above first"), report.skipped());

        ContentFiles twoStages = withEdit(withText(REAL, MAREN, "\"to\": \"p04e\"", "\"to\": \"nowhere\""), LANE,
                map -> object(map, "corvin").withArray("properties")
                        .forEach(p -> { if (p.get("name").asString().equals("npcId")) ((ObjectNode) p).put("value", "nobody"); }));
        ContentCheck.Report both = check(twoStages);
        assertFound(both, MAREN, lineOf(twoStages, MAREN, "Follow her inside"), "points to missing node nowhere");
        assertTrue(both.errors().stream().anyMatch(f -> f.file().equals(LANE)
                && f.message().contains("corvin names unknown npcId nobody")), both.findings().toString());
    }

    @Test
    void aFileThatIsNotJsonIsNamedWithTheLineWhereItBreaks() {
        ContentFiles broken = withText(REAL, MAREN, "\"id\": \"maren\"", "\"id\": maren");
        assertFound(check(broken), MAREN, lineOf(broken, MAREN, "\"id\": maren,"), "not valid JSON");
    }

    @Test
    void aLoopWithoutAWayOutIsFound() {
        ContentFiles broken = withText(REAL, DOOR, "\"end\": true", "\"to\": \"cottage_door\"");
        assertFound(check(broken), DOOR, 7, "node cottage_door: no way out");
    }

    @Test
    void aNodeWhoseChoicesCanAllBeLockedIsFound() {
        ContentFiles broken = withText(REAL, DOOR, "\"end\": true", "\"end\": true, \"conditions\": "
                + "[{ \"type\": \"STAT\", \"key\": \"level\", \"op\": \">=\", \"value\": 5 }]");
        assertFound(check(broken), DOOR, 7, "node cottage_door: every choice is locked when STAT level = 4");
    }

    @Test
    void anEntryThatNeverShowsIsFound() {
        ContentFiles broken = withEdit(MAREN, dialogue -> ((ObjectNode) dialogue.get("entries").get(1))
                .putArray("conditions").addObject()
                .put("type", "FLAG").put("key", "herald_defeated").put("op", ">=").put("value", 2));
        assertTrue(check(broken).errors().stream().anyMatch(f -> f.file().equals(MAREN)
                && f.message().contains("entry maren_shard never shows")), check(broken).findings().toString());
    }

    @Test
    void aWalledOffChestIsFound() {
        ContentFiles broken = withEdit("maps/eldmere_old_ruins.tmj", map -> object(map, "ruins_chest").put("x", 0).put("y", 0));
        ContentCheck.Report report = check(broken);
        assertTrue(report.errors().stream().anyMatch(f -> f.file().equals("maps/eldmere_old_ruins.tmj")
                && f.message().contains("ruins_chest cannot be reached")), report.findings().toString());
        assertEquals(List.of("what players can reach: fix the errors above first"), report.skipped());
    }

    @Test
    void aGateWhoseFlagIsNeverSetIsFound() {
        ContentFiles broken = withText(REAL, "dialogue/ash_falls.json", "\"key\": \"herald_risen\"", "\"key\": \"herald_rose\"");
        assertTrue(check(broken).errors().stream()
                .anyMatch(f -> f.message().contains("Flag herald_risen opens or closes a way but is never set")));
    }

    /** The flag is set in the content, so startup accepts it, but only behind a choice no player can take. */
    @Test
    void whatLiesBehindAGateNobodyCanOpenIsFound() {
        ContentFiles gated = withEdit("regions.json", regions -> regions.get("edges")
                .forEach(e -> { if (e.has("gateFlag")) ((ObjectNode) e).put("gateFlag", "wardens_open"); }));
        ContentFiles broken = withEdit(gated, "dialogue/forest_sign.json", dialogue -> {
            ObjectNode warden = (ObjectNode) dialogue.get("nodes").get(1).get("choices").get(0);
            ((ArrayNode) warden.get("effects")).addObject().put("type", "SET_FLAG").put("key", "wardens_open").put("value", 1);
        });
        ContentCheck.Report report = check(broken);
        assertFound(report, "regions.json", report.errors().stream().filter(f -> f.file().equals("regions.json"))
                .findFirst().orElseThrow().line(), "area eldmere_ash_rise: no player can ever reach it");
        assertFound(report, "world.json", lineOf(broken, "world.json", "\"id\": \"iron_longsword\""),
                "item iron_longsword: no player can ever get it");
    }

    @Test
    void anItemNobodyCanGetIsFound() {
        ContentFiles broken = withText(REAL, LANE, "\"value\": \"hunter_longbow\"", "\"value\": \"energy_tonic\"");
        assertFound(check(broken), "world.json", lineOf(broken, "world.json", "\"id\": \"hunter_longbow\""),
                "item hunter_longbow: no player can ever get it");
    }

    @Test
    void aParkedEntryThatCanBeReachedMustLeaveTheList() {
        ParkedContent stale = ParkedContent.parse(JSON, "parked.json", """
                { "parked": [
                  { "kind": "item", "id": "emberglass", "until": "V11a", "why": "later" },
                  { "kind": "item", "id": "cinder_grit", "until": "V11a", "why": "later" }
                ] }
                """);
        assertFound(ContentCheck.run(JSON, REAL, stale), "parked.json", 3, "item cinder_grit is parked, but it can be reached");
    }

    @Test
    void aFlagThatWaitsForALaterPhaseIsAWarningOnlyUntilItIsParked() {
        ContentCheck.Report unparked = ContentCheck.run(JSON, REAL, ParkedContent.NONE);
        assertTrue(unparked.findings().stream().anyMatch(f -> !f.isError() && f.message().startsWith("Flag met_wardens")));
        assertTrue(unparked.errors().stream().anyMatch(f -> f.message().startsWith("flag met_wardens")));
    }

    private static ObjectNode object(ObjectNode map, String name) {
        for (var layer : map.get("layers")) {
            for (var object : layer.path("objects")) {
                if (object.get("name").asString().equals(name)) {
                    return (ObjectNode) object;
                }
            }
        }
        throw new AssertionError("no object " + name);
    }
}
