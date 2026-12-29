package com.shardbound.balance;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleEngine;
import com.shardbound.battle.BattleOutcome;
import com.shardbound.battle.BattleState;
import com.shardbound.battle.CreepTemplate;
import com.shardbound.content.GameContent;
import com.shardbound.engine.GameState;
import com.shardbound.engine.TestBattles;
import com.shardbound.engine.TestEngines;
import com.shardbound.engine.TestStates;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where Eldmere's Cinder Grit comes from (P-73): drop rates over many seeded kills. */
class MaterialDropsTest {

    private static final int KILLS = 10_000;
    private static final String GRIT = "cinder_grit";

    private final GameContent content = TestEngines.content();
    private final BattleEngine engine = new BattleEngine(content.battle(), content.items());

    /** Kills {@code kills} creeps, each brought to 1 HP first; returns the Grit they dropped. */
    private int gritFrom(String creep, long seed, int kills) {
        GameState s = TestStates.fresh(seed, false);
        s.inventory().add(content.items().get("rusty_shortsword"), 1);
        s.inventory().equip("rusty_shortsword");
        CreepTemplate template = content.battle().creeps().get(creep);
        for (int i = 0; i < kills; i++) {
            s.stats().restoreAll();
            BattleState battle = engine.start(s, template, 1, "area/" + creep, null, true);
            TestBattles.begin(s, battle);
            battle.enemy().restore(1, false, List.of());
            while (battle.outcome() == BattleOutcome.ONGOING) {
                engine.act(s, BattleAction.of(BattleAction.Kind.STRIKE));
            }
        }
        return s.inventory().count(GRIT);
    }

    @ParameterizedTest
    @CsvSource({"storm_rat, 40", "ash_wisp, 40", "mire_slime, 15", "furrow_mole, 15", "hedge_adder, 15",
            "barrow_skull, 15", "hired_blade, 0"})
    void aCreepDropsGritAsOftenAsItsTableSays(String creep, int pct) {
        assertEquals(pct, 100.0 * gritFrom(creep, 11L, KILLS) / KILLS, 1.5, creep);
    }

    @Test
    void theSameSeedDropsTheSame() {
        assertEquals(gritFrom("storm_rat", 5L, 200), gritFrom("storm_rat", 5L, 200));
        assertTrue(gritFrom("storm_rat", 5L, 200) > 0);
    }
}
