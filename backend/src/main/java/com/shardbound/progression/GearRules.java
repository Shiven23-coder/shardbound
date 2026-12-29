package com.shardbound.progression;

/** The balance.json rules for gear: what tempering costs (P-73) and how the flask grows (P-75). */
public record GearRules(SmithRules smith, FlaskRules flask) { }
