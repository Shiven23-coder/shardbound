package com.shardbound.tools.sim;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.shardbound.progression.Attribute;
import com.shardbound.world.AreaMap;
import com.shardbound.world.MapObject;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * How a region is played (P-78), from tools/balance/regions/: the steps, who plays them and how thoroughly, what is
 * left out and why, and V2_SPEC §10.3's targets. What the steps meet (levels, chests, costs) always comes from the
 * content; {@link #problems} compares the two, so a new creep or chest cannot be forgotten.
 */
record RegionRoute(String region, int targetLevel, double budgetMinutes, Map<String, Build> builds,
                   Map<String, String> paces, List<Step> steps, List<Skipped> skipped, List<Target> targets) {

    static final Path FOLDER = Path.of("../tools/balance/regions");
    private static final String SCHEMA = "route.schema.json";

    /** One thing the player does; only the listed builds and paces do it, everybody when the list is empty. */
    sealed interface Step {
        For who();
    }

    record For(Set<String> builds, Set<String> paces) {
        boolean includes(String build, String pace) {
            return (builds.isEmpty() || builds.contains(build)) && (paces.isEmpty() || paces.contains(pace));
        }
    }

    record Go(For who, String area) implements Step { }

    /** {@code target} is empty for the dialogue already open. */
    record Talk(For who, String target, List<String> choices) implements Step { }

    record Fight(For who, String creep) implements Step { }

    record Open(For who, String chest) implements Step { }

    record Rest(For who, String lantern) implements Step { }

    record Temper(For who, String smith, List<String> choices) implements Step { }

    record Boss(For who, String trigger) implements Step { }

    record GrantUpgrade(For who, int upgrade) implements Step { }

    /** Stops as soon as the level or the upgrade is reached; the other one is 0. */
    record Repeat(For who, List<Step> steps, int untilLevel, int untilUpgrade) implements Step { }

    record Skipped(String area, String object, String why) { }

    /** A band of §10.3; {@code min} or {@code max} may be missing. Only a gating one can fail the build. */
    record Target(String what, String measure, String build, String pace, String profile, @Nullable Double min,
                  @Nullable Double max, boolean gates) { }

    // ---------------------------------------------------------------------
    // reading
    // ---------------------------------------------------------------------

    /** The regions that have a route, by name. */
    static List<String> regions() {
        try (Stream<Path> files = Files.list(FOLDER)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(file -> file.endsWith(".json") && !file.equals(SCHEMA))
                    .map(file -> file.substring(0, file.length() - ".json".length())).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Reads and validates a region's route. */
    static RegionRoute read(JsonMapper json, String region) {
        try {
            return parse(json, Files.readString(FOLDER.resolve(region + ".json")));
        } catch (IOException e) {
            throw new UncheckedIOException("There is no route for " + region, e);
        }
    }

    static RegionRoute parse(JsonMapper json, String text) {
        JsonNode root = json.readTree(text);
        List<String> errors = schema().validate(root).stream()
                .map(e -> e.getInstanceLocation() + ": " + e.getMessage()).toList();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("The route does not fit route.schema.json:\n" + String.join("\n", errors));
        }
        int targetLevel = root.get("targetLevel").asInt();
        Map<String, Build> builds = new LinkedHashMap<>();
        root.get("builds").properties().forEach(e -> builds.put(e.getKey(), build(e.getKey(), e.getValue())));
        Map<String, String> paces = new LinkedHashMap<>();
        root.get("paces").properties().forEach(e -> paces.put(e.getKey(), e.getValue().asString()));
        List<Skipped> skipped = new ArrayList<>();
        root.get("skipped").forEach(s -> skipped.add(new Skipped(s.get("area").asString(), s.get("object").asString(),
                s.get("why").asString())));
        List<Target> targets = new ArrayList<>();
        root.get("targets").forEach(t -> targets.add(new Target(t.get("what").asString(), t.get("measure").asString(),
                t.get("build").asString(), t.get("pace").asString(), t.get("profile").asString(),
                number(t, "min"), number(t, "max"), t.get("gates").asBoolean())));
        return new RegionRoute(root.get("region").asString(), targetLevel, root.get("budgetMinutes").asDouble(), builds,
                paces, steps(root.get("steps")), skipped, targets);
    }

    private static Schema schema() {
        try {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(Files.readString(FOLDER.resolve(SCHEMA)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable Double number(JsonNode node, String name) {
        return node.has(name) ? node.get(name).asDouble() : null;
    }

    private static Build build(String id, JsonNode b) {
        List<Attribute> raises = new ArrayList<>();
        b.get("raises").forEach(a -> raises.add(Attribute.valueOf(a.asString())));
        return new Build(id, b.get("about").asString(), raises, b.has("weapon") ? b.get("weapon").asString() : null,
                b.path("maxLevel").asInt(Integer.MAX_VALUE), b.path("saveForUpgrade").asInt(0));
    }

    private static List<Step> steps(JsonNode array) {
        List<Step> steps = new ArrayList<>();
        array.forEach(s -> steps.add(step(s)));
        return List.copyOf(steps);
    }

    private static Step step(JsonNode s) {
        For who = new For(Set.copyOf(texts(s.path("builds"))), Set.copyOf(texts(s.path("paces"))));
        String kind = List.of("go", "talk", "fight", "open", "rest", "temper", "boss", "grantUpgrade", "repeat").stream()
                .filter(s::has).findFirst().orElseThrow();
        JsonNode what = s.get(kind);
        return switch (kind) {
            case "go" -> new Go(who, what.asString());
            case "talk" -> new Talk(who, what.asString(), texts(s.get("choices")));
            case "fight" -> new Fight(who, what.asString());
            case "open" -> new Open(who, what.asString());
            case "rest" -> new Rest(who, what.asString());
            case "temper" -> new Temper(who, what.asString(), texts(s.get("choices")));
            case "boss" -> new Boss(who, what.asString());
            case "grantUpgrade" -> new GrantUpgrade(who, what.asInt());
            default -> new Repeat(who, steps(what), s.path("untilLevel").asInt(0), s.path("untilUpgrade").asInt(0));
        };
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(t -> texts.add(t.asString()));
        return texts;
    }

    /** Whether a build can play a pace: not when it repeats steps until a level or an upgrade the build does not go for. */
    boolean plays(Build build, String pace) {
        return steps.stream().filter(step -> step.who().includes(build.id(), pace))
                .filter(Repeat.class::isInstance).map(Repeat.class::cast)
                .allMatch(r -> r.untilLevel() <= build.maxLevel() && r.untilUpgrade() <= build.saveForUpgrade());
    }

    // ---------------------------------------------------------------------
    // checking against the content
    // ---------------------------------------------------------------------

    /**
     * What does not fit the content: names that are not on the map where the step uses them, unknown builds, paces
     * or profiles, and every creep, chest, Lantern and boss of the region that is neither played nor skipped.
     */
    List<String> problems(World world, Set<String> profiles) {
        List<String> problems = new ArrayList<>();
        Set<String> played = new HashSet<>();
        walk(steps, world.start().area(), world, played, problems);
        for (Skipped s : skipped) {
            require(world, s.area(), s.object(), "skipped", problems);
            if (!played.add(s.area() + "/" + s.object())) {
                problems.add("skipped: " + s.object() + " in " + s.area() + " is on the route");
            }
        }
        for (World.Area area : world.areas().values().stream().sorted((a, b) -> a.id().compareTo(b.id())).toList()) {
            if (!area.region().equals(region) || area.map() == null) {
                continue;
            }
            AreaMap map = world.mapOf(area.id());
            for (MapObject o : map.objects()) {
                if (mustBePlayed(o) && !played.contains(area.id() + "/" + o.name())) {
                    problems.add("the route leaves out the " + o.type().name().toLowerCase().replace('_', ' ') + " " + o.name()
                            + " in " + area.id() + ": play it or add it to skipped with the reason");
                }
            }
        }
        for (Target t : targets) {
            known(builds.keySet(), t.build(), "build", "target \"" + t.what() + "\"", problems);
            known(paces.keySet(), t.pace(), "pace", "target \"" + t.what() + "\"", problems);
            known(profiles, t.profile(), "profile", "target \"" + t.what() + "\"", problems);
            if (builds.containsKey(t.build()) && !plays(builds.get(t.build()), t.pace())) {
                problems.add("target \"" + t.what() + "\": the build " + t.build() + " does not play the pace " + t.pace());
            }
        }
        return problems;
    }

    /** A boss is played through its trigger. */
    private static boolean mustBePlayed(MapObject o) {
        return o.type() == ObjectType.CREEP_SPAWN || o.type() == ObjectType.CHEST || o.type() == ObjectType.LANTERN
                || o.type() == ObjectType.TRIGGER && o.property("boss") != null;
    }

    /** Follows the steps from area to area; returns where they end. */
    private String walk(List<Step> steps, String start, World world, Set<String> played, List<String> problems) {
        String area = start;
        for (Step step : steps) {
            step.who().builds().forEach(b -> known(builds.keySet(), b, "build", "a step", problems));
            step.who().paces().forEach(p -> known(paces.keySet(), p, "pace", "a step", problems));
            String object = switch (step) {
                case Go go -> {
                    if (!world.areas().containsKey(go.area())) {
                        problems.add("go: there is no area " + go.area());
                    } else {
                        area = go.area();
                    }
                    yield "";
                }
                case Repeat repeat -> {
                    area = walk(repeat.steps(), area, world, played, problems);
                    yield "";
                }
                case Talk talk -> talk.target();
                case Fight fight -> fight.creep();
                case Open open -> open.chest();
                case Rest rest -> rest.lantern();
                case Temper temper -> temper.smith();
                case Boss boss -> boss.trigger();
                case GrantUpgrade ignored -> "";
            };
            if (!object.isEmpty()) {
                require(world, area, object, step.getClass().getSimpleName().toLowerCase(), problems);
                played.add(area + "/" + object);
            }
        }
        return area;
    }

    private static void require(World world, String area, String object, String step, List<String> problems) {
        if (world.maps().get(area) == null || world.mapOf(area).object(object).isEmpty()) {
            problems.add(step + ": there is no " + object + " in " + area);
        }
    }

    private static void known(Set<String> names, String name, String what, String where, List<String> problems) {
        if (!names.contains(name)) {
            problems.add(where + ": there is no " + what + " " + name);
        }
    }
}
