package com.shardbound.save;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Format 4 → 5 (V6b, P-73, P-74): every weapon is +0, and quick slot 1 holds
 * the Lantern Draught if the player carries it.
 *
 * <p>The values are frozen V6b knowledge: they never change with later content.
 */
final class GearTwoUpgrade implements SaveUpgrade {

    private static final String FLASK = "lantern_draught";
    private static final int QUICK_SLOTS = 4;

    @Override
    public int fromVersion() {
        return 4;
    }

    @Override
    public ObjectNode apply(ObjectNode document) {
        document.putObject("weaponUpgrades");
        boolean carriesFlask = false;
        for (JsonNode entry : document.path("inventory")) {
            carriesFlask |= FLASK.equals(entry.path("itemId").asString());
        }
        ArrayNode slots = document.putArray("quickSlots");
        for (int slot = 0; slot < QUICK_SLOTS; slot++) {
            if (slot == 0 && carriesFlask) {
                slots.add(FLASK);
            } else {
                slots.addNull();
            }
        }
        return document;
    }
}
