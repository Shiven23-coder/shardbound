package com.shardbound.tools.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/**
 * Many runs of the same player in numbers.
 *
 * @param firstAttempt boss wins at the first attempt, in percent of the runs
 * @param attempts     boss battles until it fell; {@link RegionPlayer#MAX_BATTLES} for a run where it never did
 * @param never        percent of the runs in which the boss never fell
 * @param levels       runs by level at the boss
 * @param shards       Shards earned before the boss, on average
 * @param minutes      a person's time to the boss's fall (V2_SPEC §4.14)
 * @param creepTurns   turns of the creep fights won, by enemy
 * @param shardsAfter  Shards earned after each fight of the first lap (median)
 */
record Summary(int runs, Interval firstAttempt, Interval attempts, double never, Interval bossTurns, int bossDraughts,
               Interval creepDeaths, Map<Integer, Integer> levels, Interval level, int upgrade, String weapon, double shards,
               double refights, double fightsInTheWay, Spread minutes, double walking, double fighting, double reading,
               Map<String, Spread> creepTurns, Interval creepTurnsOverall, Map<String, Integer> shardsAfter) {

    /** The middle value and the one nine in ten stay below. */
    record Spread(Interval middle, double p90) {
        double median() {
            return middle.value();
        }

        static Spread of(double[] values) {
            double[] sorted = values.clone();
            Arrays.sort(sorted);
            return new Spread(Interval.median(sorted), sorted[Math.min(sorted.length - 1, sorted.length * 9 / 10)]);
        }
    }

    static Summary of(List<RunResult> runs) {
        Map<String, List<Integer>> turns = new TreeMap<>();
        Map<String, List<Integer>> shardsAfter = new LinkedHashMap<>();
        for (RunResult run : runs) {
            run.creepTurns.forEach((creep, list) -> turns.computeIfAbsent(creep, c -> new ArrayList<>()).addAll(list));
            run.shardsAfter.forEach((creep, shards) -> shardsAfter.computeIfAbsent(creep, c -> new ArrayList<>()).add(shards));
        }
        Map<String, Spread> creepTurns = new LinkedHashMap<>();
        turns.forEach((creep, list) -> creepTurns.put(creep, spread(list)));
        Map<String, Integer> medianShards = new LinkedHashMap<>();
        shardsAfter.forEach((creep, list) -> medianShards.put(creep, (int) spread(list).median()));
        return new Summary(runs.size(),
                Interval.share(runs.stream().filter(RunResult::firstAttempt).count(), runs.size()),
                Interval.mean(numbers(runs, r -> r.bossFell ? r.bossBattles : RegionPlayer.MAX_BATTLES)),
                100.0 * runs.stream().filter(r -> !r.bossFell).count() / runs.size(),
                Interval.median(numbers(runs, r -> r.firstBossTurns)), median(runs, r -> r.firstBossDraughts),
                Interval.mean(numbers(runs, r -> r.creepDeaths)),
                runs.stream().collect(Collectors.toMap(r -> r.levelAtBoss, r -> 1, Integer::sum, TreeMap::new)),
                Interval.median(numbers(runs, r -> r.levelAtBoss)), median(runs, r -> r.upgradeAtBoss), mostHeld(runs),
                mean(runs, r -> r.shardsAtBoss), mean(runs, r -> r.refights), mean(runs, r -> r.fightsInTheWay),
                Spread.of(numbers(runs, RunResult::minutes)), mean(runs, RunResult::walkingMinutes),
                mean(runs, RunResult::fightingMinutes), mean(runs, RunResult::readingMinutes),
                creepTurns, turns.isEmpty() ? new Interval(0, 0, 0) : Interval.median(turns.values().stream().flatMap(List::stream).mapToDouble(v -> v).toArray()),
                medianShards);
    }

    private static Spread spread(List<Integer> values) {
        return Spread.of(values.stream().mapToDouble(v -> v).toArray());
    }

    private static double[] numbers(List<RunResult> runs, ToDoubleFunction<RunResult> value) {
        return runs.stream().mapToDouble(value).toArray();
    }

    private static double mean(List<RunResult> runs, ToDoubleFunction<RunResult> value) {
        return runs.stream().mapToDouble(value).average().orElse(0);
    }

    private static int median(List<RunResult> runs, ToIntFunction<RunResult> value) {
        return runs.stream().mapToInt(value).sorted().skip(runs.size() / 2).findFirst().orElse(0);
    }

    private static String mostHeld(List<RunResult> runs) {
        return runs.stream().collect(Collectors.toMap(r -> r.weaponAtBoss, r -> 1, Integer::sum, TreeMap::new))
                .entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue)).orElseThrow().getKey();
    }
}
