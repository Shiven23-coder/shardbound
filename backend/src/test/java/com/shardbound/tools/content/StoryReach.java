package com.shardbound.tools.content;

import com.shardbound.battle.BattleContent;
import com.shardbound.battle.BossTemplate;
import com.shardbound.battle.CreepTemplate;
import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.ChoiceDef;
import com.shardbound.content.RawContent.DialogueDef;
import com.shardbound.content.RawContent.EncounterDef;
import com.shardbound.content.RawContent.EndingDef;
import com.shardbound.content.RawContent.EntryDef;
import com.shardbound.content.RawContent.NodeDef;
import com.shardbound.content.RawContent.QuestDef;
import com.shardbound.content.RawContent.RuleDef;
import com.shardbound.engine.GameEngine;
import com.shardbound.engine.GameState;
import com.shardbound.quest.QuestStatus;
import com.shardbound.world.AreaMap;
import com.shardbound.world.Chest;
import com.shardbound.world.CollisionGrid;
import com.shardbound.world.CreepSpawn;
import com.shardbound.world.Lantern;
import com.shardbound.world.MapObject;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * What a player can ever reach, from the start: it repeatedly adds the areas that can be walked to, the objects
 * within reach, the dialogues they open, and what those give and set, until nothing new turns up. A gate, an
 * obstacle or a locked choice stays closed until something reachable can open it.
 *
 * <p>It forgets nothing: once a flag can be 1 it can be 1 for every later question, whatever else the player did.
 * So it may call something reachable that no single game reaches, but what it calls unreachable truly is.
 */
final class StoryReach {

    /** Something no player reaches. */
    record Missing(Kind kind, String id) { }

    enum Kind { AREA, OBJECT, DIALOGUE, NODE, FLAG, ITEM, QUEST }

    private final RawContent raw;
    private final World world;
    private final BattleContent battle;
    private final int interactRange;

    private final Map<String, NodeDef> nodesById;
    private final Map<String, DialogueDef> dialoguesById;
    private final Map<String, List<ChoiceDef>> choicesByNode;

    private final Map<String, Set<String>> arrivals = new HashMap<>();      // area → spawn points reached
    private final Set<String> objects = new HashSet<>();                    // area/object
    private final Set<String> dialogues = new HashSet<>();
    private final Set<String> nodes = new HashSet<>();
    private final Set<String> items = new HashSet<>();
    private final Map<String, Set<Integer>> flags = new HashMap<>();
    private final Set<String> countingFlags = new HashSet<>();              // can be any number from 0
    private final Map<String, Set<QuestStatus>> quests = new HashMap<>();
    private final Set<String> standingUp = new HashSet<>();
    private final Set<String> standingDown = new HashSet<>();
    private boolean grew;

    StoryReach(RawContent raw, World world, BattleContent battle, int interactRange) {
        this.raw = raw;
        this.world = world;
        this.battle = battle;
        this.interactRange = interactRange;
        this.nodesById = raw.nodes().stream().collect(Collectors.toMap(NodeDef::id, n -> n));
        this.dialoguesById = raw.dialogues().stream().collect(Collectors.toMap(DialogueDef::id, d -> d));
        this.choicesByNode = raw.choices().stream().collect(Collectors.groupingBy(ChoiceDef::fromNode));
    }

    /** Everything no player reaches, in content order. */
    List<Missing> missing() {
        start();
        do {
            grew = false;
            Map.copyOf(arrivals).keySet().forEach(this::explore);
            Set.copyOf(dialogues).forEach(this::open);
            Set.copyOf(nodes).forEach(this::enter);
            unlockQuests();
        } while (grew);
        return collectMissing();
    }

    private void start() {
        World.Start start = world.start();
        start.flags().forEach((flag, value) -> flags.put(flag, new HashSet<>(Set.of(value))));
        add(items, start.kit().weapon());
        start.kit().bag().keySet().forEach(item -> add(items, item));
        for (QuestDef quest : raw.quests()) {
            quests.put(quest.id(), EnumSet.of(quest.prereqs().isEmpty() ? QuestStatus.AVAILABLE : QuestStatus.LOCKED));
        }
        arriveAt(start.area(), start.spawn());
        add(dialogues, start.dialogue());
    }

    // ---------------------------------------------------------------------
    // the world
    // ---------------------------------------------------------------------

    private void arriveAt(String area, String spawn) {
        if (arrivals.computeIfAbsent(area, a -> new HashSet<>()).add(spawn)) {
            grew = true;
        }
    }

    /** Walks an area from every arrival, around what always stands in the way, and uses all it comes to. */
    private void explore(String area) {
        AreaMap map = world.mapOf(area);
        List<MapObject> inTheWay = map.objects().stream()
                .filter(o -> o.type() == ObjectType.NPC || o.type() == ObjectType.OBSTACLE || o.type() == ObjectType.BOSS
                        || o.type() == ObjectType.CHEST && !Chest.isCache(o))
                .filter(o -> !canBeAbsent(o)).toList();
        CollisionGrid grid = map.collisionWith(o -> false).blocking(inTheWay);
        BitSet reached = new BitSet();
        for (String spawn : arrivals.get(area)) {
            map.spawn(spawn).ifPresent(s -> reached.or(grid.reachableFrom(s.x(), s.y())));
        }
        for (MapObject o : map.objects()) {
            if (canBePresent(o) && comesWithin(map, reached, o, reachOf(o)) && !opensAfter(area, o)) {
                add(objects, area + "/" + o.name());
                use(area, o);
            }
        }
    }

    private boolean canBePresent(MapObject o) {
        return (o.property("showIf") == null || canBeSet(o.property("showIf")))
                && (o.property("hideIf") == null || canBe(o.property("hideIf"), 0));
    }

    private boolean canBeAbsent(MapObject o) {
        return o.property("showIf") != null && canBe(o.property("showIf"), 0)
                || o.property("hideIf") != null && canBeSet(o.property("hideIf"));
    }

    /** How near the player must come: onto an exit or a trigger, into a creep's sight, else within arm's reach. */
    private int reachOf(MapObject o) {
        return switch (o.type()) {
            case EXIT, TRIGGER -> 0;
            case CREEP_SPAWN -> CreepSpawn.of(o).aggroRadius();
            default -> interactRange;
        };
    }

    private static boolean comesWithin(AreaMap map, BitSet reached, MapObject o, int distance) {
        return reached.stream().anyMatch(cell -> o.distanceTo(cell % map.width(), cell / map.width()) <= distance);
    }

    /** An exit whose gate nothing reachable opens is not a way out yet. */
    private boolean opensAfter(String area, MapObject o) {
        if (o.type() != ObjectType.EXIT) {
            return false;
        }
        World.Edge edge = world.edgeBetween(area, o.property("toArea")).orElseThrow();
        return edge.gateFlag() != null && !canBeSet(edge.gateFlag());
    }

    private void use(String area, MapObject o) {
        switch (o.type()) {
            case EXIT -> arriveAt(o.property("toArea"), o.property("toSpawn"));
            case NPC, INTERACT, OBSTACLE, LANTERN -> add(dialogues, o.property("dialogue"));
            case TRIGGER -> {
                if (o.property("boss") == null) {
                    add(dialogues, o.property("dialogue"));
                } else {
                    fight(battle.bosses().get(o.property("boss")));
                }
            }
            case CHEST -> {
                Chest chest = Chest.of(area, o);
                add(items, chest.item());
                if (chest.fallbackItem() != null) {
                    add(items, chest.fallbackItem());
                }
                setFlag(chest.flag(), 1);
            }
            case CREEP_SPAWN -> fight(CreepSpawn.of(o).template());
            default -> { }
        }
    }

    private void fight(BossTemplate boss) {
        setFlag(GameEngine.seenFlag(boss.introCutscene()), 1);
        setFlag(GameEngine.seenFlag(boss.epilogueCutscene()), 1);
        setFlag(boss.defeatFlag(), 1);
        add(countingFlags, GameState.DEATHS);
        add(items, boss.rewardItem());
        if (boss.rewardMaterial() != null) {
            add(items, boss.rewardMaterial().itemId());
        }
    }

    private void fight(String creep) {
        battle.creeps().get(creep).drops().stream().map(CreepTemplate.Drop::itemId).forEach(item -> add(items, item));
        add(countingFlags, GameState.DEATHS);
    }

    // ---------------------------------------------------------------------
    // the story
    // ---------------------------------------------------------------------

    private void open(String dialogueId) {
        DialogueDef dialogue = dialoguesById.get(dialogueId);
        add(nodes, dialogue.start());
        for (EntryDef entry : dialogue.entries()) {
            if (canPass(entry.conditions())) {
                add(nodes, entry.node());
            }
        }
    }

    private void enter(String nodeId) {
        NodeDef node = nodesById.get(nodeId);
        switch (node.type()) {
            case "COMBAT" -> {
                EncounterDef encounter = raw.encounters().stream().filter(e -> e.id().equals(node.encounterId()))
                        .findFirst().orElseThrow();
                battle.creeps().get(encounter.creepId()).drops().forEach(drop -> add(items, drop.itemId()));
                add(nodes, node.winNode());
                add(nodes, node.loseNode());
                if (node.fleeNode() != null) {
                    add(nodes, node.fleeNode());
                }
            }
            case "RESOLVER" -> raw.endings().stream()
                    .filter(e -> e.viaResolver() && canPass(e.conditions())).map(EndingDef::nodeId)
                    .forEach(ending -> add(nodes, ending));
            default -> {
                for (ChoiceDef choice : choicesByNode.getOrDefault(nodeId, List.of())) {
                    if (canPass(choice.conditions())) {
                        choice.effects().forEach(this::apply);
                        if (choice.toNode() != null) {
                            add(nodes, choice.toNode());
                        }
                    }
                }
            }
        }
    }

    private void apply(RuleDef effect) {
        switch (effect.type()) {
            case "SET_FLAG" -> setFlag(effect.key(), effect.value());
            case "GIVE_ITEM" -> add(items, effect.key());
            case "REP", "AFFINITY" -> add(effect.value() > 0 ? standingUp : standingDown, effect.type() + effect.key());
            case "START_QUEST" -> moveQuest(effect.key(), QuestStatus.AVAILABLE, QuestStatus.ACTIVE);
            case "FAIL_QUEST" -> moveQuest(effect.key(), QuestStatus.ACTIVE, QuestStatus.FAILED);
            case "COMPLETE_QUEST" -> moveQuest(effect.key(), QuestStatus.ACTIVE, QuestStatus.COMPLETED);
            default -> { }
        }
    }

    private void moveQuest(String questId, QuestStatus from, QuestStatus to) {
        if (quests.get(questId).contains(from)) {
            add(quests.get(questId), to);
        }
    }

    private void unlockQuests() {
        for (QuestDef quest : raw.quests()) {
            if (quest.prereqs().stream().allMatch(p -> quests.get(p).contains(QuestStatus.COMPLETED))) {
                add(quests.get(quest.id()), QuestStatus.AVAILABLE);
            }
            if (quest.rewardItem() != null && quests.get(quest.id()).contains(QuestStatus.COMPLETED)) {
                add(items, quest.rewardItem());
            }
        }
    }

    // ---------------------------------------------------------------------
    // what can be
    // ---------------------------------------------------------------------

    private <T> void add(Set<T> known, T value) {
        if (known.add(value)) {
            grew = true;
        }
    }

    private void setFlag(String flag, int value) {
        add(valuesOf(flag), value);
    }

    /** A flag holds 0 until something sets it, unless the start does. */
    private Set<Integer> valuesOf(String flag) {
        return flags.computeIfAbsent(flag, f -> new HashSet<>(Set.of(0)));
    }

    private boolean canBe(String flag, int value) {
        return countingFlags.contains(flag) && value >= 0 || valuesOf(flag).contains(value);
    }

    private boolean canBeSet(String flag) {
        return countingFlags.contains(flag) || valuesOf(flag).stream().anyMatch(value -> value != 0);
    }

    private boolean canPass(List<RuleDef> conditions) {
        return Rules.pass(conditions, this::canHold);
    }

    private boolean canHold(RuleDef row) {
        return switch (row.type()) {
            case "FLAG" -> countingFlags.contains(row.key()) ? someCountHolds(row)
                    : valuesOf(row.key()).stream().anyMatch(value -> Rules.compare(row, value));
            case "ITEM" -> items.contains(row.key()) ? someCountHolds(row) : Rules.compare(row, 0);
            case "QUEST" -> quests.get(row.key()).stream().anyMatch(status -> Rules.compare(row, status.ordinal()));
            case "REP", "AFFINITY" -> Rules.compare(row, 0)
                    || standingUp.contains(row.type() + row.key()) && holdsFrom(row, 0)
                    || standingDown.contains(row.type() + row.key()) && holdsBelow(row);
            default -> true;                                    // a level, gold or HP: play can bring any
        };
    }

    /** Whether the condition holds for some number from 0 up: those around the one it compares with decide it. */
    private static boolean someCountHolds(RuleDef row) {
        return holdsFrom(row, 0);
    }

    private static boolean holdsFrom(RuleDef row, int least) {
        return List.of(least, row.value() - 1, row.value(), row.value() + 1).stream()
                .anyMatch(value -> value >= least && Rules.compare(row, value));
    }

    private static boolean holdsBelow(RuleDef row) {
        return List.of(-1, row.value() - 1, row.value()).stream().anyMatch(v -> v < 0 && Rules.compare(row, v));
    }

    // ---------------------------------------------------------------------
    // what is left
    // ---------------------------------------------------------------------

    private List<Missing> collectMissing() {
        List<Missing> missing = new ArrayList<>();
        for (String area : new TreeSet<>(world.maps().keySet())) {
            if (!arrivals.containsKey(area)) {
                missing.add(new Missing(Kind.AREA, area));
                continue;
            }
            world.mapOf(area).objects().stream().filter(StoryReach::matters).map(o -> area + "/" + o.name())
                    .filter(o -> !objects.contains(o)).forEach(o -> missing.add(new Missing(Kind.OBJECT, o)));
        }
        Set<String> heard = dialoguesHeard();
        for (DialogueDef dialogue : raw.dialogues()) {
            if (!heard.contains(dialogue.id())) {
                missing.add(new Missing(Kind.DIALOGUE, dialogue.id()));
            }
        }
        for (NodeDef node : raw.nodes()) {
            if (heard.contains(node.dialogueId()) && !nodes.contains(node.id())) {
                missing.add(new Missing(Kind.NODE, node.id()));
            }
        }
        for (String flag : flagsRead()) {
            if (!flag.startsWith("_") && !canBeSet(flag)) {
                missing.add(new Missing(Kind.FLAG, flag));
            }
        }
        raw.items().stream().map(RawContent.ItemDef::id).filter(id -> !items.contains(id))
                .forEach(id -> missing.add(new Missing(Kind.ITEM, id)));
        raw.quests().stream().map(QuestDef::id).filter(id -> !quests.get(id).contains(QuestStatus.ACTIVE))
                .forEach(id -> missing.add(new Missing(Kind.QUEST, id)));
        return missing;
    }

    /** A dialogue counts once any of its nodes does: some are never opened, only led into by others. */
    private Set<String> dialoguesHeard() {
        return nodes.stream().map(id -> nodesById.get(id).dialogueId()).collect(Collectors.toSet());
    }

    private static boolean matters(MapObject o) {
        return o.type().interactive() || o.type() == ObjectType.EXIT || o.type() == ObjectType.CREEP_SPAWN
                || o.type() == ObjectType.BOSS;
    }

    /** Flags a condition of the story reads, and the Lanterns that a dialogue must light. */
    private Set<String> flagsRead() {
        Set<String> read = new TreeSet<>();
        raw.choices().forEach(c -> collectFlags(c.conditions(), read));
        raw.dialogues().forEach(d -> d.entries().forEach(e -> collectFlags(e.conditions(), read)));
        raw.endings().forEach(e -> collectFlags(e.conditions(), read));
        world.areas().keySet().forEach(area -> world.lanternsIn(area).stream().map(Lantern::litFlag).forEach(read::add));
        return read;
    }

    private static void collectFlags(List<RuleDef> conditions, Set<String> read) {
        conditions.stream().filter(r -> "FLAG".equals(r.type())).map(RuleDef::key).forEach(read::add);
    }
}
