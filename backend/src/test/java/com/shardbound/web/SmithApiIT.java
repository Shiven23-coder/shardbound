package com.shardbound.web;

import com.shardbound.content.GameContent;
import com.shardbound.engine.GameState;
import com.shardbound.support.IntegrationTest;
import com.shardbound.support.MutableClock;
import com.shardbound.support.QuickRoute;
import com.shardbound.support.TestApi;
import com.shardbound.support.TestApi.Response;
import com.shardbound.world.AreaMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tempering over HTTP (P-73) from the smith rehearsal (500 Shards, 6 Grit): one transaction, once per key, and
 * a reason with every refusal.
 */
@ActiveProfiles({"test", "e2e"})
class SmithApiIT extends IntegrationTest {

    private static final String SQUARE = "eldmere_square";
    private static final String HATCHET = "woodcutter_hatchet";

    @Autowired
    private GameContent content;

    @Autowired
    private MutableClock clock;

    @Autowired
    private GameSessions sessions;

    @Autowired
    private JdbcClient jdbc;

    private String session;

    @BeforeEach
    void inTheSquare() {
        int player = api.profile("smith-" + System.nanoTime() % 1_000_000_000);
        Response created = api.post("/api/game/new", null, Map.of("playerId", player, "demoMode", false));
        TestApi.expect(200, created);
        session = created.body().get("sessionId").asString();
        post("/api/debug/ready-for-the-smith", Map.of());
    }

    private JsonNode post(String path, Object body) {
        Response response = api.post(path, session, body);
        TestApi.expect(200, response);
        return response.body();
    }

    private JsonNode choose(JsonNode view, String label) {
        for (JsonNode choice : view.get("dialogue").get("choices")) {
            if (choice.get("label").asString().startsWith(label)) {
                return post("/api/dialogue/choose", Map.of("choiceId", choice.get("id").asInt()));
            }
        }
        throw new AssertionError("No choice " + label + " in " + view.get("dialogue"));
    }

    private JsonNode speakToBrann() {
        AreaMap square = content.world().mapOf(SQUARE);
        GameState state = sessions.require(session);
        int[] spot = QuickRoute.standingSpot(square, square.collision(), square.object("brann").orElseThrow(),
                square.tileOf(state.position().x()), square.tileOf(state.position().y()),
                content.worldRules().interactRange());
        clock.advance(Duration.ofMinutes(1));
        return post("/api/world/interact", Map.of("targetId", "brann", "x", spot[0], "y", spot[1], "facing", "UP"));
    }

    /** Turns the lesson down, then opens the panel: 500 Shards, 6 Grit, everything at +0. */
    private JsonNode openPanel() {
        JsonNode panel = choose(choose(speakToBrann(), "Not now"), "Temper a weapon");
        assertEquals("SMITH", panel.get("mode").asString());
        return panel;
    }

    private static int grit(JsonNode view) {
        for (JsonNode item : view.get("inventory").get("items")) {
            if ("cinder_grit".equals(item.get("id").asString())) {
                return item.get("qty").asInt();
            }
        }
        return 0;
    }

    private static void assertGear(int upgrade, int shards, int grit, JsonNode view) {
        assertEquals(upgrade, view.get("hud").get("weapon").get("upgrade").asInt(), "upgrade");
        assertEquals(shards, view.get("hud").get("shards").asInt(), "Shards");
        assertEquals(grit, grit(view), "Cinder Grit");
    }

    @Test
    void theLessonTempersForGritAloneAndTheNextStepIsPaid() {
        JsonNode done = choose(speakToBrann(), "Hand him your weapon");
        assertGear(1, 500, 4, done);
        choose(done, "Thank him");
        choose(speakToBrann(), "Temper a weapon");
        assertGear(2, 100, 0, post("/api/smith/temper", Map.of("itemId", HATCHET)));
        assertEquals("WORLD", post("/api/smith/leave", Map.of()).get("mode").asString());
    }

    @Test
    void aRetriedTemperIsPaidOnce() {
        openPanel();
        String key = TestApi.newKey();
        Map<String, Object> hatchet = Map.of("itemId", HATCHET);
        TestApi.expect(200, api.postKeyed("/api/smith/temper", session, hatchet, key));
        Response retry = api.postKeyed("/api/smith/temper", session, hatchet, key);
        TestApi.expect(200, retry);
        assertGear(1, 400, 4, retry.body());

        Response reused = api.postKeyed("/api/smith/temper", session, Map.of("itemId", "rusty_shortsword"), key);
        assertEquals(422, reused.status());
        assertEquals("IDEMPOTENCY_KEY_REUSED", reused.code());
        assertEquals(400, api.postKeyed("/api/smith/temper", session, hatchet, null).status(), "a key is required");
    }

    /** The run is one row: another server's newer write refuses all of it, so no Shards or Grit go missing. */
    @Test
    void aTemperWhoseWriteFailsChangesNothing() {
        openPanel();
        jdbc.sql("UPDATE active_run SET version = version + 1 WHERE session_token_hash = sha256(convert_to(:id, 'UTF8'))").param("id", session).update();
        Response lost = api.post("/api/smith/temper", session, Map.of("itemId", HATCHET));
        assertEquals(409, lost.status());
        assertEquals("RUN_CONFLICT", lost.code());
        JsonNode reloaded = api.get("/api/game", session).body();
        assertGear(0, 500, 6, reloaded);
        assertEquals("SMITH", reloaded.get("mode").asString());
    }

    @Test
    void refusalsAre409WithTheirReason() {
        Response away = api.post("/api/smith/temper", session, Map.of("itemId", HATCHET));
        assertRefused("NOT_IN_SMITH", away);
        openPanel();
        assertRefused("NOT_OWNED", api.post("/api/smith/temper", session, Map.of("itemId", "iron_longsword")));
        post("/api/smith/temper", Map.of("itemId", HATCHET));
        post("/api/smith/temper", Map.of("itemId", HATCHET));                 // 100 + 400 Shards, 2 + 4 Grit: spent
        Response both = api.post("/api/smith/temper", session, Map.of("itemId", HATCHET));
        assertRefused("NOT_ENOUGH_SHARDS_OR_MATERIAL", both);
        assertEquals("Not enough Shards or Cinder Grit.", both.body().get("detail").asString());
        sessions.require(session).stats().addShards(900);
        assertRefused("NOT_ENOUGH_MATERIAL", api.post("/api/smith/temper", session, Map.of("itemId", HATCHET)));
    }

    private static void assertRefused(String reason, Response response) {
        assertEquals(409, response.status());
        assertEquals("SMITH_REFUSED", response.code());
        assertEquals(reason, response.body().get("reason").asString());
    }
}
