package com.shardbound.tools.content;

import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.ChoiceDef;
import com.shardbound.content.RawContent.NodeDef;
import com.shardbound.dialogue.DialogueGraph;
import com.shardbound.ds.Graph;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dialogue nodes that go round and round: no path from them ends the dialogue or the game. */
final class TrappedNodes {

    private TrappedNodes() {
    }

    /**
     * Walks the story graph backwards from every node that ends (a choice that closes the dialogue, or an ENDING);
     * a node with ways on that the walk never meets is trapped. Time O(V + E).
     */
    static List<NodeDef> in(RawContent raw) {
        Graph<String, String> graph = DialogueGraph.structureOf(raw);
        Map<String, Set<String>> backwards = new HashMap<>();
        for (String from : graph.vertices()) {
            graph.neighbors(from).forEach(to -> backwards.computeIfAbsent(to, n -> new HashSet<>()).add(from));
        }
        Set<String> ends = new HashSet<>();
        raw.nodes().stream().filter(n -> "ENDING".equals(n.type())).map(NodeDef::id).forEach(ends::add);
        raw.choices().stream().filter(c -> c.toNode() == null).map(ChoiceDef::fromNode).forEach(ends::add);
        Deque<String> queue = new ArrayDeque<>(ends);
        while (!queue.isEmpty()) {
            for (String from : backwards.getOrDefault(queue.poll(), Set.of())) {
                if (ends.add(from)) {
                    queue.add(from);
                }
            }
        }
        return raw.nodes().stream().filter(n -> !ends.contains(n.id()) && !graph.neighbors(n.id()).isEmpty()).toList();
    }
}
