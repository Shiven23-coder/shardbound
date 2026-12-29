package com.shardbound.save;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Save format 5 → 6 (P-87). */
class NavigationUpgradeTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    private ObjectNode upgrade(String area, String flags) {
        ObjectNode document = (ObjectNode) mapper.readTree(
                "{\"world\": {\"area\": \"" + area + "\"}, \"flags\": " + flags + "}");
        return new NavigationUpgrade().apply(document);
    }

    private String explored(String area, String flags) {
        return upgrade(area, flags).get("explored").toString();
    }

    @Test
    void onTheStormNightOnlyTheLaneIsKnownAndItsGroundIsFogged() {
        ObjectNode after = upgrade("eldmere_cottage_lane", "{\"storm_night\": 1}");
        assertEquals("{\"eldmere_cottage_lane\":[]}", after.get("explored").toString());
        assertEquals("{}", after.get("bestiary").toString());
    }

    @Test
    void theAreaStoodInIsKnownWithTheWayThere() {
        assertEquals("{\"eldmere_cottage_lane\":[],\"eldmere_mill_road\":[],\"eldmere_square\":[]}",
                explored("eldmere_mill_road", "{}"));
    }

    @Test
    void aFlagSetInAnAreaMakesItKnownAndAFlagBackAtZeroDoesNot() {
        assertEquals("{\"eldmere_cottage_lane\":[],\"eldmere_old_ruins\":[]}",
                explored("eldmere_cottage_lane", "{\"dawn\": 1, \"following_corvin\": 0}"));
        assertEquals("{\"eldmere_cottage_lane\":[],\"eldmere_mill_road\":[],\"eldmere_square\":[]}",
                explored("eldmere_cottage_lane", "{\"chest_stream\": 1}"));
    }

    @Test
    void theHeraldsFallIsOneKillAndMakesTheRiseKnown() {
        ObjectNode after = upgrade("eldmere_cottage_lane", "{\"herald_defeated\": 1}");
        assertEquals("{\"ashen_herald\":1}", after.get("bestiary").toString());
        assertEquals("{\"bossAttempts\":{},\"creepDeaths\":{}}", after.get("playtest").toString(), "not inferred from the flag");
        assertEquals("{\"eldmere_ash_rise\":[],\"eldmere_cottage_lane\":[],\"eldmere_old_ruins\":[]}",
                after.get("explored").toString());
    }
}
