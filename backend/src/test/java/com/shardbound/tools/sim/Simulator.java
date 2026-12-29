package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;

import java.util.List;
import java.util.stream.LongStream;

/** Plays a region many times over: seeds 1 to n, each a game and a player of its own, so a result can be repeated. */
final class Simulator {

    private final GameContent content;
    private final RegionRoute route;
    private final boolean guardsCreeps;

    Simulator(GameContent content, RegionRoute route) {
        this(content, route, true);
    }

    /** @param guardsCreeps whether the players guard against creeps' announced blows, or only against bosses' */
    Simulator(GameContent content, RegionRoute route, boolean guardsCreeps) {
        this.guardsCreeps = guardsCreeps;
        this.content = content;
        this.route = route;
    }

    /** The runs in seed order; they are played side by side, which changes nothing about them. */
    List<RunResult> runs(Build build, String pace, SkillProfile profile, int seeds) {
        return LongStream.rangeClosed(1, seeds).parallel()
                .mapToObj(seed -> run(build, pace, profile, seed)).toList();
    }

    RunResult run(Build build, String pace, SkillProfile profile, long seed) {
        try (EngineDriver driver = new EngineDriver(content, seed)) {
            return new RegionPlayer(driver, content, route, build, pace,
                    new BattlePolicy(profile, content.battle().chart(), seed, guardsCreeps)).play();
        } catch (RuntimeException e) {
            throw new IllegalStateException("seed " + seed + ", " + build.id() + ", " + pace + ", " + profile.id()
                    + ": " + e.getMessage(), e);
        }
    }
}
