package com.shardbound.exception;

/** Why a carried item would do nothing if used now (P-74). The Bag, the quick slots and the BAG page show it. */
public enum ItemRefusal {
    /** It heals, and HP is full. */
    FULL_HP,
    /** It restores FP, and FP is full. */
    FULL_FP
}
