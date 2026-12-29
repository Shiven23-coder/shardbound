package com.shardbound.tools.sim;

import com.shardbound.tools.sim.BattlePolicy.Mistakes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What one seeded player lived through, filled in by {@link RegionPlayer}. */
final class RunResult {

    /** Turns of every creep fight won, by enemy template. */
    final Map<String, List<Integer>> creepTurns = new TreeMap<>();
    /** Shards earned so far after each fight of the first lap, by creep. */
    final Map<String, Integer> shardsAfter = new LinkedHashMap<>();
    int creepDeaths;
    /** Fights the player did not look for: a creep stood in the only way. */
    int fightsInTheWay;
    /** Fights played again after the first lap. */
    int refights;
    int shardsEarned;

    int levelAtBoss;
    int upgradeAtBoss;
    String weaponAtBoss = "";
    int shardsAtBoss;
    /** Battles against the boss, the won one included. */
    int bossBattles;
    boolean bossFell;
    int firstBossTurns;
    int firstBossDraughts;

    long walkedMillis;
    int battleTurns;
    int wordsRead;
    Mistakes mistakes = new Mistakes();

    boolean firstAttempt() {
        return bossFell && bossBattles == 1;
    }

    void creepBeaten(String template, int turns) {
        creepTurns.computeIfAbsent(template, t -> new ArrayList<>()).add(turns);
    }

    /** V2_SPEC §4.14's estimate of a person's time: walking, 2.5 s for each battle turn, reading at 200 words a minute. */
    double minutes() {
        return walkingMinutes() + fightingMinutes() + readingMinutes();
    }

    double walkingMinutes() {
        return walkedMillis / 60_000.0;
    }

    double fightingMinutes() {
        return battleTurns * 2.5 / 60;
    }

    double readingMinutes() {
        return wordsRead / 200.0;
    }
}
