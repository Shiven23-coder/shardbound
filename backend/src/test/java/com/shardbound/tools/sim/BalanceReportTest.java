package com.shardbound.tools.sim;

import com.shardbound.tools.sim.BalanceReport.Result;
import com.shardbound.tools.sim.BalanceReport.Row;
import com.shardbound.tools.sim.BalanceReport.Variant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The balance report from runs made up by hand, so its numbers can be checked by hand. */
class BalanceReportTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, SkillProfile> PROFILES = new LinkedHashMap<>(Map.of(
            "perfect", new SkillProfile("perfect", 0, 40, 0, 0, 0)));

    private static RegionRoute route(String targets) {
        return RegionRoute.parse(JSON, MadeUpRegion.ROUTE.replace("\"targets\": []", "\"targets\": [" + targets + "]"));
    }

    private static String target(String measure, String band, boolean gates) {
        return "{ \"what\": \"" + measure + "\", \"measure\": \"" + measure + "\", \"build\": \"plain\", \"pace\": \"once\","
                + " \"profile\": \"perfect\", " + band + ", \"gates\": " + gates + " }";
    }

    /** {@code wins} runs that win at once and {@code losses} that need a second battle. */
    private static Row row(int wins, int losses) {
        List<RunResult> runs = new ArrayList<>();
        for (int i = 0; i < wins + losses; i++) {
            RunResult run = new RunResult();
            run.creepBeaten("storm_rat", i % 2 == 0 ? 3 : 5);
            run.shardsAfter.put("fen_rat", 96);
            run.shardsAtBoss = 96;
            run.levelAtBoss = i < wins ? 2 : 1;
            run.weaponAtBoss = "rusty_shortsword";
            run.bossFell = true;
            run.bossBattles = i < wins ? 1 : 2;
            run.firstBossTurns = 10;
            run.firstBossDraughts = 2;
            run.walkedMillis = 60_000;
            run.battleTurns = 24;
            run.wordsRead = 100;
            runs.add(run);
        }
        return new Row("plain", "once", "perfect", Variant.AS_DESCRIBED, Summary.of(runs));
    }

    private static BalanceReport report(String targets, Row... rows) {
        return new BalanceReport(route(targets), PROFILES, List.of(rows));
    }

    @Test
    void theMarkdownSaysWhatWasMeasured() {
        assertEquals("""
                # Balance: fen

                100 seeds per row. Ranges in brackets hold the true value with 95 % confidence.

                ## Headline: every creep once

                The perfect player with the whatever it finds wins 75.0 % (65.7–82.5) of first boss fights, at level 1 (25 %), 2 (75 %).

                | Fights | Player | Boss won at the first attempt | Attempts | Level at the boss | Shards earned | Creep deaths | First fight: turns · draughts |
                |---|---|---|---|---|---|---|---|
                | every creep once | perfect | 75.0 % (65.7–82.5) | 1.25 (1.16–1.34) | 1 (25 %), 2 (75 %) | 96 | 0.00 (0.00–0.00) | 10 · 2 |

                ## Targets (V2_SPEC §10.3)

                A target is missed only when the whole 95 % range lies past its limit. For a median that is the range of the middle value.

                | Target | Band | Measured | Result | Gates |
                |---|---|---|---|---|
                | firstAttemptPct (plain, once, perfect) | 80–90 | 75.0 % (65.7–82.5) | past the limit, within the error | yes |
                | creepTurns (plain, once, perfect) | ≥ 6 | 5–5 | missed | no |

                ## Creep fights

                Turns, median and the value nine in ten stay below, for the whatever it finds, every creep once.

                | Creep | perfect |
                |---|---|
                | storm_rat | 5 · 5 |

                ## Shards earned after each creep

                Median over the first lap.

                | After | Shards |
                |---|---|
                | fen_rat | 96 |

                ## Time

                Minutes a person needs until the boss has fallen: walking, 2.5 s a battle turn, reading at 200 words a minute. The budget is 5 minutes, 5.8 with the 15 % allowed over it.

                | Fights | Player | Median | Nine in ten | Walking | Battles | Reading |
                |---|---|---|---|---|---|---|
                | every creep once | perfect | 2.5 | 2.5 | 1.0 | 1.0 | 0.5 |

                ## Players

                | Player | Misses a guard | Drinks below | Forgets to drink, per turn | Random attack | Learns from a loss |
                |---|---|---|---|---|---|
                | perfect | 0 % | 40 % HP | 0 % | 0 % | 0 % fewer missed guards |
                """, report(target("firstAttemptPct", "\"min\": 80, \"max\": 90", true) + ","
                + target("creepTurns", "\"min\": 6", false), row(75, 25)).markdown());
    }

    @Test
    void theJsonHoldsTheSameNumbers() {
        BalanceReport report = report(target("bossAttempts", "\"max\": 1.4", true), row(75, 25));
        JsonNode root = JSON.readTree(report.json(JSON));
        JsonNode row = root.get("rows").get(0);
        assertEquals(75, row.get("firstAttemptPct").get("value").asDouble());
        assertEquals(65.7, row.get("firstAttemptPct").get("low").asDouble(), 0.05);
        assertEquals(25, row.get("levels").get("1").asInt());
        assertEquals(5, row.get("creepTurns").get("storm_rat").get("median").asInt());
        assertEquals("≤ 1.4", root.get("targets").get(0).get("band").asString());
        assertEquals("HIT", root.get("targets").get(0).get("result").asString());
        assertEquals(100, row.get("seeds").asInt());
        assertEquals(report.json(JSON), report(target("bossAttempts", "\"max\": 1.4", true), row(75, 25)).json(JSON));
    }

    private static BalanceReport.Verdict verdict(String measure, String band, Row row) {
        return report(target(measure, band, true), row).verdicts().getFirst();
    }

    /** 75 of 100 is 65.7 to 82.5 % and 1.25 attempts are 1.16 to 1.34, so those are the borders that decide. */
    @Test
    void aTargetIsMissedOnlyWhenTheWholeRangeIsPastTheLimit() {
        Row row = row(75, 25);
        assertEquals(Result.HIT, verdict("firstAttemptPct", "\"min\": 70, \"max\": 85", row).result());
        assertEquals(Result.WITHIN_ERROR, verdict("firstAttemptPct", "\"max\": 66", row).result());
        assertEquals(Result.MISSED, verdict("firstAttemptPct", "\"max\": 65", row).result());
        assertEquals(Result.WITHIN_ERROR, verdict("firstAttemptPct", "\"min\": 82", row).result());
        assertEquals(Result.MISSED, verdict("firstAttemptPct", "\"min\": 83", row).result());
        assertEquals(Result.WITHIN_ERROR, verdict("bossAttempts", "\"max\": 1.2", row).result());
        assertEquals(Result.MISSED, verdict("bossAttempts", "\"min\": 1.4", row).result());
        assertFalse(verdict("firstAttemptPct", "\"max\": 66", row).failsTheGate());
        assertTrue(verdict("firstAttemptPct", "\"max\": 65", row).failsTheGate());
    }

    /** Level 2 in 55 of 100 runs: the middle value is 2, but it could as well be 1. In 75 of 100 it is certain. */
    @Test
    void aMedianIsJudgedByTheRangeOfItsMiddleValue() {
        assertEquals(Result.WITHIN_ERROR, verdict("levelAtBoss", "\"max\": 1", row(55, 45)).result());
        assertEquals("2 (1–2)", verdict("levelAtBoss", "\"max\": 1", row(55, 45)).measured());
        assertEquals(Result.MISSED, verdict("levelAtBoss", "\"max\": 1", row(75, 25)).result());
        assertEquals(Result.MISSED, verdict("bossTurns", "\"min\": 11", row(75, 25)).result());
    }

    @Test
    void theRowsSayHowManySeedsTheyPlayed() {
        assertTrue(report("", row(75, 25)).markdown().contains("\n100 seeds per row."));
        assertTrue(report("", row(750, 250), row(75, 25)).markdown().contains("\n100 to 1,000 seeds per row."));
    }

    @Test
    void onlyAGatingTargetThatWasPlayedAndMissedFailsTheGate() {
        String band = "\"min\": 90";
        assertTrue(report(target("firstAttemptPct", band, true), row(75, 25)).verdicts().getFirst().failsTheGate());
        assertFalse(report(target("firstAttemptPct", band, false), row(75, 25)).verdicts().getFirst().failsTheGate());
        assertFalse(report(target("firstAttemptPct", band, true), row(95, 5)).verdicts().getFirst().failsTheGate());
        BalanceReport.Verdict unplayed = report(target("firstAttemptPct", band, true)).verdicts().getFirst();
        assertEquals("not played", unplayed.words());
        assertFalse(unplayed.failsTheGate());
    }

    /** Wilson's interval for 78 of 100 and for none of 100, against the published formula worked by hand. */
    @Test
    void theIntervalsAreWilsonsForSharesOrderStatisticsForMediansAndNormalForMeans() {
        Interval share = Interval.share(78, 100);
        assertEquals(68.9, share.low(), 0.05);
        assertEquals(85.0, share.high(), 0.05);
        Interval none = Interval.share(0, 100);
        assertEquals(0, none.low());
        assertEquals(3.7, none.high(), 0.05);

        double[] numbers = IntStream.rangeClosed(1, 100).mapToDouble(i -> i).toArray();
        assertEquals(new Interval(51, 41, 61), Interval.median(numbers));      // the 41st to the 61st of 100

        Interval mean = Interval.mean(new double[] {1, 2, 3, 4, 5});    // deviation √2.5, over √5
        assertEquals(3, mean.value());
        assertEquals(3 - 1.96 * Math.sqrt(2.5 / 5), mean.low(), 1e-9);
        assertTrue(share.straddles(80) && !share.straddles(86));
    }
}
