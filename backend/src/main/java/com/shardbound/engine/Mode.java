package com.shardbound.engine;

/**
 * What the player is doing right now; decides which requests are allowed. LANTERN: the Lantern menu is open
 * (P-61). SMITH: a smith's panel is open (P-73). CUTSCENE: a cutscene is playing until the client finishes or
 * skips it (P-68).
 */
public enum Mode {
    WORLD, DIALOGUE, BATTLE, LANTERN, SMITH, CUTSCENE, ENDED;

    /** True where the player may change gear and use items outside a battle. */
    public boolean allowsBag() {
        return this == WORLD || this == DIALOGUE || this == LANTERN || this == SMITH;
    }
}
