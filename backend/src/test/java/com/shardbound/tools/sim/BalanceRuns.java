package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;
import com.shardbound.tools.sim.BalanceReport.Row;
import com.shardbound.tools.sim.BalanceReport.Variant;
import com.shardbound.tools.sim.RegionRoute.Target;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/** Which players are sent through a region for its report. */
final class BalanceRuns {

    private final RegionRoute route;
    private final Map<String, SkillProfile> profiles;
    private final Simulator simulator;
    private final Simulator guardingBossesOnly;

    BalanceRuns(GameContent content, RegionRoute route, Map<String, SkillProfile> profiles) {
        this.route = route;
        this.profiles = profiles;
        this.simulator = new Simulator(content, route);
        this.guardingBossesOnly = new Simulator(content, route, false);
    }

    /** Every wanted build and player at every pace, then how much the assumptions about the first build's players matter. */
    List<Row> all(int seeds, BiPredicate<Build, SkillProfile> wanted) {
        List<Row> rows = new ArrayList<>();
        for (Build build : route.builds().values()) {
            for (String pace : route.paces().keySet()) {
                for (SkillProfile profile : profiles.values()) {
                    if (wanted.test(build, profile) && route.plays(build, pace)) {
                        rows.add(row(simulator, build, pace, profile, Variant.AS_DESCRIBED, seeds));
                    }
                }
            }
        }
        profiles.values().stream().filter(profile -> wanted.test(headlineBuild(), profile))
                .forEach(profile -> rows.addAll(assumptions(profile, seeds)));
        return rows;
    }

    /**
     * What a pull request can wait for: the headline's players and those the targets name. A player no gate depends
     * on gets {@code otherSeeds}.
     */
    List<Row> forTheGates(int gateSeeds, int otherSeeds) {
        List<Row> rows = new ArrayList<>();
        for (Build build : route.builds().values()) {
            for (String pace : route.paces().keySet()) {
                for (SkillProfile profile : profiles.values()) {
                    List<Target> targets = route.targets().stream().filter(t -> t.build().equals(build.id())
                            && t.pace().equals(pace) && t.profile().equals(profile.id())).toList();
                    boolean headline = build.equals(headlineBuild()) && pace.equals(headlinePace());
                    if (headline || !targets.isEmpty()) {
                        boolean gates = targets.stream().anyMatch(Target::gates);
                        rows.add(row(simulator, build, pace, profile, Variant.AS_DESCRIBED, gates ? gateSeeds : otherSeeds));
                    }
                }
            }
        }
        return rows;
    }

    private List<Row> assumptions(SkillProfile profile, int seeds) {
        List<Row> rows = new ArrayList<>();
        if (profile.missesGuardPct() >= 100) {
            return rows;
        }
        if (profile.errs()) {
            rows.add(headline(simulator, profile.erring(0.5), Variant.ERRS_HALF, seeds));
            rows.add(headline(simulator, profile.erring(1.5), Variant.ERRS_HALF_AGAIN, seeds));
        }
        rows.add(headline(guardingBossesOnly, profile, Variant.IGNORES_CREEPS, seeds));
        if (profile.errs()) {
            SkillProfile earlier = profile.drinkingHalfwayTo(profiles.values().iterator().next());
            rows.add(headline(simulator, earlier, Variant.DRINKS_EARLIER, seeds));
            rows.add(headline(simulator, profile.forgetting(0.5), Variant.FORGETS_LESS, seeds));
            rows.add(headline(simulator, earlier.forgetting(0.5), Variant.DRINKS_EARLIER_FORGETS_LESS, seeds));
        }
        return rows;
    }

    private Build headlineBuild() {
        return route.builds().values().iterator().next();
    }

    private String headlinePace() {
        return route.paces().keySet().iterator().next();
    }

    private Row headline(Simulator simulator, SkillProfile profile, Variant variant, int seeds) {
        return row(simulator, headlineBuild(), headlinePace(), profile, variant, seeds);
    }

    private static Row row(Simulator simulator, Build build, String pace, SkillProfile profile, Variant variant, int seeds) {
        return new Row(build.id(), pace, profile.id(), variant, Summary.of(simulator.runs(build, pace, profile, seeds)));
    }
}
