package com.shardbound.rules;

import com.shardbound.engine.GameState;
import com.shardbound.event.EventBus;
import com.shardbound.item.Weapon;
import com.shardbound.progression.SmithRules;

/**
 * A smith's lesson (P-73): tempers the equipped weapon from +0 to +1 for the lesson's price. The dialogue's
 * conditions check the price; without it, a +0 weapon or a weapon at all, nothing happens and nothing is spent.
 */
public record TemperLessonEffect(SmithRules smith) implements Effect {

    @Override
    public void apply(GameState state, EventBus bus) {
        Weapon weapon = state.inventory().equippedWeapon();
        if (weapon != null && state.inventory().equippedUpgrade() == 0
                && Tempering.unpaid(state, smith.lessonCost()) == null) {
            Tempering.apply(state, bus, weapon, smith.lessonCost());
        }
    }
}
