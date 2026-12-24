package com.shardbound.save;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Save format 4 → 5 (P-73, P-74). */
class GearTwoUpgradeTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    private ObjectNode upgrade(String inventory) {
        ObjectNode document = (ObjectNode) mapper.readTree("{\"inventory\": " + inventory + "}");
        return new GearTwoUpgrade().apply(document);
    }

    @Test
    void everyWeaponStartsAtPlusZeroAndTheDraughtGetsTheFirstSlot() {
        ObjectNode after = upgrade("[{\"itemId\": \"energy_tonic\", \"qty\": 2}, {\"itemId\": \"lantern_draught\", \"qty\": 1}]");
        assertEquals("{}", after.get("weaponUpgrades").toString());
        assertEquals("[\"lantern_draught\",null,null,null]", after.get("quickSlots").toString());
    }

    @Test
    void withoutADraughtEverySlotIsEmpty() {
        assertEquals("[null,null,null,null]", upgrade("[]").get("quickSlots").toString());
    }
}
