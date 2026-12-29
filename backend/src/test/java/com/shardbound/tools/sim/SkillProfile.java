package com.shardbound.tools.sim;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** How a player errs, in percent (P-78): the meaning of each rate is in tools/balance/profiles.json. */
record SkillProfile(String id, double missesGuardPct, double drinksBelowPct, double forgetsDrinkPct,
                    double randomAttackPct, double learnsPct) {

    static final Path FILE = Path.of("../tools/balance/profiles.json");

    /** Every profile of the file, in its order. */
    static Map<String, SkillProfile> read(JsonMapper json, Path file) {
        JsonNode root;
        try {
            root = json.readTree(Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, SkillProfile> profiles = new LinkedHashMap<>();
        for (JsonNode p : root.required("profiles")) {
            SkillProfile profile = new SkillProfile(p.required("id").asString(), pct(p, "missesGuardPct"),
                    pct(p, "drinksBelowPct"), pct(p, "forgetsDrinkPct"), pct(p, "randomAttackPct"), pct(p, "learnsPct"));
            profiles.put(profile.id(), profile);
        }
        return profiles;
    }

    private static double pct(JsonNode profile, String name) {
        double value = profile.required(name).asDouble();
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException("profile " + profile.path("id").asString() + ": " + name + " is not a percentage");
        }
        return value;
    }

    /** The same player erring {@code factor} times as often (at most always); when it drinks stays the same. */
    SkillProfile erring(double factor) {
        return new SkillProfile(id, scaled(missesGuardPct, factor), drinksBelowPct, scaled(forgetsDrinkPct, factor),
                scaled(randomAttackPct, factor), learnsPct);
    }

    private static double scaled(double pct, double factor) {
        return Math.min(100, pct * factor);
    }

    boolean errs() {
        return missesGuardPct + forgetsDrinkPct + randomAttackPct > 0;
    }
}
