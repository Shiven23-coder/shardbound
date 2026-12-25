package com.shardbound.engine;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleEngine;
import com.shardbound.exception.ItemRefusal;
import com.shardbound.exception.ItemRefusedException;
import com.shardbound.item.Consumable;
import com.shardbound.rules.ItemUse;
import com.shardbound.support.MutableClock;
import com.shardbound.view.BattleView;
import com.shardbound.view.SessionView;
import com.shardbound.view.SessionView.ItemView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An item that would do nothing is refused with its reason and spends nothing, in the world and in battle (P-74). */
class ItemUseTest {

    private static final String DRAUGHT = "lantern_draught";
    private static final String TONIC = "energy_tonic";

    private static final BattleEngine BATTLES =
            new BattleEngine(TestEngines.content().battle(), TestEngines.content().items());

    private GameEngine engine;
    private GameState state;

    @BeforeEach
    void newGameWithATonicAtFullHealth() {
        engine = TestEngines.inMemory(new MutableClock());
        state = engine.newGame(0, false, 3L);
        state.inventory().add(TestEngines.content().items().get(TONIC), 1);
    }

    private void beginBattle() {
        TestBattles.begin(state, BATTLES.start(state, TestEngines.content().battle().creeps().get("mire_slime"), 1, null, null, true));
    }

    private ItemView bagItem(String itemId) {
        return engine.view(state).inventory().items().stream().filter(i -> i.id().equals(itemId)).findFirst().orElseThrow();
    }

    private void assertRefused(ItemRefusal reason, String message, Runnable use) {
        ItemRefusedException refused = assertThrows(ItemRefusedException.class, use::run);
        assertEquals(reason, refused.reason());
        assertEquals(message, refused.getMessage());
        assertEquals(3, state.flaskCharges(DRAUGHT), "no charge drunk");
        assertEquals(1, state.inventory().count(TONIC), "no tonic spent");
    }

    @Test
    void atFullHealthOrFpNothingIsSpentInTheWorld() {
        assertRefused(ItemRefusal.FULL_HP, "You're already at full health.", () -> engine.use(state, DRAUGHT));
        assertRefused(ItemRefusal.FULL_FP, "You're already at full FP.", () -> engine.use(state, TONIC));
        assertEquals(ItemRefusal.FULL_HP, bagItem(DRAUGHT).refusal());
        assertFalse(bagItem(DRAUGHT).usable());
        assertEquals(ItemRefusal.FULL_FP, bagItem(TONIC).refusal());

        state.stats().spendFp(1);
        assertTrue(bagItem(TONIC).usable());
        assertRefused(ItemRefusal.FULL_HP, "You're already at full health.", () -> engine.use(state, DRAUGHT));
        engine.use(state, TONIC);
        assertEquals(0, state.inventory().count(TONIC));
    }

    @Test
    void aRefusedItemDoesNotTakeTheTurnInBattle() {
        beginBattle();
        int round = state.battle().round();
        int enemyHp = state.battle().enemy().hp();
        assertRefused(ItemRefusal.FULL_HP, "You're already at full health.",
                () -> engine.battleAction(state, new BattleAction(BattleAction.Kind.ITEM, 0, DRAUGHT)));
        assertRefused(ItemRefusal.FULL_FP, "You're already at full FP.",
                () -> engine.battleAction(state, new BattleAction(BattleAction.Kind.ITEM, 0, TONIC)));
        assertEquals(round, state.battle().round());
        assertEquals(enemyHp, state.battle().enemy().hp());
        assertEquals(state.stats().maxHp(), state.stats().hp(), "the enemy did not act either");

        SessionView v = engine.view(state);
        assertEquals(List.of(ItemRefusal.FULL_HP, ItemRefusal.FULL_FP),
                v.battle().menu().bag().stream().map(BattleView.BagItemView::refusal).toList());
        state.stats().damage(30);
        assertNull(engine.view(state).battle().menu().bag().getFirst().refusal());
    }

    @Test
    void anEmptyFlaskIsEmptyRatherThanUnneeded() {
        state.setFlaskCharges(DRAUGHT, 0);
        assertNull(bagItem(DRAUGHT).refusal());
        assertFalse(bagItem(DRAUGHT).usable());
    }

    @Test
    void anItemThatDoesBothHelpsWhileEitherIsShort() {
        Consumable both = new Consumable("both", "Both", "", 0, 10, 10);
        assertEquals(ItemRefusal.FULL_HP, ItemUse.refusal(state, both));
        state.stats().spendFp(1);
        assertNull(ItemUse.refusal(state, both));
        state.stats().restoreAll();
        state.stats().damage(1);
        assertNull(ItemUse.refusal(state, both));
    }
}
