package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;
import com.shardbound.engine.TestEngines;
import com.shardbound.progression.LevelUp;
import com.shardbound.tools.sim.BalanceReport.Verdict;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every region with a route holds its targets of V2_SPEC §10.3, played on the real engine (P-78, P-81). The report is
 * left in {@code target/balance}, where CI picks it up; {@code npm run balance} writes the full one.
 */
class RegionBalanceTest {

    private static final int SEEDS = 1000;
    private static final Path REPORTS = Path.of("target/balance");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GameContent CONTENT = TestEngines.content();
    private static final Map<String, SkillProfile> PROFILES = SkillProfile.read(JSON, SkillProfile.FILE);

    static List<String> regions() {
        return RegionRoute.regions();
    }

    @ParameterizedTest
    @MethodSource("regions")
    void theRegionHoldsItsTargets(String region) throws IOException {
        RegionRoute route = RegionRoute.read(JSON, region);
        assertEquals(List.of(), route.problems(CONTENT.world(), PROFILES.keySet()));
        BalanceReport report = new BalanceReport(route, PROFILES,
                new BalanceRuns(CONTENT, route, PROFILES).forTheTargets(SEEDS));
        report.write(JSON, REPORTS);
        assertEquals(List.of(), report.verdicts().stream().filter(Verdict::failsTheGate)
                .map(v -> v.target().what() + ": " + v.measured()).toList());
        assertTrue(report.verdicts().stream().noneMatch(v -> v.result() == BalanceReport.Result.NOT_PLAYED));
    }

    /** §10.2: the first two fights buy nothing yet, the third pays for the first level, for every seed. */
    @Test
    void eldmeresThirdFightPaysForTheFirstLevel() {
        int firstLevel = new LevelUp(CONTENT.progression()).cost(1);
        for (RunResult run : eldmere("one-lap", "perfect")) {
            int afterTwo = run.shardsAfter.get("meadow_creep_a");
            int afterThree = run.shardsAfter.get("field_creep_a");
            assertTrue(afterTwo < firstLevel, "after two fights: " + afterTwo);
            assertTrue(afterThree >= firstLevel, "after three fights: " + afterThree);
        }
    }

    /** Six losses in a row happen to about one player in 10,000 by bad luck alone, so a few are allowed. */
    @Test
    void whoeverGuardsBeatsTheHeraldAndHardlyEverNeedsMoreThanSixAttempts() {
        List<RunResult> runs = eldmere("level-4", "perfect");
        assertTrue(runs.stream().allMatch(run -> run.bossFell), "everybody wins in the end");
        long unlucky = runs.stream().filter(run -> run.bossBattles > 6).count();
        assertTrue(unlucky <= 3, unlucky + " of " + SEEDS + " needed more than six attempts");
    }

    private static List<RunResult> eldmere(String pace, String profile) {
        RegionRoute route = RegionRoute.read(JSON, "eldmere");
        return new Simulator(CONTENT, route).runs(route.builds().get("strength"), pace, PROFILES.get(profile), SEEDS);
    }
}
