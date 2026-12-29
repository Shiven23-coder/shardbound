package com.shardbound.tools.sim;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.shardbound.content.ContentLoader;
import com.shardbound.content.GameContent;
import com.shardbound.tools.sim.BalanceReport.Row;
import com.shardbound.tools.sim.BalanceReport.Variant;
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

/** {@code npm run balance -- <region> [--seeds 1000] [--skill <profile>] [--build <build>]}, run from {@code backend/}. */
public final class BalanceCli {

    private static final Path REPORTS = Path.of("../reports/balance");
    private static final int DEFAULT_SEEDS = 1000;

    private final GameContent content;
    private final RegionRoute route;
    private final Map<String, SkillProfile> profiles;
    private final int seeds;
    private final @Nullable String onlySkill;
    private final @Nullable String onlyBuild;

    private BalanceCli(GameContent content, RegionRoute route, Map<String, SkillProfile> profiles, int seeds,
                       @Nullable String onlySkill, @Nullable String onlyBuild) {
        this.content = content;
        this.route = route;
        this.profiles = profiles;
        this.seeds = seeds;
        this.onlySkill = onlySkill;
        this.onlyBuild = onlyBuild;
    }

    public static void main(String[] args) throws IOException {
        System.exit(run(args));
    }

    /** The exit code is 1 when a gating target is missed or the route does not fit the content. */
    private static int run(String[] args) throws IOException {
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
                return usage();
            }
        }
        if (region == null || seeds < 1) {
            return usage();
        }

        ((Logger) LoggerFactory.getLogger("com.shardbound")).setLevel(Level.ERROR);      // the report is the output
        JsonMapper json = JsonMapper.builder().build();
        GameContent content = ContentLoader.fromDirectory(Path.of("../content"));
        RegionRoute route = RegionRoute.read(json, region);
        Map<String, SkillProfile> profiles = SkillProfile.read(json, SkillProfile.FILE);
        List<String> problems = new ArrayList<>(route.problems(content.world(), profiles.keySet()));
        if (skill != null && !profiles.containsKey(skill)) {
            problems.add("there is no player " + skill + "; there are " + String.join(", ", profiles.keySet()));
        }
        if (build != null && !route.builds().containsKey(build)) {
            problems.add("there is no build " + build + "; there are " + String.join(", ", route.builds().keySet()));
        }
        if (!problems.isEmpty()) {
            problems.forEach(System.out::println);
            return 1;
        }

        List<Row> rows = new BalanceCli(content, route, profiles, seeds, skill, build).play();
        BalanceReport report = new BalanceReport(route, seeds, profiles, rows);
        String markdown = report.markdown();
        System.out.println(markdown);
        Files.createDirectories(REPORTS);
        Files.writeString(REPORTS.resolve(region + ".md"), markdown);
        Files.writeString(REPORTS.resolve(region + ".json"), report.json(json));
        return report.verdicts().stream().anyMatch(Verdict::failsTheGate) ? 1 : 0;
    }

    private static int usage() {
        System.out.println("Usage: npm run balance -- <region> [--seeds 1000] [--skill <player>] [--build <build>]");
        return 1;
    }

    /** Every build and player at every pace, then how much the assumptions about the first build's players matter. */
    private List<Row> play() {
        List<Row> rows = new ArrayList<>();
        Simulator simulator = new Simulator(content, route);
        for (Build build : route.builds().values()) {
            for (String pace : route.paces().keySet()) {
                for (SkillProfile profile : profiles.values()) {
                    if (wanted(build, profile) && route.plays(build, pace)) {
                        rows.add(row(simulator, build, pace, profile, Variant.AS_DESCRIBED));
                    }
                }
            }
        }
        Build first = route.builds().values().iterator().next();
        String pace = route.paces().keySet().iterator().next();
        Simulator bossOnly = new Simulator(content, route, false);
        for (SkillProfile profile : profiles.values()) {
            if (!wanted(first, profile)) {
                continue;
            }
            if (profile.errs() && profile.missesGuardPct() < 100) {
                rows.add(row(simulator, first, pace, profile.erring(0.5), Variant.ERRS_HALF));
                rows.add(row(simulator, first, pace, profile.erring(1.5), Variant.ERRS_HALF_AGAIN));
            }
            if (profile.missesGuardPct() < 100) {
                rows.add(row(bossOnly, first, pace, profile, Variant.IGNORES_CREEPS));
            }
        }
        return rows;
    }

    private boolean wanted(Build build, SkillProfile profile) {
        return (onlyBuild == null || onlyBuild.equals(build.id())) && (onlySkill == null || onlySkill.equals(profile.id()));
    }

    private Row row(Simulator simulator, Build build, String pace, SkillProfile profile, Variant variant) {
        return new Row(build.id(), pace, profile.id(), variant, Summary.of(simulator.runs(build, pace, profile, seeds)));
    }
}
