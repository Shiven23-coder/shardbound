package com.shardbound.web;

import com.shardbound.battle.BattleEngine;
import com.shardbound.content.GameContent;
import com.shardbound.engine.GameState;
import com.shardbound.engine.TestBattles;
import com.shardbound.support.IntegrationTest;
import com.shardbound.support.TestApi;
import com.shardbound.support.TestApi.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Quick slots over HTTP (P-74): bound once per key, used in the world, and first on the battle's BAG page. */
@ActiveProfiles({"test", "e2e"})
class QuickSlotsApiIT extends IntegrationTest {

    private static final String DRAUGHT = "lantern_draught";
    private static final String TONIC = "energy_tonic";

    @Autowired
    private GameContent content;

    @Autowired
    private GameSessions sessions;

    private String session;

    @BeforeEach
    void inTheSquareWithATonic() {
        int player = api.profile("slots-" + System.nanoTime() % 1_000_000_000);
        Response created = api.post("/api/game/new", null, Map.of("playerId", player, "demoMode", false));
        TestApi.expect(200, created);
        session = created.body().get("sessionId").asString();
        TestApi.expect(200, api.post("/api/debug/ready-for-the-smith", session, Map.of()));
    }

    private static Map<String, Object> slots(String... ids) {
        return Map.of("slots", Arrays.asList(ids));
    }

    @Test
    void aBindingIsStoredWithTheRunAndRefusedForAWeapon() {
        String key = TestApi.newKey();
        TestApi.expect(200, api.postKeyed("/api/inventory/quick-slots", session, slots(TONIC, DRAUGHT, null, null), key));
        Response retry = api.postKeyed("/api/inventory/quick-slots", session, slots(TONIC, DRAUGHT, null, null), key);
        TestApi.expect(200, retry);
        assertEquals(TONIC, retry.body().get("hud").get("quickSlots").get(0).get("itemId").asString());

        Response weapon = api.post("/api/inventory/quick-slots", session, slots("woodcutter_hatchet", null, null, null));
        assertEquals(409, weapon.status());
        assertEquals("ACTION_NOT_ALLOWED", weapon.code());
        assertEquals(400, api.post("/api/inventory/quick-slots", session, slots(TONIC)).status(), "always four slots");
    }

    @Test
    void theDraughtFromTheBagPagesFirstRowTakesTheTurn() {
        TestApi.expect(200, api.post("/api/inventory/quick-slots", session, slots(DRAUGHT, TONIC, null, null)));
        GameState state = sessions.require(session);
        state.stats().damage(40);
        TestBattles.begin(state, new BattleEngine(content.battle(), content.items())
                .start(state, content.battle().creeps().get("mire_slime"), 1, null, null, true));
        JsonNode battle = api.get("/api/game", session).body().get("battle");
        List<String> bag = List.of(battle.get("menu").get("bag").get(0).get("id").asString(),
                battle.get("menu").get("bag").get(1).get("id").asString());
        assertEquals(List.of(DRAUGHT, TONIC), bag);

        Response drink = api.post("/api/battle/action", session, Map.of("kind", "ITEM", "slot", 0, "itemId", DRAUGHT));
        TestApi.expect(200, drink);
        assertEquals(2, drink.body().get("hud").get("quickSlots").get(0).get("qty").asInt(), "one charge drunk");
        assertTrue(drink.body().get("battle").get("round").asInt() > battle.get("round").asInt(), "and the round passed");
    }

    @Test
    void anItemThatWouldDoNothingIsRefusedAndSpendsNeitherItselfNorTheTurn() {
        assertRefused("FULL_HP", api.post("/api/inventory/use", session, Map.of("itemId", DRAUGHT)));
        assertRefused("FULL_FP", api.post("/api/inventory/use", session, Map.of("itemId", TONIC)));
        GameState state = sessions.require(session);
        TestBattles.begin(state, new BattleEngine(content.battle(), content.items())
                .start(state, content.battle().creeps().get("mire_slime"), 1, null, null, true));
        JsonNode before = api.get("/api/game", session).body();
        assertRefused("FULL_HP", api.post("/api/battle/action", session, Map.of("kind", "ITEM", "slot", 0, "itemId", DRAUGHT)));
        JsonNode after = api.get("/api/game", session).body();
        assertEquals(before.get("battle"), after.get("battle"), "no turn passed");
        assertEquals("FULL_HP", after.get("battle").get("menu").get("bag").get(0).get("refusal").asString());
        assertEquals(3, after.get("hud").get("quickSlots").get(0).get("qty").asInt(), "no charge drunk");
    }

    private static void assertRefused(String reason, Response response) {
        assertEquals(409, response.status());
        assertEquals("ITEM_REFUSED", response.code());
        assertEquals(reason, response.body().get("reason").asString());
    }

    @Test
    void aSlotIsUsedInTheWorldThroughTheInventory() {
        GameState state = sessions.require(session);
        state.stats().damage(40);
        Response used = api.post("/api/inventory/use", session, Map.of("itemId", DRAUGHT));
        TestApi.expect(200, used);
        assertEquals(2, used.body().get("hud").get("quickSlots").get(0).get("qty").asInt());
    }
}
