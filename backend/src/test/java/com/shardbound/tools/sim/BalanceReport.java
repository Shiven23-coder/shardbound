package com.shardbound.tools.sim;

import com.shardbound.tools.sim.RegionRoute.Target;
import com.shardbound.tools.sim.Summary.Spread;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.DoubleSummaryStatistics;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * A region's simulated runs against V2_SPEC §10.3, as Markdown for people and JSON for tools (P-78). The first pace
 * and build of the route file make the headline. The same rows always give the same text.
 */
final class BalanceReport {

    /** Whether the players of a row differ from their profile. */
    enum Variant {
        AS_DESCRIBED("as described"),
        ERRS_HALF("errs half as often"),
        ERRS_HALF_AGAIN("errs half as often again"),
        IGNORES_CREEPS("guards only against the boss"),
        DRINKS_EARLIER("drinks earlier, halfway to the perfect player"),
        FORGETS_LESS("forgets to drink half as often"),
        DRINKS_EARLIER_FORGETS_LESS("drinks earlier and forgets half as often");

        final String label;

        Variant(String label) {
            this.label = label;
        }
    }

    /** One player, played many times. */
    record Row(String build, String pace, String profile, Variant variant, Summary summary) { }

    /** Where a measured value stands to its target's band, from best to worst. */
    enum Result { HIT, WITHIN_ERROR, MISSED, NOT_PLAYED }

    /**
     * A target against what was measured. It is missed only when the whole 95 % range lies past the limit (P-78);
     * a value past it whose range reaches back into the band is within the error.
     *
     * @param close whether the range reaches over a limit, so that other seeds could land on its other side
     */
    record Verdict(Target target, String measured, Result result, boolean close) {

        boolean failsTheGate() {
            return target.gates() && result == Result.MISSED;
        }

        String words() {
            return switch (result) {
                case HIT -> close ? "hit, close to the limit" : "hit";
                case WITHIN_ERROR -> "past the limit, within the error";
                case MISSED -> target.gates() ? "**MISSED**" : "missed";
                case NOT_PLAYED -> "not played";
            };
        }
    }

    private final RegionRoute route;
    private final Map<String, SkillProfile> profiles;
    private final List<Row> rows;
    private final List<Verdict> verdicts;

    BalanceReport(RegionRoute route, Map<String, SkillProfile> profiles, List<Row> rows) {
        this.route = route;
        this.profiles = profiles;
        this.rows = List.copyOf(rows);
        this.verdicts = route.targets().stream().map(this::judge).toList();
    }

    List<Verdict> verdicts() {
        return verdicts;
    }

    // ---------------------------------------------------------------------
    // targets
    // ---------------------------------------------------------------------

    private Verdict judge(Target target) {
        Summary s = find(target.build(), target.pace(), target.profile(), Variant.AS_DESCRIBED).map(Row::summary).orElse(null);
        if (s == null) {
            return new Verdict(target, "—", Result.NOT_PLAYED, false);
        }
        return switch (target.measure()) {
            case "firstAttemptPct" -> judge(target, s.firstAttempt(), s.firstAttempt().percent());
            case "bossAttempts" -> judge(target, s.attempts(), s.attempts().number());
            case "creepDeaths" -> judge(target, s.creepDeaths(), s.creepDeaths().number());
            case "bossTurns" -> judge(target, s.bossTurns(), s.bossTurns().middle(0));
            case "levelAtBoss" -> judge(target, s.level(), s.level().middle(0));
            case "creepTurnsOverall" -> judge(target, s.creepTurnsOverall(), s.creepTurnsOverall().middle(0));
            case "minutes" -> judge(target, s.minutes().middle(), s.minutes().middle().middle(1));
            case "creepTurns" -> judgeEach(target, s.creepTurns().values());
            default -> throw new IllegalArgumentException("unknown measure " + target.measure());
        };
    }

    private static Verdict judge(Target target, Interval measured, String words) {
        boolean close = target.min() != null && measured.straddles(target.min())
                || target.max() != null && measured.straddles(target.max());
        return new Verdict(target, words, result(target, measured), close);
    }

    /** Every creep has to be in the band, so the worst one decides. */
    private static Verdict judgeEach(Target target, Collection<Spread> creeps) {
        List<Verdict> each = creeps.stream().map(turns -> judge(target, turns.middle(), "")).toList();
        DoubleSummaryStatistics medians = creeps.stream().mapToDouble(Spread::median).summaryStatistics();
        return new Verdict(target, whole(medians.getMin()) + "–" + whole(medians.getMax()),
                each.stream().map(Verdict::result).max(Comparator.naturalOrder()).orElseThrow(),
                each.stream().anyMatch(Verdict::close));
    }

    private static Result result(Target target, Interval measured) {
        double min = target.min() == null ? Double.NEGATIVE_INFINITY : target.min();
        double max = target.max() == null ? Double.POSITIVE_INFINITY : target.max();
        if (measured.value() >= min && measured.value() <= max) {
            return Result.HIT;
        }
        return measured.high() < min || measured.low() > max ? Result.MISSED : Result.WITHIN_ERROR;
    }

    private static String band(Target target) {
        if (target.min() == null) {
            return "≤ " + plain(target.max());
        }
        if (target.max() == null) {
            return "≥ " + plain(target.min());
        }
        return target.min().equals(target.max()) ? plain(target.min()) : plain(target.min()) + "–" + plain(target.max());
    }

    // ---------------------------------------------------------------------
    // Markdown
    // ---------------------------------------------------------------------

    String markdown() {
        List<String> out = new ArrayList<>();
        String build = route.builds().keySet().iterator().next();
        String firstPace = route.paces().keySet().iterator().next();
        String firstProfile = profiles.keySet().iterator().next();
        out.add("# Balance: " + route.region());
        out.add(seeds() + " seeds per row. Ranges in brackets hold the true value with 95 % confidence.");

        find(build, firstPace, firstProfile, Variant.AS_DESCRIBED).ifPresent(headline -> {
            out.add("## Headline: " + route.paces().get(firstPace));
            out.add("The " + headline.profile() + " player with the " + route.builds().get(build).about() + " wins "
                    + headline.summary().firstAttempt().percent() + " of first boss fights, at level "
                    + levels(headline.summary()) + ".");
            route.paces().forEach((pace, fights) -> find(build, pace, firstProfile, Variant.AS_DESCRIBED)
                    .filter(row -> row != headline).ifPresent(row -> out.add("- " + fights + ": "
                            + row.summary().firstAttempt().percent() + ", at level " + levels(row.summary()))));
        });
        out.add(paceTable(build));

        if (rows.stream().anyMatch(r -> !r.build().equals(build))) {
            out.add("## The other builds");
            out.add("Boss won at the first attempt, by player.");
            out.add(buildTable(build));
        }
        out.add("## Targets (V2_SPEC §10.3)");
        out.add("A target is missed only when the whole 95 % range lies past its limit. For a median that is the range of the"
                + " middle value.");
        out.add(targetTable());
        out.add("## Creep fights");
        out.add("Turns, median and the value nine in ten stay below, for the " + route.builds().get(build).about() + ", "
                + route.paces().get(firstPace) + ".");
        out.add(creepTable(build, firstPace));
        out.add("## Shards earned after each creep");
        out.add("Median over the first lap.");
        out.add(shardsTable(build, firstPace));
        out.add("## Time");
        out.add(String.format(Locale.ROOT, "Minutes a person needs until the boss has fallen: walking, 2.5 s a battle turn, reading at"
                + " 200 words a minute. The budget is %s minutes, %s with the 15 %% allowed over it.",
                plain(route.budgetMinutes()), one(route.budgetMinutes() * 1.15)));
        out.add(timeTable(build));
        if (rows.stream().anyMatch(r -> r.variant() != Variant.AS_DESCRIBED)) {
            out.add("## How much the assumptions matter");
            out.add("The error rates in tools/balance/profiles.json are assumptions until real players have been measured.");
            out.add(variantTable());
        }
        out.add("## Players");
        out.add(profileTable());
        if (!route.skipped().isEmpty()) {
            out.add("## Left out");
            out.add(route.skipped().stream().map(s -> "- " + s.object() + " (" + s.area() + "): " + s.why())
                    .collect(Collectors.joining("\n")));
        }
        return String.join("\n\n", out) + "\n";
    }

    private String paceTable(String build) {
        List<List<String>> table = new ArrayList<>();
        for (Row row : played(r -> r.build().equals(build) && r.variant() == Variant.AS_DESCRIBED)) {
            Summary s = row.summary();
            table.add(List.of(route.paces().get(row.pace()), row.profile(), s.firstAttempt().percent(), s.attempts().number(),
                    levels(s), whole(s.shards()), s.creepDeaths().number(), whole(s.bossTurns().value()) + " · " + s.bossDraughts()));
        }
        return table(List.of("Fights", "Player", "Boss won at the first attempt", "Attempts", "Level at the boss",
                "Shards earned", "Creep deaths", "First fight: turns · draughts"), table);
    }

    /** The other builds, a line for each pace and the first-attempt wins of each player beside each other. */
    private String buildTable(String headline) {
        List<Row> others = played(r -> !r.build().equals(headline) && r.variant() == Variant.AS_DESCRIBED);
        List<String> players = others.stream().map(Row::profile).distinct().toList();
        List<String> head = new ArrayList<>(List.of("Build", "Fights", "Level at the boss"));
        head.addAll(players);
        List<List<String>> table = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Row row : others) {
            if (!seen.add(row.build() + " " + row.pace())) {
                continue;
            }
            List<String> line = new ArrayList<>(List.of(route.builds().get(row.build()).about(),
                    route.paces().get(row.pace()), levels(row.summary())));
            players.forEach(player -> line.add(find(row.build(), row.pace(), player, Variant.AS_DESCRIBED)
                    .map(r -> r.summary().firstAttempt().percent()).orElse("—")));
            table.add(line);
        }
        return table(head, table);
    }

    private String targetTable() {
        return table(List.of("Target", "Band", "Measured", "Result", "Gates"), verdicts.stream()
                .map(v -> List.of(v.target().what() + " (" + v.target().build() + ", " + v.target().pace() + ", "
                        + v.target().profile() + ")", band(v.target()), v.measured(), v.words(), v.target().gates() ? "yes" : "no"))
                .toList());
    }

    private String creepTable(String build, String pace) {
        List<Row> played = played(r -> r.build().equals(build) && r.pace().equals(pace) && r.variant() == Variant.AS_DESCRIBED);
        Set<String> creeps = new LinkedHashSet<>();
        played.forEach(r -> creeps.addAll(r.summary().creepTurns().keySet()));
        List<String> head = new ArrayList<>(List.of("Creep"));
        played.forEach(r -> head.add(r.profile()));
        List<List<String>> table = new ArrayList<>();
        for (String creep : creeps) {
            List<String> line = new ArrayList<>(List.of(creep));
            played.forEach(r -> {
                Spread turns = r.summary().creepTurns().get(creep);
                line.add(turns == null ? "—" : whole(turns.median()) + " · " + whole(turns.p90()));
            });
            table.add(line);
        }
        return table(head, table);
    }

    private String shardsTable(String build, String pace) {
        List<List<String>> table = new ArrayList<>();
        played(r -> r.build().equals(build) && r.pace().equals(pace) && r.variant() == Variant.AS_DESCRIBED).stream().findFirst()
                .ifPresent(r -> r.summary().shardsAfter().forEach((creep, shards) -> table.add(List.of(creep, String.valueOf(shards)))));
        return table(List.of("After", "Shards"), table);
    }

    private String timeTable(String build) {
        List<List<String>> table = new ArrayList<>();
        for (Row row : played(r -> r.build().equals(build) && r.variant() == Variant.AS_DESCRIBED)) {
            Summary s = row.summary();
            table.add(List.of(route.paces().get(row.pace()), row.profile(), one(s.minutes().median()), one(s.minutes().p90()),
                    one(s.walking()), one(s.fighting()), one(s.reading())));
        }
        return table(List.of("Fights", "Player", "Median", "Nine in ten", "Walking", "Battles", "Reading"), table);
    }

    private String variantTable() {
        List<List<String>> table = new ArrayList<>();
        for (Row row : played(r -> r.variant() != Variant.AS_DESCRIBED)) {
            Optional<Row> usual = find(row.build(), row.pace(), row.profile(), Variant.AS_DESCRIBED);
            table.add(List.of(row.profile() + ", " + row.variant().label, route.paces().get(row.pace()),
                    row.summary().firstAttempt().percent(), usual.map(r -> r.summary().firstAttempt().percent()).orElse("—"),
                    row.summary().attempts().number(), row.summary().creepDeaths().number(),
                    usual.map(r -> r.summary().creepDeaths().number()).orElse("—")));
        }
        return table(List.of("Player", "Fights", "First attempt", "As described", "Attempts", "Creep deaths", "As described"), table);
    }

    private String profileTable() {
        return table(List.of("Player", "Misses a guard", "Drinks below", "Forgets to drink, per turn", "Random attack",
                "Learns from a loss"), profiles.values().stream()
                .filter(p -> rows.stream().anyMatch(r -> r.profile().equals(p.id())))
                .map(p -> List.of(p.id(), plain(p.missesGuardPct()) + " %", plain(p.drinksBelowPct()) + " % HP",
                        plain(p.forgetsDrinkPct()) + " %", plain(p.randomAttackPct()) + " %",
                        plain(p.learnsPct()) + " % fewer missed guards")).toList());
    }

    private static String table(List<String> head, List<List<String>> lines) {
        List<String> out = new ArrayList<>();
        out.add("| " + String.join(" | ", head) + " |");
        out.add("|" + "---|".repeat(head.size()));
        lines.forEach(line -> out.add("| " + String.join(" | ", line) + " |"));
        return String.join("\n", out);
    }

    // ---------------------------------------------------------------------
    // JSON
    // ---------------------------------------------------------------------

    String json(JsonMapper json) {
        ObjectNode root = json.createObjectNode();
        root.put("region", route.region());
        ArrayNode rowNodes = root.putArray("rows");
        for (Row row : rows) {
            Summary s = row.summary();
            ObjectNode node = rowNodes.addObject();
            node.put("build", row.build()).put("pace", row.pace()).put("profile", row.profile())
                    .put("variant", row.variant().name()).put("seeds", s.runs());
            interval(node.putObject("firstAttemptPct"), s.firstAttempt());
            interval(node.putObject("bossAttempts"), s.attempts());
            node.put("neverPct", rounded(s.never())).put("bossTurns", (int) s.bossTurns().value()).put("bossDraughts", s.bossDraughts());
            interval(node.putObject("creepDeaths"), s.creepDeaths());
            ObjectNode levels = node.putObject("levels");
            s.levels().forEach((level, runs) -> levels.put(String.valueOf(level), runs));
            node.put("upgrade", s.upgrade()).put("weapon", s.weapon()).put("shards", rounded(s.shards()))
                    .put("refights", rounded(s.refights())).put("fightsInTheWay", rounded(s.fightsInTheWay()));
            node.putObject("minutes").put("median", rounded(s.minutes().median())).put("p90", rounded(s.minutes().p90()))
                    .put("walking", rounded(s.walking())).put("battles", rounded(s.fighting())).put("reading", rounded(s.reading()));
            ObjectNode creeps = node.putObject("creepTurns");
            s.creepTurns().forEach((creep, turns) ->
                    creeps.putObject(creep).put("median", (int) turns.median()).put("p90", (int) turns.p90()));
            ObjectNode shards = node.putObject("shardsAfter");
            s.shardsAfter().forEach(shards::put);
        }
        ArrayNode targetNodes = root.putArray("targets");
        for (Verdict v : verdicts) {
            targetNodes.addObject().put("what", v.target().what()).put("build", v.target().build()).put("pace", v.target().pace())
                    .put("profile", v.target().profile()).put("band", band(v.target())).put("measured", v.measured())
                    .put("result", v.result().name()).put("closeToTheLimit", v.close()).put("gates", v.target().gates());
        }
        return json.writerWithDefaultPrettyPrinter().writeValueAsString(root).replace("\r\n", "\n") + "\n";
    }

    /** Both forms, named after the region. */
    void write(JsonMapper json, Path folder) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(route.region() + ".md"), markdown());
        Files.writeString(folder.resolve(route.region() + ".json"), json(json));
    }

    private static void interval(ObjectNode node, Interval i) {
        node.put("value", rounded(i.value())).put("low", rounded(i.low())).put("high", rounded(i.high()));
    }

    // ---------------------------------------------------------------------
    // rows and numbers
    // ---------------------------------------------------------------------

    private List<Row> played(Predicate<Row> which) {
        return rows.stream().filter(which).toList();
    }

    private Optional<Row> find(String build, String pace, String profile, Variant variant) {
        return rows.stream().filter(r -> r.build().equals(build) && r.pace().equals(pace) && r.profile().equals(profile)
                && r.variant() == variant).findFirst();
    }

    /** For example "1,000", or "300 to 1,000" when some rows have fewer. */
    private String seeds() {
        IntSummaryStatistics runs = rows.stream().mapToInt(row -> row.summary().runs()).summaryStatistics();
        String most = String.format(Locale.ROOT, "%,d", runs.getMax());
        return runs.getMin() == runs.getMax() ? most : String.format(Locale.ROOT, "%,d to %s", runs.getMin(), most);
    }

    /** The level all runs share, or the share of each: "3 (87 %), 4 (13 %)". */
    private static String levels(Summary s) {
        if (s.levels().size() == 1) {
            return whole(s.level().value());
        }
        return s.levels().entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%d (%.0f %%)", e.getKey(), 100.0 * e.getValue() / s.runs()))
                .collect(Collectors.joining(", "));
    }

    private static String whole(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }

    private static String one(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String plain(double value) {
        return value == Math.rint(value) ? whole(value) : String.valueOf(value);
    }

    private static double rounded(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
