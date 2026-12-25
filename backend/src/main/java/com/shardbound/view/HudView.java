package com.shardbound.view;

import com.shardbound.exception.ItemRefusal;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * HUD and character-sheet numbers: HP, FP, gold, Shards (V2_SPEC §4.3), level,
 * the attack rating with the equipped weapon and defence. weapon is null when
 * nothing is equipped; quickSlots always has the four slots (P-74).
 */
public record HudView(int hp, int maxHp, int fp, int maxFp, int gold, int shards, int level, int attack, int defence,
                      @Nullable WeaponView weapon, List<QuickSlotView> quickSlots) {

    public HudView {
        quickSlots = List.copyOf(quickSlots);
    }

    /**
     * A quick slot (P-74): {@code itemId}, {@code name} and {@code type} are null when it is empty. {@code qty}
     * is what is left (a flask's charges, 0 for a stack that ran out), {@code maxQty} a flask's full charges,
     * {@code usable} whether using it now would work and {@code refusal} why what is left would do nothing, or null.
     */
    public record QuickSlotView(int slot, @Nullable String itemId, @Nullable String name, @Nullable String type,
                                int qty, @Nullable Integer maxQty, boolean usable,
                                @Nullable ItemRefusal refusal) { }
}
