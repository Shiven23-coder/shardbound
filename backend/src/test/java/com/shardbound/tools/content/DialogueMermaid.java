package com.shardbound.tools.content;

import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.ChoiceDef;
import com.shardbound.content.RawContent.DialogueDef;
import com.shardbound.content.RawContent.EndingDef;
import com.shardbound.content.RawContent.EntryDef;
import com.shardbound.content.RawContent.NodeDef;
import com.shardbound.content.RawContent.RuleDef;
import com.shardbound.quest.QuestStatus;
import com.shardbound.world.MapObject;
import com.shardbound.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Draws dialogues as Mermaid flowcharts (P-80). Pages are boxes, choices are arrows with their conditions and
 * effects; fights, endings, the way back to the world and pages of other dialogues each have a shape of their own.
 */
final class DialogueMermaid {

    private static final String START = "start";
    private static final String BACK = "back";

    private final RawContent raw;
    private final World world;
    private final Map<String, NodeDef> nodes;

    DialogueMermaid(RawContent raw, World world) {
        this.raw = raw;
        this.world = world;
        this.nodes = raw.nodes().stream().collect(Collectors.toMap(NodeDef::id, n -> n));
    }

    /** One dialogue: how it opens, its pages and where every choice leads. */
    String dialogue(DialogueDef dialogue) {
        List<NodeDef> pages = raw.nodes().stream().filter(n -> n.dialogueId().equals(dialogue.id())).toList();
        List<String> arrows = new ArrayList<>();
        Set<String> elsewhere = new LinkedHashSet<>();
        for (int i = 0; i < dialogue.entries().size(); i++) {
            EntryDef entry = dialogue.entries().get(i);
            arrows.add(arrow(START, page(entry.node()), "(" + (i + 1) + ") " + conditions(entry.conditions())));
        }
        arrows.add(arrow(START, page(dialogue.start()), dialogue.entries().isEmpty() ? "" : "otherwise"));
        for (NodeDef node : pages) {
            leadsTo(node).forEach(exit -> {
                arrows.add(arrow(page(node.id()), exit.to() == null ? BACK : page(exit.to()), exit.label()));
                if (exit.to() != null && !nodes.get(exit.to()).dialogueId().equals(dialogue.id())) {
                    elsewhere.add(exit.to());
                }
            });
        }

        List<String> lines = new ArrayList<>(List.of("flowchart TD", START + "((\"" + text(dialogue.id()) + "\"))"));
        pages.forEach(node -> lines.add(shape(node)));
        elsewhere.forEach(id -> lines.add(page(id) + "[[\"" + text(nodes.get(id).title()) + "<br>dialogue "
                + text(nodes.get(id).dialogueId()) + "\"]]"));
        if (arrows.stream().anyMatch(arrow -> arrow.endsWith(" " + BACK))) {
            lines.add(BACK + "(((\"back to the world\")))");
        }
        lines.addAll(arrows);
        return String.join("\n    ", lines) + "\n";
    }

    /** Which world object starts which dialogue, and which dialogues lead into others. */
    String overview() {
        List<String> lines = new ArrayList<>(List.of("flowchart LR"));
        List<String> arrows = new ArrayList<>();
        raw.dialogues().forEach(d -> lines.add(talk(d.id()) + "[\"" + text(d.id()) + "\"]"));
        lines.add("new_game((\"new game\"))");
        arrows.add(arrow("new_game", talk(world.start().dialogue()), ""));
        for (String area : world.areas().keySet().stream().sorted().toList()) {
            List<MapObject> speaking = world.mapOf(area).objects().stream()
                    .filter(o -> o.property("dialogue") != null).sorted(Comparator.comparing(MapObject::name)).toList();
            if (speaking.isEmpty()) {
                continue;
            }
            lines.add("subgraph " + id("area", area) + "[\"" + text(area) + "\"]");
            for (MapObject o : speaking) {
                String object = id("object", area + "_" + o.name());
                lines.add("    " + object + "([\"" + text(o.name()) + "\"])");
                arrows.add(arrow(object, talk(o.property("dialogue")), shownWhen(o)));
            }
            lines.add("end");
        }
        Set<String> links = new LinkedHashSet<>();
        for (NodeDef node : raw.nodes()) {
            for (Exit exit : leadsTo(node)) {
                if (exit.to() != null && !nodes.get(exit.to()).dialogueId().equals(node.dialogueId())) {
                    links.add(talk(node.dialogueId()) + " -.-> " + talk(nodes.get(exit.to()).dialogueId()));
                }
            }
        }
        lines.addAll(arrows);
        lines.addAll(links);
        return String.join("\n    ", lines) + "\n";
    }

    /** A way on from a page; {@code to} is null when it leads back to the world. */
    private record Exit(String to, String label) { }

    private List<Exit> leadsTo(NodeDef node) {
        List<Exit> exits = new ArrayList<>();
        if (node.encounterId() != null) {
            exits.add(new Exit(node.winNode(), "won"));
            exits.add(new Exit(node.loseNode(), "lost"));
            if (node.fleeNode() != null) {
                exits.add(new Exit(node.fleeNode(), "fled"));
            }
        }
        if (node.type().equals("RESOLVER")) {
            raw.endings().stream().filter(EndingDef::viaResolver).sorted(Comparator.comparingInt(EndingDef::priority))
                    .forEach(e -> exits.add(new Exit(e.nodeId(), "(" + e.priority() + ") " + conditions(e.conditions()))));
        }
        raw.choices().stream().filter(c -> c.fromNode().equals(node.id()))
                .sorted(Comparator.comparingInt(ChoiceDef::sortOrder))
                .forEach(c -> exits.add(new Exit(c.toNode(), label(c))));
        return exits;
    }

    private static String label(ChoiceDef choice) {
        StringBuilder label = new StringBuilder(choice.label());
        if (!choice.conditions().isEmpty()) {
            label.append(choice.hiddenWhenLocked() ? "\nshown if " : "\nlocked unless ")
                    .append(conditions(choice.conditions()));
        }
        choice.effects().forEach(effect -> label.append("\n+ ").append(effect(effect)));
        return label.toString();
    }

    private static String conditions(List<RuleDef> rows) {
        if (rows.isEmpty()) {
            return "always";
        }
        return Rules.groups(rows).stream()
                .map(group -> group.stream().map(DialogueMermaid::condition).collect(Collectors.joining(" and ")))
                .collect(Collectors.joining(" or "));
    }

    private static String condition(RuleDef row) {
        String value = row.type().equals("QUEST") ? QuestStatus.values()[row.value()].name() : String.valueOf(row.value());
        return row.type() + " " + row.key() + " " + row.op() + " " + value;
    }

    private static String effect(RuleDef row) {
        return (row.type() + (row.key() == null ? "" : " " + row.key())
                + (row.value() == 0 && !row.type().equals("SET_FLAG") ? "" : " " + row.value())).strip();
    }

    private static String shownWhen(MapObject o) {
        List<String> flags = new ArrayList<>();
        if (o.property("showIf") != null) {
            flags.add("once " + o.property("showIf"));
        }
        if (o.property("hideIf") != null) {
            flags.add("until " + o.property("hideIf"));
        }
        return String.join(", ", flags);
    }

    private String shape(NodeDef node) {
        String title = text(node.title()) + "<br>" + text(node.id());
        return page(node.id()) + switch (node.type()) {
            case "COMBAT" -> "{{\"" + title + "<br>fight: " + text(node.encounterId()) + "\"}}";
            case "ENDING" -> "([\"" + title + "\"])";
            case "RESOLVER" -> "{\"" + title + "\"}";
            default -> "[\"" + title + "\"]";
        };
    }

    private static String arrow(String from, String to, String label) {
        return from + (label.isEmpty() ? " --> " : " -->|\"" + text(label) + "\"| ") + to;
    }

    private static String page(String node) {
        return id("page", node);
    }

    private static String talk(String dialogue) {
        return id("talk", dialogue);
    }

    /** A name Mermaid accepts whatever the content calls it: "end", for one, would close the chart. */
    private static String id(String kind, String name) {
        return kind + "_" + name;
    }

    /** Text inside quotes: Mermaid's own signs and HTML become entity codes, a line break becomes {@code <br>}. */
    static String text(String words) {
        StringBuilder safe = new StringBuilder();
        for (char c : words.toCharArray()) {
            switch (c) {
                case '\n' -> safe.append("<br>");
                case '"', '#', '<', '>', '&', '`', '|', '\\' -> safe.append('#').append((int) c).append(';');
                default -> safe.append(c);
            }
        }
        return safe.toString();
    }
}
