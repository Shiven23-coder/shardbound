package com.shardbound.engine;

import com.shardbound.battle.BattleEngine;
import com.shardbound.content.GameContent;
import com.shardbound.exception.ActionNotAllowedException;
import com.shardbound.exception.SmithRefusal;
import com.shardbound.exception.SmithRefusedException;
import com.shardbound.item.Item;
import com.shardbound.support.MutableClock;
import com.shardbound.view.ChoiceView;
import com.shardbound.view.SessionView;
import com.shardbound.view.SmithView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Brann tempers weapons (P-73): his lesson, the smith panel, and what he refuses. */
class SmithingTest {

    private static final String SWORD = "rusty_shortsword";
    private static final String GRIT = "cinder_grit";

    private final GameContent content = TestEngines.content();
    private final MutableClock clock = new MutableClock();
    private GameEngine engine;
    private RoutePlayer player;

    @BeforeEach
    void inTheSquareAtDawn() {
        engine = TestEngines.inMemory(clock);
        player = new RoutePlayer(engine, engine.newGame(0, false, 3L), clock);
        player.choose("Help Corvin lash down his wagon");
        player.exit("to_ruins");
        player.interact("crater_crystal");
        player.choose("Take the crystal in your bare hands");
        player.choose("Walk on");
        player.exit("to_lane");
        player.exit("to_square");
        if (player.view().mode() == Mode.DIALOGUE) {
            throw new AssertionError("The square should be free to walk");
        }
    }

    private GameState state() {
        return player.state();
    }

    private void give(String itemId, int qty) {
        Item item = content.items().get(itemId);
        state().inventory().add(item, qty);
    }

    private List<String> choices() {
        return player.view().dialogue().choices().stream().map(ChoiceView::label).toList();
    }

    /** Ember learned without Grit, so the lesson is still to come. */
    private void learnEmber() {
        player.interact("brann");
        assertEquals(List.of("Learn Ember"), choices(), "one way to say it, whatever the bag holds");
        player.choose("Learn Ember");
        assertEquals(Mode.WORLD, state().mode());
    }

    private SessionView openPanel() {
        player.interact("brann");
        return player.choose("Temper a weapon");
    }

    private SmithRefusal refusedTemper(String itemId) {
        int shards = state().stats().shards();
        int grit = state().inventory().count(GRIT);
        SmithRefusal reason = assertThrows(SmithRefusedException.class, () -> engine.temper(state(), itemId)).reason();
        assertEquals(shards, state().stats().shards(), "a refusal spends no Shards");
        assertEquals(grit, state().inventory().count(GRIT), "or Grit");
        return reason;
    }

    @Test
    void theFirstGritEarnsAFreeLessonOnceARun() {
        learnEmber();
        player.interact("brann");
        assertEquals("brann", player.view().dialogue().nodeId(), "no Grit, no lesson");
        player.choose("Leave him");

        give(GRIT, 3);
        int shards = state().stats().shards();
        player.interact("brann");
        assertEquals("brann_lesson", player.view().dialogue().nodeId());
        SessionView v = player.choose("Hand him your weapon");
        assertEquals(1, state().inventory().upgrade(SWORD));
        assertEquals(1, state().inventory().count(GRIT), "the Grit is still spent");
        assertEquals(shards, state().stats().shards(), "but no Shards");
        assertTrue(v.toasts().stream().anyMatch(t -> t.text().equals("Tempered: Rusty Shortsword +1")));
        player.choose("Thank him");

        give(GRIT, 10);
        player.interact("brann");
        assertEquals("brann", player.view().dialogue().nodeId(), "once a run");
    }

    @Test
    void whoBringsGritToTheEmberSceneGetsBothInOneTalk() {
        give(GRIT, 3);
        player.interact("brann");
        assertEquals("brann_ember", player.view().dialogue().nodeId());
        player.choose("Learn Ember");
        assertEquals("brann_lesson", player.view().dialogue().nodeId());
        assertTrue(state().knownSkills().contains("ember"));
    }

    @Test
    void aLessonTurnedDownIsOfferedAgainEveryTimeUntilItIsTaken() {
        learnEmber();
        give(GRIT, 3);
        player.interact("brann");
        player.choose("Not now");
        assertEquals("brann", player.view().dialogue().nodeId(), "his other business stays open");
        player.choose("Leave him");
        assertEquals(0, state().inventory().upgrade(SWORD));
        assertEquals(3, state().inventory().count(GRIT));

        for (int visit = 0; visit < 2; visit++) {
            player.interact("brann");
            assertEquals("brann_lesson_again", player.view().dialogue().nodeId());
            assertTrue(player.view().dialogue().text().contains("Changed your mind about that lesson?"));
            player.choose("Not now");
            player.choose("Leave him");
        }
        player.interact("brann");
        player.choose("Hand him your weapon");
        assertEquals(1, state().inventory().upgrade(SWORD));
        player.choose("Thank him");
        give(GRIT, 10);
        player.interact("brann");
        assertEquals("brann", player.view().dialogue().nodeId(), "used once, never offered again");
    }

    /** Free is for the first step only: a weapon paid to +1 meanwhile is not taken to +2 for nothing. */
    @Test
    void theLessonWaitsWhileTheWeaponInHandIsAlreadyTempered() {
        learnEmber();
        give(GRIT, 3);
        state().inventory().setUpgrade(SWORD, 1);
        player.interact("brann");
        assertEquals("brann", player.view().dialogue().nodeId());
        player.choose("Leave him");
        give("woodcutter_hatchet", 1);
        engine.equip(state(), "woodcutter_hatchet");
        player.interact("brann");
        assertEquals("brann_lesson", player.view().dialogue().nodeId(), "a +0 weapon in hand brings it back");
    }

    @Test
    void emberIsLearnedOnceWithATemperedWeaponToo() {
        give(GRIT, 3);
        state().inventory().setUpgrade(SWORD, 1);
        player.interact("brann");
        assertEquals(List.of("Learn Ember"), choices());
        player.choose("Learn Ember");
        assertEquals(Mode.WORLD, state().mode());
    }

    @Test
    void theLessonAsksForExactlyTheFirstStepsGrit() {
        int needed = content.gear().smith().lessonCost().materialQty();
        assertEquals(GRIT, content.gear().smith().lessonCost().materialId());
        learnEmber();
        give(GRIT, needed - 1);
        player.interact("brann");
        assertEquals("brann", player.view().dialogue().nodeId());
        player.choose("Leave him");
        give(GRIT, 1);
        player.interact("brann");
        assertEquals("brann_lesson", player.view().dialogue().nodeId(), "the dialogue's condition follows balance.json");
    }

    @Test
    void thePanelShowsEachWeaponsNextStepAndTemperingTakesIt() {
        learnEmber();
        give(GRIT, 2);
        give("woodcutter_hatchet", 1);
        state().setFlag("brann_lesson", 1);
        state().stats().addShards(150 - state().stats().shards());

        SessionView v = openPanel();
        assertEquals(Mode.SMITH, v.mode());
        assertNull(v.dialogue());
        assertEquals("Brann the Smith", v.smith().name());
        SmithView.SmithWeaponView first = v.smith().weapons().getFirst();
        assertEquals(SWORD, first.weapon().id(), "the equipped weapon comes first");
        assertTrue(first.equipped());
        assertEquals(20, first.weapon().attack());
        assertEquals(22, first.nextAttack());
        assertEquals(new SmithView.TemperCostView(100, GRIT, "Cinder Grit", 2, 2), first.cost());
        assertNull(first.refusal());

        SessionView after = engine.temper(state(), SWORD);
        assertEquals(Mode.SMITH, after.mode(), "the panel stays open");
        assertEquals(50, after.hud().shards());
        assertEquals(0, state().inventory().count(GRIT));
        assertEquals(1, after.hud().weapon().upgrade());
        assertEquals(22, after.hud().weapon().attack());
        assertEquals(400, after.smith().weapons().getFirst().cost().shards());
        assertEquals(0, after.smith().weapons().get(1).weapon().upgrade(), "the hatchet is as it was");

        assertEquals(Mode.WORLD, engine.leaveSmith(state()).mode());
        assertNull(state().currentNode());
        assertThrows(ActionNotAllowedException.class, () -> engine.leaveSmith(state()));
    }

    @Test
    void everyRefusalNamesItsReasonAndSpendsNothing() {
        learnEmber();
        assertEquals(SmithRefusal.NOT_IN_SMITH, refusedTemper(SWORD));
        state().setFlag("brann_lesson", 1);
        state().stats().takeAllShards();
        give(GRIT, 1);
        openPanel();
        assertEquals(SmithRefusal.NOT_OWNED, refusedTemper("woodcutter_hatchet"));
        assertEquals(SmithRefusal.NOT_OWNED, refusedTemper(GRIT));
        assertEquals(SmithRefusal.NOT_ENOUGH_SHARDS_OR_MATERIAL, refusedTemper(SWORD));
        assertEquals("Not enough Shards or Cinder Grit.",
                assertThrows(SmithRefusedException.class, () -> engine.temper(state(), SWORD)).getMessage());
        give(GRIT, 1);
        assertEquals(SmithRefusal.NOT_ENOUGH_SHARDS, refusedTemper(SWORD));
        state().inventory().remove(GRIT, 1);
        state().stats().addShards(100);
        assertEquals(SmithRefusal.NOT_ENOUGH_MATERIAL, refusedTemper(SWORD));
        assertEquals(SmithRefusal.NOT_ENOUGH_MATERIAL, engine.view(state()).smith().weapons().getFirst().refusal());
        state().inventory().setUpgrade(SWORD, 10);
        assertEquals(SmithRefusal.MAX_LEVEL, refusedTemper(SWORD));
        SmithView.SmithWeaponView full = engine.view(state()).smith().weapons().getFirst();
        assertNull(full.cost());
        assertNull(full.nextAttack());
        assertFalse(full.weapon().upgrade() < 10);
    }

    @Test
    void aSmithsPanelSurvivesARestore() {
        learnEmber();
        openPanel();
        GameSnapshots snapshots = new GameSnapshots(content,
                new BattleEngine(content.battle(), content.items()));
        GameState restored = snapshots.restoreRun(snapshots.run(state()), "s", 1);
        assertEquals(Mode.SMITH, restored.mode());
        assertEquals("Brann the Smith", new ViewBuilder(content).build(restored).smith().name());
    }
}
