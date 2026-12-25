package com.shardbound.progression;

import java.util.List;

/**
 * What tempering a weapon costs, from balance.json {@code smith} (P-73):
 * {@code round(shardsBase · (u + 1)^shardsExponent)} Shards and one material
 * per step. The table's length is the highest upgrade level.
 *
 * @param firstStepShards the Shards of the first step when a smith teaches it (Brann's lesson)
 */
public record SmithRules(double shardsBase, double shardsExponent, int firstStepShards, List<Step> steps) {

    /** The material a step takes. */
    public record Step(String materialId, int qty) { }

    /** The full price of one step. */
    public record Cost(int shards, String materialId, int materialQty) { }

    public SmithRules {
        steps = List.copyOf(steps);
    }

    public int maxUpgrade() {
        return steps.size();
    }

    /** The price of the step from {@code u} to {@code u + 1}. */
    public Cost cost(int u) {
        Step step = steps.get(u);
        return new Cost((int) Math.round(shardsBase * Math.pow(u + 1, shardsExponent)), step.materialId(), step.qty());
    }

    /** The first step as a lesson: the same material, its own Shard price. */
    public Cost lessonCost() {
        Step step = steps.getFirst();
        return new Cost(firstStepShards, step.materialId(), step.qty());
    }
}
