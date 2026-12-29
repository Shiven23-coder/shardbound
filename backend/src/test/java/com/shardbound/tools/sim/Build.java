package com.shardbound.tools.sim;

import com.shardbound.progression.Attribute;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Who plays (P-78). {@code raises} is what each level-up buys, from level 1 on and repeating. {@code weapon} is held
 * as soon as it is carried; null holds whichever the game rates higher. The build buys no level beyond
 * {@code maxLevel}, and from the region's target level on keeps its Shards for the smith until its weapon is at
 * {@code saveForUpgrade}.
 */
record Build(String id, String about, List<Attribute> raises, @Nullable String weapon, int maxLevel, int saveForUpgrade) {

    Build {
        raises = List.copyOf(raises);
    }

    Attribute raiseAt(int level) {
        return raises.get((level - 1) % raises.size());
    }
}
