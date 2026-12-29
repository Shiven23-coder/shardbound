package com.shardbound.tools.sim;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.shardbound.content.ContentLoader;
import com.shardbound.content.GameContent;
import com.shardbound.tools.sim.BalanceReport.Verdict;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code npm run balance [-- <region>] [--seeds 1000] [--skill <player>] [--build <build>]}, run from
 * {@code backend/}. Without a region it plays every one that has a route.
 */
public final class BalanceCli {

    private static final Path REPORTS = Path.of("../reports/balance");
    private static final int DEFAULT_SEEDS = 1000;

    /** What the command line asks for; null means all of them. */
    private record Wanted(@Nullable String region, @Nullable String skill, @Nullable String build, int seeds) {

        static @Nullable Wanted parse(String[] args) {
            String region = null;
            String skill = null;
            String build = null;
            int seeds = DEFAULT_SEEDS;
            for (int i = 0; i < args.length; i++) {
                if (!args[i].startsWith("--") && region == null) {
                    region = args[i];
                } else if (Set.of("--seeds", "--skill", "--build").contains(args[i]) && i + 1 < args.length) {
                    switch (args[i]) {
                        case "--seeds" -> seeds = Integer.parseInt(args[i + 1]);
                        case "--skill" -> skill = args[i + 1];
                        default -> build = args[i + 1];
                    }
                    i++;
                } else {
                    return null;
                }
            }
            return seeds < 1 ? null : new Wanted(region, skill, build, seeds);
        }

        boolean includes(Build b, SkillProfile p) {
            return (build == null || build.equals(b.id())) && (skill == null || skill.equals(p.id()));
        }
    }

    private BalanceCli() {
    }

    public static void main(String[] args) throws IOException {
        System.exit(run(args));
    }

    /** The exit code is 1 when a gating target is missed or a route does not fit the content. */
    private static int run(String[] args) throws IOException {
        Wanted wanted = Wanted.parse(args);
        if (wanted == null) {
            System.out.println("Usage: npm run balance [-- <region>] [--seeds 1000] [--skill <player>] [--build <build>]");
            return 1;
        }
        ((Logger) LoggerFactory.getLogger("com.shardbound")).setLevel(Level.ERROR);      // the report is the output
        JsonMapper json = JsonMapper.builder().build();
        GameContent content = ContentLoader.fromDirectory(Path.of("../content"));
        boolean passed = true;
        for (String region : wanted.region() == null ? RegionRoute.regions() : List.of(wanted.region())) {
            passed &= report(json, content, region, wanted);
        }
        return passed ? 0 : 1;
    }

    private static boolean report(JsonMapper json, GameContent content, String region, Wanted wanted) throws IOException {
        RegionRoute route = RegionRoute.read(json, region);
        Map<String, SkillProfile> profiles = SkillProfile.read(json, SkillProfile.FILE);
        List<String> problems = new ArrayList<>(route.problems(content.world(), profiles.keySet()));
        if (wanted.skill() != null && !profiles.containsKey(wanted.skill())) {
            problems.add("there is no player " + wanted.skill() + "; there are " + String.join(", ", profiles.keySet()));
        }
        if (wanted.build() != null && !route.builds().containsKey(wanted.build())) {
            problems.add("there is no build " + wanted.build() + "; there are " + String.join(", ", route.builds().keySet()));
        }
        if (!problems.isEmpty()) {
            problems.forEach(System.out::println);
            return false;
        }
        BalanceReport report = new BalanceReport(route, profiles,
                new BalanceRuns(content, route, profiles).all(wanted.seeds(), wanted::includes));
        System.out.println(report.markdown());
        report.write(json, REPORTS);
        return report.verdicts().stream().noneMatch(Verdict::failsTheGate);
    }
}
