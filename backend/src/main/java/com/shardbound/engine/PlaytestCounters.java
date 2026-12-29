package com.shardbound.engine;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a playtest wants to know of a run (P-87): how often each boss was fought to an end, won or lost, and how
 * often each creep killed the player. Saved with the run, and shown in the debug inspector only: no player-facing
 * view reads it.
 */
public final class PlaytestCounters {

    private final Map<String, Integer> bossAttempts = new TreeMap<>();
    private final Map<String, Integer> creepDeaths = new TreeMap<>();

    void bossFought(String bossId) {
        bossAttempts.merge(bossId, 1, Integer::sum);
    }

    void killedBy(String creepId) {
        creepDeaths.merge(creepId, 1, Integer::sum);
    }

    /** Boss id → battles fought to an end. */
    public Map<String, Integer> bossAttemptsView() { return Collections.unmodifiableMap(bossAttempts); }

    /** Creep id → times it killed the player. */
    public Map<String, Integer> creepDeathsView()  { return Collections.unmodifiableMap(creepDeaths); }

    /** Puts stored counts back; an id the game no longer has is still a count worth keeping. */
    void restore(Map<String, Integer> storedAttempts, Map<String, Integer> storedDeaths) {
        bossAttempts.clear();
        bossAttempts.putAll(storedAttempts);
        creepDeaths.clear();
        creepDeaths.putAll(storedDeaths);
    }
}
