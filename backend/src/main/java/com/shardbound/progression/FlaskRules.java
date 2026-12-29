package com.shardbound.progression;

/**
 * How the Lantern Draught grows, from balance.json {@code flask} (P-75): each
 * {@code seedItem} planted at a rest adds a charge, up to {@code maxCharges}.
 */
public record FlaskRules(String seedItem, int maxCharges) { }
