package com.shardbound.tools.content;

import com.shardbound.battle.BattleContent;
import com.shardbound.content.BattleContentReader;
import com.shardbound.content.ContentAssembler;
import com.shardbound.content.ContentFiles;
import com.shardbound.content.ContentProblem;
import com.shardbound.content.ContentProblem.Severity;
import com.shardbound.content.ContentProblem.Stage;
import com.shardbound.content.ContentValidator;
import com.shardbound.content.CutsceneReader;
import com.shardbound.content.GameContent;
import com.shardbound.content.JsonContentReader;
import com.shardbound.content.RawContent;
import com.shardbound.content.WorldReader;
import com.shardbound.exception.ContentValidationException;
import com.shardbound.tools.content.ContentPlaces.Place;
import com.shardbound.tools.content.StoryReach.Kind;
import com.shardbound.tools.content.StoryReach.Missing;
import com.shardbound.world.World;
import com.shardbound.world.WorldRules;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * Checks the content the way an author needs it (P-80): every problem of every stage that can run, each with its
 * file and line, where the server stops at the first failing stage. On top of the startup checks it looks for
 * dialogues that trap the player and for content no player can reach ({@link StoryReach}), except what is
 * parked on purpose.
 */
final class ContentCheck {

    /** What a check found: the problems in file order, and which checks could not run and why. */
    record Report(List<Finding> findings, List<String> skipped) {

        boolean passed() {
            return findings.stream().noneMatch(Finding::isError);
        }

        List<Finding> errors() {
            return findings.stream().filter(Finding::isError).toList();
        }
    }

    /** What the files hold once read. */
    private record Loaded(RawContent raw, World world, WorldRules rules, BattleContent battle) { }

    private final ContentFiles files;
    private final ParkedContent parked;
    private final ContentPlaces places;
    private final Set<Finding> findings = new TreeSet<>();
    private final List<String> skipped = new ArrayList<>();

    private ContentCheck(JsonMapper json, ContentFiles files, ParkedContent parked) {
        this.files = files;
        this.parked = parked;
        this.places = new ContentPlaces(json, files);
    }

    static Report run(JsonMapper json, ContentFiles files, ParkedContent parked) {
        ContentCheck check = new ContentCheck(json, files, parked);
        check.run();
        return new Report(List.copyOf(check.findings), List.copyOf(check.skipped));
    }

    private void run() {
        boolean shaped = stage(() -> ContentValidator.schemas(files));
        Loaded loaded = attempt(Stage.SCHEMA, shaped, "everything after the schemas", this::load);
        if (loaded == null) {
            return;
        }
        ContentValidator validator = new ContentValidator(loaded.raw(), loaded.world(), loaded.battle());
        boolean told = stage(validator::dialogues);
        checkDialogues(loaded.raw());
        boolean mapped = stage(validator::maps);
        boolean sound = shaped && told && mapped;
        GameContent content = attempt(Stage.CUTSCENES, sound, "cutscenes and quest order", () -> assemble(loaded));
        if (content != null) {
            stage(() -> validator.cutscenes(content.cutscenes()));
        }
        if (sound) {
            checkReach(loaded);
        } else {
            skipped.add("what players can reach: fix the errors above first");
        }
    }

    /** Runs a stage of the startup checks; true if it found no error. */
    private boolean stage(Supplier<List<ContentProblem>> checks) {
        List<ContentProblem> problems = checks.get();
        problems.stream().filter(p -> p.isError() || !isParkedFlag(p.message())).forEach(p ->
                report(places.of(p.stage(), p.message()), p.severity(), p.message()));
        return problems.stream().noneMatch(ContentProblem::isError);
    }

    /** A warning about a flag that waits for a later phase says nothing new. */
    private boolean isParkedFlag(String message) {
        return parked.parked().stream()
                .anyMatch(p -> p.kind() == Kind.FLAG && message.startsWith("Flag " + p.id() + " "));
    }

    /**
     * Reads or builds something from the files. A failure is a problem of its own when all before it was sound;
     * otherwise it only follows from what is already reported, and what depends on it is skipped.
     */
    private <T> @Nullable T attempt(Stage stage, boolean sound, String what, Supplier<T> step) {
        try {
            return step.get();
        } catch (RuntimeException e) {
            if (!sound) {
                skipped.add(what + ": fix the errors above first");
            } else if (e instanceof ContentValidationException c && !c.problems().isEmpty()) {
                c.problems().forEach(message -> report(places.of(stage, message), Severity.ERROR, message));
            } else {
                String message = e instanceof ContentValidationException ? e.getMessage() : e.toString();
                report(places.of(stage, message), Severity.ERROR, message);
            }
            return null;
        }
    }

    private Loaded load() {
        RawContent raw = new JsonContentReader(files).read();
        WorldReader worldReader = new WorldReader(files);
        return new Loaded(raw, worldReader.readWorld(), worldReader.readRules(),
                new BattleContentReader(files).readBattle());
    }

    private GameContent assemble(Loaded loaded) {
        BattleContentReader battleReader = new BattleContentReader(files);
        GameContent content = new ContentAssembler().assemble(loaded.raw(), loaded.world(), loaded.rules(),
                loaded.battle(), battleReader.readProgression(), battleReader.readGear(),
                new CutsceneReader().read(files));
        content.prepareForPlay();
        return content;
    }

    private void checkDialogues(RawContent raw) {
        for (RawContent.NodeDef node : TrappedNodes.in(raw)) {
            report(places.node(node.id()), Severity.ERROR,
                    "node " + node.id() + ": no way out; every path from it leads back into the same nodes");
        }
        new ChoiceCover(raw, places, (place, message) -> report(place, Severity.ERROR, message)).check();
    }

    private void checkReach(Loaded loaded) {
        List<Missing> missing = new StoryReach(loaded.raw(), loaded.world(), loaded.battle(),
                loaded.rules().interactRange()).missing();
        Set<Missing> waiting = parked.parked();
        for (Missing m : missing) {
            if (!waiting.contains(m)) {
                report(placeOf(m, loaded.world()), Severity.ERROR, describe(m));
            }
        }
        Set<Missing> reached = new HashSet<>(waiting);
        missing.forEach(reached::remove);
        for (Missing m : reached) {
            report(new Place(parked.file(), parked.lineOf(m)), Severity.ERROR, kind(m) + " " + m.id()
                    + " is parked, but it can be reached or does not exist; take it off the list");
        }
    }

    private Place placeOf(Missing m, World world) {
        return switch (m.kind()) {
            case OBJECT -> places.object(world.mapOf(m.id().substring(0, m.id().indexOf('/'))).key(),
                    m.id().substring(m.id().indexOf('/') + 1));
            case DIALOGUE -> places.dialogue(m.id());
            case NODE -> places.node(m.id());
            case FLAG -> places.flag(m.id());
            case AREA, ITEM, QUEST -> places.thing(m.id());
        };
    }

    private static String kind(Missing m) {
        return m.kind().name().toLowerCase(Locale.ROOT);
    }

    private static String describe(Missing m) {
        return kind(m) + " " + m.id() + switch (m.kind()) {
            case FLAG -> ": the story reads it, but no player can ever set it";
            case ITEM -> ": no player can ever get it";
            case QUEST -> ": no player can ever start it";
            default -> ": no player can ever reach it";
        };
    }

    private void report(Place place, Severity severity, String message) {
        findings.add(new Finding(place.file(), place.line(), severity, message));
    }
}
