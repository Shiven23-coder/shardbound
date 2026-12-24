package com.shardbound.exception;

/** Why a smith will not temper a weapon (P-73). The smith panel shows it instead of the Temper button. */
public enum SmithRefusal {
    /** No smith panel is open. */
    NOT_IN_SMITH,
    /** The player does not carry that weapon. */
    NOT_OWNED,
    /** The weapon is at the highest level. */
    MAX_LEVEL,
    /** The step costs more Shards than the player holds. */
    NOT_ENOUGH_SHARDS,
    /** The step takes more of its material than the player carries. */
    NOT_ENOUGH_MATERIAL,
    /** Both are short. */
    NOT_ENOUGH_SHARDS_OR_MATERIAL
}
