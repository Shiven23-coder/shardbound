package com.shardbound.tools.sim;

import com.shardbound.battle.BattleAction;
import com.shardbound.progression.Attribute;
import com.shardbound.support.MutableClock;
import com.shardbound.support.TestApi;
import com.shardbound.support.TestApi.Response;
import com.shardbound.view.SessionView;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Plays a new game over HTTP, as the client does (P-81). The server's test clock moves on by the time a walk takes,
 * so its speed check sees what it would see of a person.
 */
final class RestDriver implements GameDriver {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final TestApi api;
    private final MutableClock clock;
    private final String session;

    RestDriver(TestApi api, MutableClock clock, int playerId) {
        this.api = api;
        this.clock = clock;
        this.session = view(api.post("/api/game/new", null, Map.of("playerId", playerId, "demoMode", false))).sessionId();
    }

    @Override
    public SessionView view() {
        return view(api.get("/api/game", session));
    }

    @Override
    public void walked(Duration time) {
        clock.advance(time);
    }

    @Override
    public SessionView choose(int choiceId) {
        return post("/api/dialogue/choose", Map.of("choiceId", choiceId));
    }

    @Override
    public SessionView exit(String exit, int x, int y) {
        return post("/api/world/exit", at(x, y, "exitId", exit));
    }

    @Override
    public SessionView interact(String target, int x, int y) {
        return post("/api/world/interact", at(x, y, "targetId", target));
    }

    @Override
    public SessionView encounter(String creep, int x, int y) {
        return post("/api/world/encounter", at(x, y, "creepId", creep));
    }

    @Override
    public SessionView recover(int x, int y) {
        return post("/api/world/recover", Map.of("x", x, "y", y, "facing", "DOWN"));
    }

    @Override
    public SessionView finishCutscene(String cutscene) {
        return post("/api/cutscene/finish", Map.of("cutsceneId", cutscene));
    }

    @Override
    public SessionView battle(BattleAction action) {
        Map<String, Object> body = new HashMap<>(Map.of("kind", action.kind(), "slot", action.slot()));
        if (action.itemId() != null) {
            body.put("itemId", action.itemId());
        }
        return post("/api/battle/action", body);
    }

    @Override
    public SessionView levelUp(Map<Attribute, Integer> raises) {
        return post("/api/lantern/levelup", Map.of("raises", raises));
    }

    @Override
    public SessionView leaveLantern() {
        return post("/api/lantern/leave", null);
    }

    @Override
    public SessionView temper(String weapon) {
        return post("/api/smith/temper", Map.of("itemId", weapon));
    }

    @Override
    public SessionView leaveSmith() {
        return post("/api/smith/leave", null);
    }

    @Override
    public SessionView equip(String weapon) {
        return post("/api/inventory/equip", Map.of("itemId", weapon));
    }

    @Override
    public SessionView grantUpgrade(int upgrade) {
        throw new UnsupportedOperationException("the server grants nothing: play a build that earns its upgrades");
    }

    private static Map<String, Object> at(int x, int y, String idField, String id) {
        return Map.of(idField, id, "x", x, "y", y, "facing", "DOWN");
    }

    private SessionView post(String path, @Nullable Object body) {
        return view(api.post(path, session, body));
    }

    private static SessionView view(Response response) {
        TestApi.expect(200, response);
        return JSON.treeToValue(response.body(), SessionView.class);
    }
}
