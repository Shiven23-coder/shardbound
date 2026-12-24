package com.shardbound.engine;

import com.shardbound.battle.BattleEngine;
import com.shardbound.exception.ActionNotAllowedException;
import com.shardbound.exception.ItemRefusal;
import com.shardbound.item.Item;
import com.shardbound.support.MutableClock;
import com.shardbound.view.BattleView;
import com.shardbound.view.HudView;
import com.shardbound.view.SessionView;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The four quick slots (P-74): what they take, and what the HUD and the battle bag show of them. */
class QuickSlotsTest {

    private static final String DRAUGHT = "lantern_draught";
    private static final String TONIC = "energy_tonic";

    private static final BattleEngine BATTLES =
            new BattleEngine(TestEngines.content().battle(), TestEngines.content().items());

    private final MutableClock clock = new MutableClock();
    private GameEngine engine;
    private GameState state;

    @BeforeEach
    void newGameWithATonic() {
        engine = TestEngines.inMemory(clock);
        state = engine.newGame(0, false, 3L);
        give(TONIC, 1);
    }

    private void give(String itemId, int qty) {
        Item item = TestEngines.content().items().get(itemId);
        state.inventory().remove(itemId, state.inventory().count(itemId));
        state.inventory().add(item, qty);
    }

    private SessionView bind(@Nullable String... slots) {
        return engine.setQuickSlots(state, Arrays.asList(slots));
    }

    @Test
    void aNewGameHasTheDraughtInTheFirstSlot() {
        List<HudView.QuickSlotView> slots = engine.view(state).hud().quickSlots();
        assertEquals(4, slots.size());
        HudView.QuickSlotView first = slots.getFirst();
        assertEquals(DRAUGHT, first.itemId());
        assertEquals("FLASK", first.type());
        assertEquals(3, first.qty());
        assertEquals(3, first.maxQty());
        assertFalse(first.usable(), "nothing to heal yet");
        assertEquals(ItemRefusal.FULL_HP, first.refusal());
        assertNull(slots.get(1).itemId());
        assertFalse(slots.get(1).usable());
        assertNull(slots.get(1).refusal());

        state.stats().damage(1);
        first = engine.view(state).hud().quickSlots().getFirst();
        assertTrue(first.usable());
        assertNull(first.refusal());
    }

    @Test
    void aSlotTakesFlasksAndConsumablesYouCarryOnce() {
        bind(DRAUGHT, null, TONIC, null);
        assertEquals(Arrays.asList(DRAUGHT, null, TONIC, null), state.quickSlots());

        give("cinder_grit", 3);
        assertThrows(ActionNotAllowedException.class, () -> bind("rusty_shortsword", null, null, null));
        assertThrows(ActionNotAllowedException.class, () -> bind("cinder_grit", null, null, null));
        assertThrows(ActionNotAllowedException.class, () -> bind("no_such_item", null, null, null));
        assertThrows(ActionNotAllowedException.class, () -> bind(TONIC, TONIC, null, null));
        assertThrows(ActionNotAllowedException.class, () -> bind(DRAUGHT));
        assertEquals(Arrays.asList(DRAUGHT, null, TONIC, null), state.quickSlots(), "a refusal changes nothing");
    }

    @Test
    void anEmptyStackKeepsItsSlotAndComesBack() {
        bind(DRAUGHT, TONIC, null, null);
        state.inventory().remove(TONIC, 1);
        HudView.QuickSlotView empty = engine.view(state).hud().quickSlots().get(1);
        assertEquals("Azure Tonic", empty.name());
        assertEquals(0, empty.qty());
        assertFalse(empty.usable());

        bind(TONIC, DRAUGHT, null, null);
        assertEquals(TONIC, state.quickSlots().getFirst(), "a bound item may move although its stack ran out");
        give(TONIC, 2);
        assertEquals(2, engine.view(state).hud().quickSlots().getFirst().qty());
    }

    @Test
    void theBattleBagListsTheQuickSlotsFirstInSlotOrder() {
        state.inventory().add(TestEngines.content().items().get("cinder_grit"), 1);
        bind(TONIC, null, DRAUGHT, null);
        TestBattles.begin(state, BATTLES.start(state, TestEngines.content().battle().creeps().get("mire_slime"), 1, null, null, true));
        SessionView v = engine.view(state);
        assertEquals(List.of(TONIC, DRAUGHT), v.battle().menu().bag().stream().map(BattleView.BagItemView::id).toList(),
                "materials are never usable, so they are not listed");
        assertTrue(IntStream.range(0, 4).noneMatch(i -> v.hud().quickSlots().get(i).usable()),
                "in battle an item is used from the BAG page");
        assertThrows(ActionNotAllowedException.class, () -> bind(DRAUGHT, null, null, null));
    }

    @Test
    void savingKeepsUpgradesAndQuickSlots() {
        bind(null, TONIC, null, DRAUGHT);
        state.inventory().setUpgrade("rusty_shortsword", 2);
        GameSnapshots snapshots = new GameSnapshots(TestEngines.content(), BATTLES);
        GameState loaded = snapshots.restoreSave(snapshots.save(state), "s", 1);
        assertEquals(Arrays.asList(null, TONIC, null, DRAUGHT), loaded.quickSlots());
        assertEquals(2, loaded.inventory().equippedUpgrade());
    }
}
