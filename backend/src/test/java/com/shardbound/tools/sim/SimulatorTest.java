package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;
import com.shardbound.engine.TestEngines;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The simulated player (P-78): repeatable, erring as its profile says, at home in any region. */
class SimulatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GameContent CONTENT = TestEngines.content();
    private static final RegionRoute ELDMERE = RegionRoute.read(JSON, "eldmere");
    private static final Map<String, SkillProfile> PROFILES = SkillProfile.read(JSON, SkillProfile.FILE);
    private static final int SEEDS = 200;

    private static List<RunResult> eldmere(String build, String pace, String profile) {
        return new Simulator(CONTENT, ELDMERE).runs(ELDMERE.builds().get(build), pace, PROFILES.get(profile), SEEDS);
    }

    private static int total(List<RunResult> runs, ToIntFunction<RunResult> value) {
        return runs.stream().mapToInt(value).sum();
    }

    @Test
    void theSameSeedsGiveTheSameResults() {
        Summary once = Summary.of(eldmere("strength", "one-lap", "novice"));
        assertEquals(once, Summary.of(eldmere("strength", "one-lap", "novice")));
    }

    @Test
    void aLapFightsEveryCreepOfTheRouteOnceAndTheElderPathNeverMeetsTheHiredBlade() {
        for (RunResult run : eldmere("strength", "one-lap", "perfect")) {
            assertEquals(Set.of("mire_slime", "storm_rat", "furrow_mole", "hedge_adder", "ash_wisp", "barrow_skull"),
                    run.creepTurns.keySet());
            assertTrue(run.creepTurns.values().stream().allMatch(turns -> turns.size() == 1), "each once");
            assertEquals(0, run.refights);
            assertEquals(0, run.fightsInTheWay, "every creep of Eldmere can be walked around");
        }
    }

    @Test
    void eachBuildMeetsTheHeraldAsItIsDescribed() {
        for (RunResult run : eldmere("strength", "level-4", "average")) {
            assertEquals(List.of("woodcutter_hatchet", 1, 4), List.of(run.weaponAtBoss, run.upgradeAtBoss, run.levelAtBoss));
        }
        for (RunResult run : eldmere("strongest", "grind", "perfect").subList(0, 20)) {
            assertEquals("hunter_longbow", run.weaponAtBoss);
            assertEquals(3, run.upgradeAtBoss, "the grind for +3 was played");
            assertTrue(run.refights > 6 && run.levelAtBoss >= 4, run.refights + " refights, level " + run.levelAtBoss);
        }
        for (RunResult run : eldmere("underlevelled", "one-lap", "perfect")) {
            assertEquals(List.of("woodcutter_hatchet", 0, 2), List.of(run.weaponAtBoss, run.upgradeAtBoss, run.levelAtBoss));
        }
    }

    @Test
    void aPerfectPlayerNeverErrsAndOneWhoNeverGuardsAlwaysMisses() {
        List<RunResult> perfect = eldmere("strength", "one-lap", "perfect");
        assertTrue(total(perfect, r -> r.mistakes.telegraphs) > 0 && total(perfect, r -> r.mistakes.lowTurns) > 0);
        assertEquals(0, total(perfect, r -> r.mistakes.missedGuards + r.mistakes.forgottenDrinks + r.mistakes.randomAttacks));
        List<RunResult> never = eldmere("strength", "one-lap", "never-guards");
        assertEquals(total(never, r -> r.mistakes.telegraphs), total(never, r -> r.mistakes.missedGuards));
    }

    /** Guards improve with each loss, so their rate is measured where nobody has lost to a boss yet. */
    @Test
    void theMeasuredErrorRatesAreTheProfiles() {
        for (String id : List.of("average", "novice")) {
            SkillProfile profile = PROFILES.get(id);
            SkillProfile neverLearns = new SkillProfile(id, profile.missesGuardPct(), profile.drinksBelowPct(),
                    profile.forgetsDrinkPct(), profile.randomAttackPct(), 0);
            List<RunResult> runs = new Simulator(CONTENT, ELDMERE)
                    .runs(ELDMERE.builds().get("strength"), "one-lap", neverLearns, SEEDS);
            assertRate(profile.missesGuardPct(), total(runs, r -> r.mistakes.missedGuards), total(runs, r -> r.mistakes.telegraphs));
            assertRate(profile.forgetsDrinkPct(), total(runs, r -> r.mistakes.forgottenDrinks), total(runs, r -> r.mistakes.lowTurns));
            assertRate(profile.randomAttackPct(), total(runs, r -> r.mistakes.randomAttacks), total(runs, r -> r.mistakes.attacks));
        }
    }

    /** Within four standard errors: the seeds are fixed, so this cannot fail by chance. */
    private static void assertRate(double expectedPct, int mistakes, int chances) {
        double p = expectedPct / 100;
        double tolerance = 400 * Math.sqrt(p * (1 - p) / chances);
        assertEquals(expectedPct, 100.0 * mistakes / chances, tolerance, mistakes + " of " + chances);
    }

    @Test
    void morePlayersErringMoreNeverWinMore() {
        SkillProfile novice = PROFILES.get("novice");
        Simulator simulator = new Simulator(CONTENT, ELDMERE);
        double last = 100;
        for (double factor : new double[] {0, 0.25, 0.5, 1}) {
            Summary s = Summary.of(simulator.runs(ELDMERE.builds().get("strength"), "one-lap", novice.erring(factor), SEEDS));
            assertTrue(s.firstAttempt().value() <= last, "erring × " + factor + ": " + s.firstAttempt().percent());
            last = s.firstAttempt().value();
        }
    }

    @Test
    void aDeathCostsNoStepOfTheRoute() {
        List<RunResult> novices = eldmere("strength", "one-lap", "novice");
        assertTrue(total(novices, r -> r.creepDeaths) > 0, "some novices die on the way");
        assertTrue(novices.stream().filter(r -> r.bossFell).allMatch(r -> r.creepTurns.size() == 6));
        assertTrue(novices.stream().anyMatch(r -> r.bossFell && r.bossBattles > 1));
    }

    @Test
    void aRegionNobodyHasSeenBeforePlaysToo() {
        GameContent fen = MadeUpRegion.content();
        RegionRoute route = RegionRoute.parse(JSON, MadeUpRegion.ROUTE.replace("\"skipped\": []", """
                "skipped": [{ "area": "fen_path", "object": "fen_rat", "why": "it stands in the only way" }]
                """).replaceFirst("\\{ \"repeat\".*\n", "\n"));
        assertEquals(List.of(), route.problems(fen.world(), PROFILES.keySet()));
        List<RunResult> runs = new Simulator(fen, route).runs(route.builds().get("plain"), "once", PROFILES.get("perfect"), 20);
        for (RunResult run : runs) {
            assertTrue(run.fightsInTheWay >= 1, "the rat cannot be walked around");
            assertTrue(run.bossBattles >= 1);
            assertEquals("rusty_shortsword", run.weaponAtBoss);
        }
        assertFalse(runs.stream().allMatch(RunResult::firstAttempt), "the Herald is no match for level 1");
    }

    @Test
    void aRepeatStopsAtItsLevel() {
        GameContent fen = MadeUpRegion.content();
        RegionRoute route = RegionRoute.parse(JSON, MadeUpRegion.ROUTE);
        assertEquals(List.of(), route.problems(fen.world(), PROFILES.keySet()));
        new Simulator(fen, route).runs(route.builds().get("plain"), "long", PROFILES.get("perfect"), 20)
                .forEach(run -> assertEquals(2, run.levelAtBoss));
    }
}
