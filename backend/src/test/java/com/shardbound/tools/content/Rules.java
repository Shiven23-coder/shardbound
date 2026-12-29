package com.shardbound.tools.content;

import com.shardbound.content.RawContent.RuleDef;
import com.shardbound.rules.Op;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Condition rows as the engine reads them (D4): an OR of AND-groups, true when there are none. */
final class Rules {

    private Rules() {
    }

    /** Whether some group holds, with {@code holds} deciding each row. */
    static boolean pass(List<RuleDef> rows, Predicate<RuleDef> holds) {
        return rows.isEmpty() || groups(rows).stream().anyMatch(group -> group.stream().allMatch(holds));
    }

    private static Collection<List<RuleDef>> groups(List<RuleDef> rows) {
        Map<Integer, List<RuleDef>> groups = new TreeMap<>();
        for (RuleDef row : rows) {
            groups.computeIfAbsent(row.grp(), g -> new ArrayList<>()).add(row);
        }
        return groups.values();
    }

    static boolean compare(RuleDef row, int actual) {
        return Op.fromSymbol(row.op()).compare(actual, row.value());
    }
}
