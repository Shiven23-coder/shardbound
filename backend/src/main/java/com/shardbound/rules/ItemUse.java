package com.shardbound.rules;

import com.shardbound.engine.GameState;
import com.shardbound.exception.ItemRefusal;
import com.shardbound.item.Consumable;
import com.shardbound.item.Flask;
import com.shardbound.item.Item;
import org.jspecify.annotations.Nullable;

/** Whether an item would do anything now (P-74), shared by the views and by the use itself, in the world and in battle. */
public final class ItemUse {

    private ItemUse() {
    }

    /** Why using this item now would be a waste, or null when it would help. Says nothing about how many are left. */
    public static @Nullable ItemRefusal refusal(GameState state, Item item) {
        return switch (item) {
            case Flask ignored -> refusal(state, true, false);
            case Consumable consumable -> refusal(state, consumable.heal() > 0, consumable.fp() > 0);
            default -> null;
        };
    }

    private static @Nullable ItemRefusal refusal(GameState state, boolean heals, boolean restoresFp) {
        boolean hpFull = state.stats().hp() >= state.stats().maxHp();
        boolean fpFull = state.stats().fp() >= state.stats().maxFp();
        if (heals && !hpFull || restoresFp && !fpFull) {
            return null;
        }
        if (heals) {
            return ItemRefusal.FULL_HP;
        }
        return restoresFp ? ItemRefusal.FULL_FP : null;
    }
}
