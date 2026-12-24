package com.shardbound.item;

/**
 * Something a smith or a Lantern takes (P-73, P-75): it stacks and cannot be
 * used from the bag.
 */
public class Material extends Item {

    public Material(String id, String name, String description, int price) {
        super(id, name, description, price);
    }

    @Override public ItemType type()      { return ItemType.MATERIAL; }
    @Override public boolean isStackable() { return true; }
}
