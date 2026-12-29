package com.shardbound.content;

import com.shardbound.battle.BattleContent;
import com.shardbound.battle.BossTemplate;
import com.shardbound.content.ContentProblem.Severity;
import com.shardbound.content.ContentProblem.Stage;
import com.shardbound.cutscene.Cutscene;
import com.shardbound.cutscene.CutsceneValidator;
import com.shardbound.dialogue.DialogueValidator;
import com.shardbound.engine.GameState;
import com.shardbound.world.AreaMap;
import com.shardbound.world.Lantern;
import com.shardbound.world.MapObject;
import com.shardbound.world.MapValidator;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Every check on the content, one method per {@link Stage}. Each returns all the problems of its stage and stops
 * nothing itself: {@link ContentLoader} decides what a problem means. A later stage may rely on the earlier ones
 * having passed.
 */
public final class ContentValidator {

    /** Item types that stack in one slot (as {@code Item.isStackable} says once built). */
    private static final Set<String> STACKING_TYPES = Set.of("CONSUMABLE", "MATERIAL");

    private final RawContent raw;
    private final World world;
    private final BattleContent battle;

    public ContentValidator(RawContent raw, World world, BattleContent battle) {
        this.raw = raw;
        this.world = world;
        this.battle = battle;
    }

    /** The shape of every file: types, enums, required fields. Needs nothing read yet. */
    public static List<ContentProblem> schemas(ContentFiles files) {
        return problems(Stage.SCHEMA, Severity.ERROR, new ContentSchemaValidator().validate(files));
    }

    /** Dialogues: reachability, dead ends, references, flags and quests. */
    public List<ContentProblem> dialogues() {
        Set<String> flagsRead = flagsReadBy(world);
        flagsRead.addAll(engineFlags());
        flagsRead.addAll(litFlags());
        flagsRead.add(GameState.DEATHS);
        Set<String> flagsSet = new HashSet<>(world.start().flags().keySet());
        flagsSet.addAll(engineFlags());
        flagsSet.add(GameState.DEATHS);
        DialogueValidator validator = new DialogueValidator(raw, flagsRead, flagsSet, gateFlagsOf(world));
        validator.validate();
        List<ContentProblem> problems = new ArrayList<>(
                problems(Stage.DIALOGUE, Severity.ERROR, validator.errors()));
        problems.addAll(problems(Stage.DIALOGUE, Severity.WARNING, validator.warnings()));
        return problems;
    }

    /** Maps: structure, references, BFS reachability of every object, and flags that are the engine's alone. */
    public List<ContentProblem> maps() {
        Set<String> dialogueIds = raw.dialogues().stream().map(RawContent.DialogueDef::id).collect(Collectors.toSet());
        Map<String, Boolean> itemsStack = raw.items().stream()
                .collect(Collectors.toMap(RawContent.ItemDef::id, i -> STACKING_TYPES.contains(i.type())));
        List<String> errors = new ArrayList<>(
                new MapValidator(world, dialogueIds, npcIds(), battle.creeps().keySet(), itemsStack,
                        battle.bosses().keySet()).validate());
        errors.addAll(engineFlagsSetByDialogue());
        return problems(Stage.MAPS, Severity.ERROR, errors);
    }

    /** Cutscenes: their steps, and that every boss's intro and epilogue exist. */
    public List<ContentProblem> cutscenes(Map<String, Cutscene> cutscenes) {
        List<String> errors = new ArrayList<>(
                new CutsceneValidator(world, npcIds(), battle.bosses().keySet()).validate(cutscenes));
        for (BossTemplate boss : battle.bosses().values()) {
            for (String id : List.of(boss.introCutscene(), boss.epilogueCutscene())) {
                if (!cutscenes.containsKey(id)) {
                    errors.add("boss " + boss.id() + " names unknown cutscene " + id);
                }
            }
        }
        return problems(Stage.CUTSCENES, Severity.ERROR, errors);
    }

    private static List<ContentProblem> problems(Stage stage, Severity severity, List<String> messages) {
        return messages.stream().map(message -> new ContentProblem(stage, severity, message)).toList();
    }

    private Set<String> npcIds() {
        return raw.npcs().stream().map(RawContent.NpcDef::id).collect(Collectors.toSet());
    }

    /** A chest's flag records it as opened and a boss's defeat flag its fall, so only the engine sets them (P-65, P-67). */
    private Set<String> engineFlags() {
        Set<String> flags = new HashSet<>(MapValidator.chestFlags(world));
        for (BossTemplate boss : battle.bosses().values()) {
            flags.add(boss.defeatFlag());
        }
        return flags;
    }

    /** A Lantern's kindling dialogue sets its flag; the engine reads it to know the Lantern is lit (P-61). */
    private Set<String> litFlags() {
        return world.areas().keySet().stream().flatMap(area -> world.lanternsIn(area).stream()).map(Lantern::litFlag)
                .collect(Collectors.toSet());
    }

    private List<String> engineFlagsSetByDialogue() {
        Set<String> engineFlags = engineFlags();
        return raw.choices().stream()
                .flatMap(c -> c.effects().stream()
                        .filter(r -> "SET_FLAG".equals(r.type()) && engineFlags.contains(r.key()))
                        .map(r -> "Choice " + c.id() + " sets engine flag " + r.key() + "; only the engine may"))
                .toList();
    }

    /** Flags the world reads: map objects' showIf/hideIf, gates and light states. */
    private static Set<String> flagsReadBy(World world) {
        Set<String> flags = new HashSet<>();
        for (AreaMap map : world.maps().values()) {
            for (MapObject o : map.objects()) {
                for (String key : List.of("showIf", "hideIf")) {
                    if (o.property(key) != null) {
                        flags.add(o.property(key));
                    }
                }
            }
        }
        for (World.Edge edge : world.edges()) {
            if (edge.gateFlag() != null) {
                flags.add(edge.gateFlag());
            }
        }
        for (World.Region region : world.regions().values()) {
            for (World.LightState state : region.lightStates()) {
                if (state.flag() != null) {
                    flags.add(state.flag());
                }
            }
        }
        return flags;
    }

    /** Flags that open or close a way: obstacles' showIf/hideIf and edge gates (P-45). */
    private static Set<String> gateFlagsOf(World world) {
        Set<String> flags = new HashSet<>();
        for (AreaMap map : world.maps().values()) {
            for (MapObject o : map.objectsOf(ObjectType.OBSTACLE)) {
                for (String key : List.of("showIf", "hideIf")) {
                    if (o.property(key) != null) {
                        flags.add(o.property(key));
                    }
                }
            }
        }
        for (World.Edge edge : world.edges()) {
            if (edge.gateFlag() != null) {
                flags.add(edge.gateFlag());
            }
        }
        return flags;
    }
}
