package com.shardbound.progression;

import com.shardbound.engine.TestEngines;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What tempering costs, from balance.json (P-73). */
class SmithRulesTest {

    private final SmithRules smith = TestEngines.content().gear().smith();

    @Test
    void shardsGrowWithTheSquareOfTheStep() {
        assertEquals(10, smith.maxUpgrade());
        assertEquals(List.of(100, 400, 900, 1600, 2500, 3600, 4900, 6400, 8100, 10000),
                IntStream.range(0, 10).mapToObj(u -> smith.cost(u).shards()).toList());
    }

    @Test
    void eachRegionsMaterialCoversThreeStepsAndACoreTheLast() {
        assertEquals(List.of("cinder_grit 2", "cinder_grit 4", "cinder_grit 6", "emberglass 2", "emberglass 3",
                        "emberglass 4", "duskiron 2", "duskiron 3", "duskiron 4", "lantern_core 1"),
                IntStream.range(0, 10).mapToObj(smith::cost)
                        .map(cost -> cost.materialId() + " " + cost.materialQty()).toList());
    }

    @Test
    void theLessonTakesTheFirstStepsMaterialButNoShards() {
        assertEquals(new SmithRules.Cost(0, "cinder_grit", 2), smith.lessonCost());
    }
}
