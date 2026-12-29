package com.shardbound.web;

import com.shardbound.content.GameContent;
import com.shardbound.engine.GameState;
import com.shardbound.save.SaveCodec;
import com.shardbound.save.SaveFormat;
import com.shardbound.support.IntegrationTest;
import com.shardbound.support.MutableClock;
import com.shardbound.support.QuickRoute;
import com.shardbound.support.QuickRouteDriver;
import com.shardbound.support.TestApi;
import com.shardbound.support.TestApi.Response;
import com.shardbound.world.AreaMap;
import com.shardbound.world.Cell;
import com.shardbound.world.MapObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ground walked, over HTTP and through the database (P-87), and a 0.6.0 save and run met by this server. */
class NavigationApiIT extends IntegrationTest {

    private static final String LANE = "eldmere_cottage_lane";
    private static final Cell NEAR_HOME = new Cell(3, 2);

    @Autowired
    private GameContent content;
    @Autowired
    private MutableClock clock;
    @Autowired
    private GameSessions sessions;
    @Autowired
    private JdbcClient jdbc;

    private int newPlayer() {
        return api.profile("nav-" + System.nanoTime() % 1_000_000_000);
    }

    private String inTheLane() {
        Response created = api.post("/api/game/new", null, Map.of("playerId", newPlayer(), "demoMode", false));
        String session = created.body().get("sessionId").asString();
        new QuickRouteDriver(api, content, clock, session).playUntil(created.body(), QuickRoute.STEPS.subList(0, 1), v -> false);
        clock.advance(Duration.ofMinutes(1));
        return session;
    }

    private Map<String, Object> exitToRuins(List<Cell> walked) {
        AreaMap lane = content.world().mapOf(LANE);
        MapObject exit = lane.object("to_ruins").orElseThrow();
        return Map.of("exitId", "to_ruins", "x", lane.centre(exit.x()), "y", lane.centre(exit.y()), "facing", "UP",
                "walked", walked);
    }

    @Test
    void theCellsWalkedAreStoredWithTheRunAndARetryIsARepeat() {
        String session = inTheLane();
        String key = TestApi.newKey();
        Map<String, Object> body = exitToRuins(List.of(NEAR_HOME));
        TestApi.expect(200, api.postKeyed("/api/world/exit", session, body, key));
        Response retry = api.postKeyed("/api/world/exit", session, body, key);
        TestApi.expect(200, retry);
        assertEquals("eldmere_old_ruins", retry.body().get("world").get("areaId").asString());

        sessions.evict(session);                                        // the server forgets: the database remembers
        GameState reloaded = sessions.require(session);
        assertTrue(reloaded.explored().isExplored(LANE, NEAR_HOME));
        assertTrue(reloaded.explored().isDiscovered("eldmere_old_ruins"));
        assertFalse(reloaded.explored().isDiscovered("eldmere_square"));

        Response other = api.postKeyed("/api/world/exit", session, exitToRuins(List.of()), key);
        assertEquals("IDEMPOTENCY_KEY_REUSED", other.code(), "the cells are part of the request");
    }

    @Test
    void moreCellsThanAnyAreaHasIsNotAValidRequest() {
        Response refused = api.post("/api/world/exit", inTheLane(),
                exitToRuins(Collections.nCopies(Requests.MAX_WALKED + 1, NEAR_HOME)));
        assertEquals(400, refused.status());
        assertEquals("VALIDATION_FAILED", refused.code());
    }

    /** The playtest counters are stored and inspected, and no answer a player gets names them. */
    @Test
    void theCountersShowInTheInspectorAndNeverInTheSessionView() {
        String session = inTheLane();
        AreaMap lane = content.world().mapOf(LANE);
        MapObject rat = lane.object("meadow_creep_a").orElseThrow();
        List<Response> answers = new ArrayList<>();
        answers.add(api.post("/api/world/encounter", session, Map.of("creepId", rat.name(), "x", lane.centre(rat.x()),
                "y", lane.centre(rat.y() - 1), "facing", "DOWN")));
        TestApi.expect(200, answers.getLast());
        while (answers.getLast().body().get("mode").asString().equals("BATTLE")) {
            sessions.require(session).stats().damage(1000);
            answers.add(api.post("/api/battle/action", session, Map.of("kind", "GUARD", "slot", 0)));
        }
        sessions.evict(session);
        answers.add(api.get("/api/game", session));

        JsonNode inspected = api.get("/api/debug/inspector", session).body();
        assertEquals("{\"storm_rat\":1}", inspected.get("creepDeaths").toString());
        assertEquals("{}", inspected.get("bossAttempts").toString());
        for (Response answer : answers) {
            TestApi.expect(200, answer);
            assertFalse(answer.body().toString().matches("(?s).*(creepDeaths|bossAttempts|playtest).*"), answer.body().toString());
        }
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/saves/v5/" + name));
    }

    @Test
    void aSaveSlotWrittenByV060LoadsAndIsStoredInTheNewFormat() throws IOException {
        int player = newPlayer();
        jdbc.sql("""
                INSERT INTO save_slot (player_id, slot_no, save_version, level, area_id, playtime_seconds, data)
                VALUES (:p, 1, 5, 1, 'eldmere_square', 0, CAST(:data AS jsonb))
                """).param("p", player).param("data", fixture("square-after-herald.json")).update();

        Response loaded = api.post("/api/saves/1/load?playerId=" + player, null, null);
        TestApi.expect(200, loaded);
        assertEquals("WORLD", loaded.body().get("mode").asString());
        assertEquals("eldmere_square", loaded.body().get("world").get("areaId").asString());

        var stored = jdbc.sql("SELECT save_version, data::text AS data FROM save_slot WHERE player_id = :p AND slot_no = 1")
                .param("p", player).query((rs, row) -> Map.entry(rs.getInt("save_version"), rs.getString("data"))).single();
        assertEquals(SaveFormat.CURRENT_VERSION, stored.getKey());
        assertEquals(Map.of("ashen_herald", 1), SaveCodec.standard().readSave(stored.getValue(), stored.getKey()).bestiary());
    }

    @Test
    void aRunLeftUnfinishedInV060GoesOnWhereItStopped() throws Exception {
        String session = "v060-run-" + System.nanoTime();
        jdbc.sql("""
                INSERT INTO active_run (player_id, session_token_hash, version, save_version, data)
                VALUES (:p, :hash, 1, 5, CAST(:data AS jsonb))
                """).param("p", newPlayer()).param("data", fixture("run-creep-fight.json"))
                .param("hash", MessageDigest.getInstance("SHA-256").digest(session.getBytes(StandardCharsets.UTF_8))).update();

        Response resumed = api.get("/api/game", session);
        TestApi.expect(200, resumed);
        assertEquals("BATTLE", resumed.body().get("mode").asString());
        assertEquals("Storm Rat", resumed.body().get("battle").get("enemy").get("name").asString());

        Response view = resumed;
        while (view.body().get("mode").asString().equals("BATTLE")) {
            view = api.post("/api/battle/action", session, Map.of("kind", "STRIKE", "slot", 0));
            TestApi.expect(200, view);
        }
        sessions.evict(session);
        assertEquals(Map.of("storm_rat", 1), sessions.require(session).bestiaryView());
    }
}
