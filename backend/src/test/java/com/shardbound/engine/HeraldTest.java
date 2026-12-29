package com.shardbound.engine;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleOutcome;
import com.shardbound.exception.ActionNotAllowedException;
import com.shardbound.support.MutableClock;
import com.shardbound.view.CutsceneView;
import com.shardbound.view.SessionView;
import com.shardbound.world.AreaMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Ashen Herald in play (P-67, P-68): the intro on the first step onto the Rise, a keyed finish into the
 * fight, a death that wakes the player at the Ruins Lantern, a retry without the intro, and a victory that
 * plays the epilogue and leaves Eldmere changed.
 */
class HeraldTest {

    private static final String RISE = "eldmere_ash_rise";
    private static final String HOLDING = "Little lamp-bearer. You carry what was ours.";
    private static final String SOLD = "Little lamp-bearer. You carried what was ours. The stink of it is on you still.";

    private final MutableClock clock = new MutableClock();
    private GameEngine engine;
    private RoutePlayer player;

    @BeforeEach
    void newGame() {
        engine = TestEngines.inMemory(clock);
        player = new RoutePlayer(engine, engine.newGame(0, false, 3L), clock);
    }

    private GameState state() {
        return player.state();
    }

    /** The storm night, the crystal, the square; then Maren (keeping the shard) or Corvin's gold (selling it). */
    private void toTheAshFalls(boolean sell) {
        player.choose("Ignore");
        player.exit("to_ruins");
        player.interact("crater_crystal");
        player.choose("Take the crystal");
        player.choose("Walk on");
        player.exit("to_lane");
        player.exit("to_square");
        if (sell) {
            player.interact("corvin_stall");
            player.choose("Accept the three hundred gold");
            player.choose("Go home and pretend you saw nothing");
        } else {
            player.interact("maren");
            player.choose("Follow her inside");
            player.choose("Promise");
        }
        player.choose("Go to the ruins");
    }

    /** Back to the ruins, the Ruins Lantern kindled and rested at, then up onto the Rise. */
    private void toTheRise(boolean sell) {
        toTheAshFalls(sell);
        player.exit("to_lane");
        player.exit("to_ruins");
        player.interact("ruins_lantern");
        player.choose("Warm your hands");
        player.interact("ruins_lantern");                         // rests: the menu opens
        engine.leaveLantern(state());
        player.exit("arena_way");
        assertEquals(RISE, state().position().areaId());
    }

    /** Walks onto the scorched floor, where the trigger lies across the way. */
    private SessionView stepOnTheTrigger() {
        AreaMap rise = engine.content().world().mapOf(RISE);
        clock.advance(RoutePlayer.WALK);
        return engine.interact(state(), "herald_trigger", rise.centre(10), rise.centre(6), state().position().facing(), List.of());
    }

    private static String firstLine(SessionView v) {
        return v.cutscene().steps().stream().filter(s -> s.kind().equals("SAY")).findFirst().orElseThrow().text();
    }

    @Test
    void theFirstStepOntoTheRisePlaysTheIntroToAPlayerHoldingTheShard() {
        toTheRise(false);
        SessionView intro = stepOnTheTrigger();
        assertEquals(Mode.CUTSCENE, intro.mode());
        CutsceneView cutscene = intro.cutscene();
        assertEquals("herald_intro", cutscene.id());
        assertEquals(HOLDING, firstLine(intro));
        assertTrue(intro.world().bosses().isEmpty(), "the Herald arrives in the intro");
    }

    @Test
    void aPlayerWhoSoldTheShardIsToldSo() {
        toTheRise(true);
        assertEquals(SOLD, firstLine(stepOnTheTrigger()));
    }

    @Test
    void finishingTheIntroStartsTheFightThatCannotBeFled() {
        toTheRise(false);
        stepOnTheTrigger();
        SessionView fight = engine.finishCutscene(state(), "herald_intro");
        assertEquals(Mode.BATTLE, fight.mode());
        assertEquals("Ashen Herald", fight.battle().boss().name());
        assertEquals(1, fight.battle().boss().phase());
        assertEquals(50, fight.battle().boss().phase2Pct());
        assertFalse(fight.battle().menu().canFlee());
        assertEquals(1, state().flag(GameEngine.seenFlag("herald_intro")));
    }

    @Test
    void theHeraldsTelegraphTeachesThatGuardingLeavesItExposed() {
        toTheRise(false);
        stepOnTheTrigger();
        SessionView fight = engine.finishCutscene(state(), "herald_intro");
        while (fight.battle().brace() == null) {
            fight = engine.battleAction(state(), BattleAction.of(BattleAction.Kind.STRIKE));
        }
        assertEquals("Cinderfall next turn — Guard to brace", fight.battle().brace().warning());
        assertEquals("Brace — leaves it exposed", fight.battle().brace().guardDetail());

        SessionView guarded = engine.battleAction(state(), BattleAction.of(BattleAction.Kind.GUARD));
        assertTrue(guarded.battle().text().contains("The Herald staggers — EXPOSED!"), String.valueOf(guarded.battle().text()));
        assertTrue(guarded.battle().enemy().statuses().stream().anyMatch(st -> st.id().equals("EXPOSED")),
                "the boss bar shows the EXPOSED chip");
    }

    @Test
    void onlyTheCutscenePlayingCanBeFinished() {
        toTheRise(false);
        assertThrows(ActionNotAllowedException.class, () -> engine.finishCutscene(state(), "herald_intro"));
        stepOnTheTrigger();
        assertThrows(ActionNotAllowedException.class, () -> engine.finishCutscene(state(), "herald_epilogue"));
    }

    @Test
    void aDeathWakesThePlayerAtTheRuinsLanternAndTheRetrySkipsTheIntro() {
        toTheRise(false);
        stepOnTheTrigger();
        engine.finishCutscene(state(), "herald_intro");
        SessionView lost = null;
        while (state().mode() == Mode.BATTLE) {
            lost = engine.battleAction(state(), BattleAction.of(BattleAction.Kind.GUARD));
        }
        assertEquals("LOST", lost.battle().outcome());
        assertEquals("ruins", state().lastLantern());
        assertEquals("eldmere_old_ruins", state().position().areaId(), "woken at the Ruins Lantern");
        assertEquals(Map.of("ashen_herald", 1), state().playtest().bossAttemptsView());
        assertEquals(Map.of("ashen_herald", 0), state().bestiaryView(), "met, not defeated");
        assertEquals(Map.of(), state().playtest().creepDeathsView(), "a boss is no creep");

        player.exit("arena_way");
        SessionView retry = stepOnTheTrigger();
        assertEquals(Mode.BATTLE, retry.mode(), "no intro the second time: straight to the fight and its banner");
        assertNull(retry.cutscene());
        assertEquals(1, retry.world().bosses().size(), "the Herald waits on the rise");
    }

    @Test
    void victoryPlaysTheEpilogueThenEldmereIsChanged() {
        toTheRise(false);
        stepOnTheTrigger();
        engine.finishCutscene(state(), "herald_intro");
        state().battle().enemy().restore(1, false, List.of());
        SessionView won = engine.battleAction(state(), BattleAction.of(BattleAction.Kind.STRIKE));
        assertEquals(BattleOutcome.WON.name(), won.battle().outcome());
        assertEquals(Mode.CUTSCENE, won.mode());
        assertEquals("herald_epilogue", won.cutscene().id());
        assertEquals(1, state().flag("herald_defeated"));
        assertEquals(Map.of("ashen_herald", 1), state().playtest().bossAttemptsView());
        assertEquals(Map.of("ashen_herald", 1), state().bestiaryView());
        assertTrue(state().inventory().has("iron_longsword"));

        SessionView after = engine.finishCutscene(state(), "herald_epilogue");
        assertEquals(Mode.WORLD, after.mode());
        assertEquals("ash_lifted", after.world().lightState());
        assertTrue(after.world().bosses().isEmpty(), "the Rise is quiet");
        assertTrue(after.world().hiddenObjects().contains("herald_trigger"));
        assertEquals("The road west is drying. Rest, and make ready.", after.objective());
    }

    /** Wins the fight (the Herald brought to 1 HP first) and sits through the epilogue: free roam on the Rise. */
    private void beatTheHeraldAndSeeTheEpilogue() {
        toTheRise(false);
        stepOnTheTrigger();
        engine.finishCutscene(state(), "herald_intro");
        state().battle().enemy().restore(1, false, List.of());
        engine.battleAction(state(), BattleAction.of(BattleAction.Kind.STRIKE));
        engine.finishCutscene(state(), "herald_epilogue");
    }

    @Test
    void afterTheHeraldOsricMarenAndBrannSpeakOfIt() {
        beatTheHeraldAndSeeTheEpilogue();
        player.exit("to_ruins");
        player.exit("to_lane");
        SessionView osric = player.interact("osric");
        assertTrue(osric.dialogue().text().startsWith("\"So the light held,\" Osric says. \"All my life I waited to see it hold.\""),
                osric.dialogue().text());
        player.choose("I should go.");
        player.choose("Leave");
        SessionView again = player.interact("osric");
        assertFalse(again.dialogue().nodeId().equals("osric_after_herald"), "said once, then the usual talk");
        player.choose(again.dialogue().choices().getLast().label());

        player.exit("to_square");
        assertTrue(player.interact("maren").dialogue().text().contains("But tonight Eldmere sleeps."));
        player.choose("Leave her be");
        assertTrue(player.interact("brann").dialogue().text().contains("That blade's mine: off my own rack"));
    }

    @Test
    void theFloodHasDroppedButTheWestRoadStopsAtTheFarBank() {
        SessionView before = new RoutePlayer(engine, engine.newGame(0, false, 5L), clock).choose("Ignore");
        assertTrue(before.world().hiddenObjects().contains("road_stop"));

        beatTheHeraldAndSeeTheEpilogue();
        player.exit("to_ruins");
        SessionView lane = player.exit("to_lane");
        assertTrue(lane.world().hiddenObjects().contains("flooded_road"), "the flood is down");
        assertFalse(lane.world().hiddenObjects().contains("road_stop"));
        assertEquals("The far bank is still sodden; tomorrow, perhaps.", player.interact("road_stop").dialogue().text());
    }

    @Test
    void aRunStoredMidCutsceneResumesIntoTheSameCutscene() {
        toTheRise(false);
        stepOnTheTrigger();
        GameSnapshots snapshots = new GameSnapshots(engine.content(), new com.shardbound.battle.BattleEngine(
                engine.content().battle(), engine.content().items()));
        GameState resumed = snapshots.restoreRun(snapshots.run(state()), state().sessionId(), state().playerId());
        assertEquals(Mode.CUTSCENE, resumed.mode());
        assertEquals("herald_intro", resumed.cutscene());
    }
}
