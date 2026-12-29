package com.shardbound.view;

import com.shardbound.exception.SmithRefusal;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The smith panel (P-73), shown in SMITH mode: the smith's name, the Shards held and every weapon carried, the
 * equipped one first.
 */
public record SmithView(String name, int shards, int maxUpgrade, List<SmithWeaponView> weapons) {

    public SmithView {
        weapons = List.copyOf(weapons);
    }

    /**
     * A weapon to temper. {@code nextAttack} is its attack rating one level up and {@code cost} that step's
     * price; both are null at the highest level. {@code refusal} says why it cannot be tempered now, or is null.
     */
    public record SmithWeaponView(WeaponView weapon, boolean equipped, @Nullable Integer nextAttack,
                                  @Nullable TemperCostView cost, @Nullable SmithRefusal refusal) { }

    /** The price of a step: Shards, and {@code qty} of a material of which the player has {@code have}. */
    public record TemperCostView(int shards, String materialId, String materialName, int qty, int have) { }
}
