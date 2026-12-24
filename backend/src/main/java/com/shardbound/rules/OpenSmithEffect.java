package com.shardbound.rules;

import com.shardbound.engine.GameState;
import com.shardbound.event.EventBus;

/** Opens the smith panel of the NPC who is speaking (P-73); only on a choice that ends the dialogue. */
public record OpenSmithEffect() implements Effect {

    @Override
    public void apply(GameState state, EventBus bus) {
        state.openSmith();
    }
}
