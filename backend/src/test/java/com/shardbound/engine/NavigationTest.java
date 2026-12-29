package com.shardbound.engine;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleEngine;
import com.shardbound.exception.SaveIncompatibleException;
import com.shardbound.exception.WorldEventRejectedException;
import com.shardbound.save.SaveCodec;
import com.shardbound.save.SaveFormat;
import com.shardbound.save.SaveSnapshot;
import com.shardbound.support.MutableClock;
import com.shardbound.support.QuickRoute;
import com.shardbound.web.Requests;
import com.shardbound.world.AreaMap;
import com.shardbound.world.Cell;
import com.shardbound.world.CollisionGrid;
import com.shardbound.world.Facing;
import com.shardbound.world.MapObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a run remembers for the map, the bestiary and the playtest (P-87): ground walked, foes met, fights lost. */
class NavigationTest {

    private static final String LANE = "eldmere_cottage_lane";
    private static final String RUINS = "eldmere_old_ruins";
    private static final String RAT = "meadow_creep_a";
    /** On the lane, eight tiles or so from home (7, 10). */
    private static final Cell NEAR_HOME = new Cell(3, 2);

    private final MutableClock clock = new MutableClock();
    private GameEngine engine;
    private GameState state;
    private RoutePlayer player;

    @BeforeEach
    void inTheLane() {
        engine = TestEngines.inMemory(clock);
        state = engine.newGame(0, false, 1L);
        player = new RoutePlayer(engine, state, clock);
        player.choose("Ignore");
    }

    private AreaMap map(String areaId) {
        return engine.content().world().mapOf(areaId);
    }

    private int cellTiles() {
        return engine.content().worldRules().cellTiles();
    }

    private Cell cellOf(MapObject o) {
        return Cell.ofTile(o.x(), o.y(), cellTiles());
    }

    private void exitToRuins(List<Cell> walked) {
        MapObject exit = map(LANE).object("to_ruins").orElseThrow();
        engine.exit(state, "to_ruins", map(LANE).centre(exit.x()), map(LANE).centre(exit.y()), Facing.UP, walked);
    }

    // ---------------------------------------------------------------- the ground walked

    @Test
    void aNewGameKnowsTheGroundItStartsOnAndNoOtherArea() {
        assertTrue(state.explored().isExplored(LANE, cellOf(map(LANE).spawn("home").orElseThrow())));
        assertFalse(state.explored().isExplored(LANE, NEAR_HOME));
        assertFalse(state.explored().isDiscovered(RUINS));
    }

    @Test
    void anEventRevealsTheCellsWalkedTheSpotItHappenedOnAndTheArrival() {
        clock.advance(Duration.ofMinutes(1));
        exitToRuins(List.of(NEAR_HOME));
        assertTrue(state.explored().isExplored(LANE, NEAR_HOME));
        assertTrue(state.explored().isExplored(LANE, cellOf(map(LANE).object("to_ruins").orElseThrow())));
        assertTrue(state.explored().isExplored(RUINS, cellOf(map(RUINS).spawn("from_lane").orElseThrow())));
    }

    @Test
    void cellsTooFarForTheTimeAreDroppedAndTheEventStands() {
        // The clearing in the far south-east, 28 steps from home.
        Cell far = cellOf(map(LANE).object("clearing_chest").orElseThrow());
        clock.advance(Duration.ofMillis(2_400));                        // enough for the 22 steps to the exit
        exitToRuins(List.of(NEAR_HOME, far));
        assertEquals(RUINS, state.position().areaId());
        assertTrue(state.explored().isExplored(LANE, NEAR_HOME));
        assertFalse(state.explored().isExplored(LANE, far));
    }

    @Test
    void cellsNobodyCanStandInAreDroppedHoweverLongItTook() {
        clock.advance(Duration.ofHours(1));
        Cell forest = new Cell(7, 0);                                // the north-east woods
        exitToRuins(List.of(forest, new Cell(-1, 2), new Cell(500, 500)));
        assertEquals(RUINS, state.position().areaId());
        assertFalse(state.explored().isExplored(LANE, forest));
        assertTrue(state.explored().rowsView().get(LANE).size() <= map(LANE).height() / cellTiles() + 1, "nothing past the map");
    }

    @Test
    void aRejectedEventRevealsNothing() {
        Map<String, List<String>> before = state.explored().rowsView();
        clock.advance(Duration.ofMinutes(1));
        assertThrows(WorldEventRejectedException.class,
                () -> engine.exit(state, "to_ruins", state.position().x(), state.position().y(), Facing.UP, List.of(NEAR_HOME)));
        assertEquals(before, state.explored().rowsView());
    }

    /** The map must not give the secret away (P-65): only a player who goes through the hidden gap sees the clearing. */
    @Test
    void walkingEverywhereElseInTheLaneNeverRevealsTheClearing() {
        AreaMap lane = map(LANE);
        MapObject home = lane.spawn("home").orElseThrow();
        MapObject gap = lane.object("hidden_gap").orElseThrow();
        CollisionGrid withoutTheGap = lane.collisionWith(o -> false).blocking(List.of(gap));
        BitSet tiles = withoutTheGap.reachableFrom(home.x(), home.y());
        assertTrue(tiles.cardinality() > 100, "most of the lane: " + tiles.cardinality());
        Cell clearing = cellOf(lane.object("clearing_chest").orElseThrow());
        assertTrue(tiles.stream().mapToObj(t -> Cell.ofTile(t % lane.width(), t / lane.width(), cellTiles()))
                .noneMatch(clearing::equals));
    }

    @Test
    void everyAreasCellsFitInOneRequest() {
        engine.content().world().maps().forEach((areaId, map) -> {
            Cell last = Cell.ofTile(map.width() - 1, map.height() - 1, cellTiles());
            assertTrue((last.x() + 1) * (last.y() + 1) <= Requests.MAX_WALKED, areaId);
        });
    }

    // ---------------------------------------------------------------- the foes met

    private void fightTheRat() {
        AreaMap lane = map(LANE);
        MapObject rat = lane.object(RAT).orElseThrow();
        clock.advance(RoutePlayer.WALK);
        engine.encounter(state, RAT, lane.centre(rat.x()), lane.centre(rat.y() - 1), Facing.DOWN, List.of());
        assertEquals(Map.of(), state.bestiaryView(), "met once the battle is over");
    }

    private void play(BattleAction.Kind kind) {
        while (state.mode() == Mode.BATTLE) {
            engine.battleAction(state, BattleAction.of(kind));
        }
    }

    @Test
    void aWonBattleIsAKillAndTheNextOneCountsOn() {
        fightTheRat();
        play(BattleAction.Kind.STRIKE);
        assertEquals(Map.of("storm_rat", 1), state.bestiaryView());
        assertEquals(Map.of(), state.playtest().creepDeathsView(), "a win is no death");
        state.recordFoe("storm_rat", 1);
        assertEquals(Map.of("storm_rat", 2), state.bestiaryView());
    }

    @Test
    void aLostBattleMeetsTheFoeWithoutAKill() {
        fightTheRat();
        state.stats().damage(state.stats().hp() - 1);
        play(BattleAction.Kind.GUARD);
        assertEquals(Map.of("storm_rat", 0), state.bestiaryView());
        assertEquals(Map.of("storm_rat", 1), state.playtest().creepDeathsView());
        assertEquals(Map.of(), state.playtest().bossAttemptsView());
    }

    @Test
    void aFightInADialogueCountsToo() {
        GameState fresh = engine.newGame(0, false, 2L);
        new RoutePlayer(engine, fresh, clock).play(QuickRoute.STEPS);
        assertTrue(fresh.bestiaryView().containsKey("hired_blade"), fresh.bestiaryView().toString());
    }

    // ---------------------------------------------------------------- saves

    private GameSnapshots snapshots() {
        return new GameSnapshots(engine.content(), new BattleEngine(engine.content().battle(), engine.content().items()));
    }

    /** The state after a save is written as JSON, changed by {@code edit}, and read back. */
    private GameState reloaded(Consumer<ObjectNode> edit) {
        JsonMapper mapper = JsonMapper.builder().build();
        ObjectNode document = (ObjectNode) mapper.readTree(SaveCodec.standard().writeSave(snapshots().save(state)));
        edit.accept(document);
        SaveSnapshot read = SaveCodec.standard().readSave(mapper.writeValueAsString(document), SaveFormat.CURRENT_VERSION);
        return snapshots().restoreSave(read, "session", 7);
    }

    @Test
    void theMapAndTheFoesAreSaved() {
        clock.advance(Duration.ofMinutes(1));
        exitToRuins(List.of(NEAR_HOME));
        state.recordFoe("storm_rat", 2);
        state.playtest().bossFought("ashen_herald");
        state.playtest().killedBy("storm_rat");
        GameState loaded = reloaded(document -> { });
        assertEquals(state.explored().rowsView(), loaded.explored().rowsView());
        assertEquals(Map.of("storm_rat", 2), loaded.bestiaryView());
        assertEquals(Map.of("ashen_herald", 1), loaded.playtest().bossAttemptsView());
        assertEquals(Map.of("storm_rat", 1), loaded.playtest().creepDeathsView());
    }

    @Test
    void aMapThatShrankOrIsGoneNeverRefusesTheSave() {
        GameState loaded = reloaded(document -> {
            ObjectNode explored = (ObjectNode) document.get("explored");
            explored.putArray(LANE).add("#".repeat(40)).add("..#");
            explored.putArray("atlantis").add("#");
        });
        assertEquals(Map.of(LANE, List.of("#".repeat(map(LANE).width() / cellTiles()), "..#")), loaded.explored().rowsView());
    }

    @Test
    void aFoeTheGameNoLongerHasRefusesTheSaveLikeAnyOtherId() {
        assertThrows(SaveIncompatibleException.class,
                () -> reloaded(document -> ((ObjectNode) document.get("bestiary")).put("grue", 1)));
    }
}
