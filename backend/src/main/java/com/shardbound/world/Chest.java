package com.shardbound.world;

import org.jspecify.annotations.Nullable;

/**
 * A {@code chest} map object (P-65): what it holds, the flag that records it as opened, and the fallback
 * given instead when the player already owns an item that does not stack (Shards of one creep of
 * {@code fallbackLevel}, or {@code fallbackItem} × {@code fallbackQty}). A <em>cache</em> ({@code look: cache},
 * P-75) is a chest without a box: a glint on the ground, never in the way and gone once taken. MapValidator
 * has checked the properties.
 */
public record Chest(String areaId, MapObject object, String item, int qty, String flag,
                    @Nullable Integer fallbackLevel, @Nullable String fallbackItem, int fallbackQty) {

    /** The value of a chest's {@code look} property that makes it a cache. */
    static final String CACHE = "cache";

    public static Chest of(String areaId, MapObject o) {
        if (o.type() != ObjectType.CHEST) {
            throw new IllegalArgumentException(o.name() + " is not a chest");
        }
        String level = o.property("fallbackLevel");
        String fallbackQty = o.property("fallbackQty");
        return new Chest(areaId, o, o.property("item"), Integer.parseInt(o.property("qty")), o.property("flag"),
                level == null ? null : Integer.valueOf(level), o.property("fallbackItem"),
                fallbackQty == null ? 1 : Integer.parseInt(fallbackQty));
    }

    /** True for a chest object that is a cache (P-75). */
    public static boolean isCache(MapObject o) {
        return o.type() == ObjectType.CHEST && CACHE.equals(o.property("look"));
    }

    public String id() {
        return object.name();
    }
}
