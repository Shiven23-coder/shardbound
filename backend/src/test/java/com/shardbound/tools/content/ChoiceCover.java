package com.shardbound.tools.content;

import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.ChoiceDef;
import com.shardbound.content.RawContent.DialogueDef;
import com.shardbound.content.RawContent.EntryDef;
import com.shardbound.content.RawContent.NodeDef;
import com.shardbound.content.RawContent.RuleDef;
import com.shardbound.quest.QuestStatus;
import com.shardbound.tools.content.ContentPlaces.Place;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Ways through a dialogue that conditions can close: a node whose choices can all be locked at once, which
 * would hold the player there, and an entry (or the start) that the entries before it always hide.
 *
 * <p>Both are decided by trying every combination of values that could change an answer: for each thing the
 * conditions read, the numbers they compare it with and those just beside them.
 */
final class ChoiceCover {

    /** More combinations than this are not tried; the content is then too tangled to check this way. */
    static final int MAX_COMBINATIONS = 1_000_000;

    private final RawContent raw;
    private final ContentPlaces places;
    private final BiConsumer<Place, String> report;

    /** @param report receives each problem with its place */
    ChoiceCover(RawContent raw, ContentPlaces places, BiConsumer<Place, String> report) {
        this.raw = raw;
        this.places = places;
        this.report = report;
    }

    void check() {
        Map<String, List<ChoiceDef>> byNode = raw.choices().stream().collect(Collectors.groupingBy(ChoiceDef::fromNode));
        for (NodeDef node : raw.nodes()) {
            checkNode(node, byNode.getOrDefault(node.id(), List.of()));
        }
        for (DialogueDef dialogue : raw.dialogues()) {
            checkEntries(dialogue);
        }
    }

    private void checkNode(NodeDef node, List<ChoiceDef> choices) {
        if (choices.isEmpty() || choices.stream().anyMatch(c -> c.conditions().isEmpty())) {
            return;
        }
        List<List<RuleDef>> conditions = choices.stream().map(ChoiceDef::conditions).toList();
        String where = "node " + node.id();
        Map<Reading, Integer> locked = find(where, places.node(node.id()), conditions,
                values -> conditions.stream().noneMatch(c -> Rules.pass(c, values)));
        if (locked != null && !locked.isEmpty()) {
            report.accept(places.node(node.id()), where + ": every choice is locked when " + describe(locked));
        }
    }

    private void checkEntries(DialogueDef dialogue) {
        List<List<RuleDef>> conditions = dialogue.entries().stream().map(EntryDef::conditions).toList();
        String where = "dialogue " + dialogue.id();
        Place place = places.dialogue(dialogue.id());
        for (int i = 1; i <= conditions.size(); i++) {
            List<List<RuleDef>> before = conditions.subList(0, i);
            List<RuleDef> own = i < conditions.size() ? conditions.get(i) : List.of();
            List<List<RuleDef>> involved = new ArrayList<>(before);
            involved.add(own);
            Map<Reading, Integer> shown = find(where, place, involved,
                    values -> Rules.pass(own, values) && before.stream().noneMatch(c -> Rules.pass(c, values)));
            if (shown == null) {
                String hidden = i < conditions.size() ? "entry " + dialogue.entries().get(i).node()
                        : "its start " + dialogue.start();
                report.accept(place, where + ": " + hidden + " never shows; the entries before it always win");
            }
        }
    }

    /** What a condition reads: a flag, an item count, a stat. */
    private record Reading(String type, String key) { }

    /** The first combination of values for which {@code wanted} holds; null if there is none, empty if not tried. */
    private Map<Reading, Integer> find(String where, Place place, List<List<RuleDef>> conditions,
                                       Predicate<Predicate<RuleDef>> wanted) {
        Map<Reading, List<Integer>> candidates = candidates(conditions);
        long combinations = candidates.values().stream().mapToLong(List::size).reduce(1, Math::multiplyExact);
        if (combinations > MAX_COMBINATIONS) {
            report.accept(place, where + ": its conditions combine in " + combinations + " ways, too many to check");
            return Map.of();
        }
        List<Reading> readings = List.copyOf(candidates.keySet());
        for (long n = 0; n < combinations; n++) {
            Map<Reading, Integer> values = new LinkedHashMap<>();
            long rest = n;
            for (Reading reading : readings) {
                List<Integer> options = candidates.get(reading);
                values.put(reading, options.get((int) (rest % options.size())));
                rest /= options.size();
            }
            if (wanted.test(row -> Rules.compare(row, values.get(new Reading(row.type(), row.key()))))) {
                return values;
            }
        }
        return null;
    }

    private static Map<Reading, List<Integer>> candidates(List<List<RuleDef>> conditions) {
        Map<Reading, TreeSet<Integer>> found = new LinkedHashMap<>();
        for (List<RuleDef> rows : conditions) {
            for (RuleDef row : rows) {
                TreeSet<Integer> values = found.computeIfAbsent(new Reading(row.type(), row.key()), r -> new TreeSet<>());
                for (int value = row.value() - 1; value <= row.value() + 1; value++) {
                    if (possible(row, value)) {
                        values.add(value);
                    }
                }
            }
        }
        Map<Reading, List<Integer>> result = new LinkedHashMap<>();
        found.forEach((reading, values) -> result.put(reading, List.copyOf(values)));
        return result;
    }

    /** Values a game can really hold: counts and flags from 0, standing below it too, a quest's statuses. */
    private static boolean possible(RuleDef row, int value) {
        return switch (row.type()) {
            case "REP", "AFFINITY" -> true;
            case "QUEST" -> value >= 0 && value < QuestStatus.values().length;
            case "STAT" -> value >= (row.key().equals("level") ? 1 : row.key().equals("weapon_upgrade") ? -1 : 0);
            default -> value >= 0;
        };
    }

    private static String describe(Map<Reading, Integer> values) {
        return values.entrySet().stream()
                .map(e -> e.getKey().type() + " " + e.getKey().key() + " = " + (e.getKey().type().equals("QUEST")
                        ? QuestStatus.values()[e.getValue()] : e.getValue()))
                .collect(Collectors.joining(", "));
    }
}
