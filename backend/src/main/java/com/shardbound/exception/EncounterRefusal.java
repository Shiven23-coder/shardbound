package com.shardbound.exception;

/**
 * Why the server refused an encounter (§4.2, P-71). The client asks again for
 * that creep only once the reason no longer applies: after {@code retryAfterMs}
 * for a wary creep, otherwise once the player has left its aggro radius and
 * come back.
 */
public enum EncounterRefusal {
    /** The game is not in WORLD mode: a battle, dialogue or cutscene is on. */
    NOT_IN_WORLD,
    /** The creep is not within its aggro radius of that tile, or another creep attacks there first. */
    OUT_OF_RANGE,
    /** The creep is down. */
    CREEP_DEFEATED,
    /** The player fled from it a moment ago; it attacks again after {@code retryAfterMs}. */
    CREEP_WARY
}
