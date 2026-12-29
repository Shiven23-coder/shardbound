package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;
import com.shardbound.support.IntegrationTest;
import com.shardbound.support.MutableClock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The simulator's player on the real server: every region from its start to its boss's fall over HTTP, with a database
 * behind it (P-81). The server rolls its own dice, so no two runs are the same; {@code BOT_RUNS} asks for more of them.
 */
class PlaytestBotIT extends IntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, SkillProfile> PROFILES = SkillProfile.read(JSON, SkillProfile.FILE);
    private static final int RUNS = Integer.parseInt(System.getenv().getOrDefault("BOT_RUNS", "1"));

    @Autowired
    private GameContent content;

    @Autowired
    private MutableClock clock;

    static List<String> regions() {
        return RegionRoute.regions();
    }

    /** §4.14's promise: the region ends within its budget and 15 %. */
    @ParameterizedTest
    @MethodSource("regions")
    void whoeverNeverErrsEndsTheRegionWithinItsBudget(String region) {
        RegionRoute route = RegionRoute.read(JSON, region);
        for (int run = 1; run <= RUNS; run++) {
            RunResult result = play(route, "perfect", run);
            assertTrue(result.minutes() <= route.budgetMinutes() * 1.15, result.minutes() + " minutes");
        }
    }

    /** Dies more often, so it wakes at Lanterns and picks up Lost Shards on the way. */
    @ParameterizedTest
    @MethodSource("regions")
    void anAveragePlayerGetsThereToo(String region) {
        RegionRoute route = RegionRoute.read(JSON, region);
        for (int run = 1; run <= RUNS; run++) {
            play(route, "average", run);
        }
    }

    private RunResult play(RegionRoute route, String profile, int run) {
        Build build = route.builds().values().iterator().next();
        String pace = route.paces().keySet().iterator().next();
        RestDriver driver = new RestDriver(api, clock, api.profile("bot-" + profile + "-" + run));
        RunResult result = new RegionPlayer(driver, content, route, build, pace,
                new BattlePolicy(PROFILES.get(profile), content.battle().chart(), run, true)).play();
        assertTrue(result.bossFell, "the boss never fell");
        assertEquals("WORLD", driver.view().mode().name(), "the player is back in the world after the boss");
        return result;
    }
}
