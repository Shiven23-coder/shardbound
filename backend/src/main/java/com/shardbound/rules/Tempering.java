package com.shardbound.rules;

import com.shardbound.engine.GameState;
import com.shardbound.event.EventBus;
import com.shardbound.event.EventType;
import com.shardbound.event.GameEvent;
import com.shardbound.exception.SmithRefusal;
import com.shardbound.item.Weapon;
import com.shardbound.progression.SmithRules;
import org.jspecify.annotations.Nullable;

/** One tempering step (P-73), shared by the smith panel and Brann's lesson. */
public final class Tempering {

    private Tempering() {
    }

    /** Why this weapon cannot take its next step now, or null when it can. */
    public static @Nullable SmithRefusal refusal(GameState state, Weapon weapon, SmithRules smith) {
        int upgrade = state.inventory().upgrade(weapon.id());
        return upgrade >= smith.maxUpgrade() ? SmithRefusal.MAX_LEVEL : unpaid(state, smith.cost(upgrade));
    }

    /** What the player lacks of this cost, or null when they can pay it. */
    public static @Nullable SmithRefusal unpaid(GameState state, SmithRules.Cost cost) {
        boolean shardsShort = state.stats().shards() < cost.shards();
        boolean materialShort = state.inventory().count(cost.materialId()) < cost.materialQty();
        if (shardsShort && materialShort) {
            return SmithRefusal.NOT_ENOUGH_SHARDS_OR_MATERIAL;
        }
        if (shardsShort) {
            return SmithRefusal.NOT_ENOUGH_SHARDS;
        }
        return materialShort ? SmithRefusal.NOT_ENOUGH_MATERIAL : null;
    }

    /** Pays the cost and raises the weapon one step. The caller has checked {@link #unpaid}. */
    public static void apply(GameState state, EventBus bus, Weapon weapon, SmithRules.Cost cost) {
        int next = state.inventory().upgrade(weapon.id()) + 1;
        state.stats().addShards(-cost.shards());
        state.inventory().remove(cost.materialId(), cost.materialQty());
        state.inventory().setUpgrade(weapon.id(), next);
        bus.publish(GameEvent.of(EventType.WEAPON_TEMPERED, "Tempered: " + weapon.name() + " +" + next,
                "itemId", weapon.id()));
    }
}
