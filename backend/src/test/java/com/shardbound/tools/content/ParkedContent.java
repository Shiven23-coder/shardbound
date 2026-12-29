package com.shardbound.tools.content;

import com.shardbound.tools.content.StoryReach.Kind;
import com.shardbound.tools.content.StoryReach.Missing;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Content that no player can reach yet, on purpose ({@code tools/content/parked.json}): what it is, the phase that
 * will use it and why it waits. Whatever becomes reachable must leave the list, so the list stays true.
 */
record ParkedContent(String file, JsonLines lines, List<Entry> entries) {

    record Entry(Missing what, String until, String why) { }

    static final ParkedContent NONE = new ParkedContent("parked.json", null, List.of());

    static ParkedContent read(JsonMapper json, Path path) {
        try {
            return parse(json, path.getFileName().toString(), Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + path, e);
        }
    }

    static ParkedContent parse(JsonMapper json, String file, String text) {
        List<Entry> entries = new ArrayList<>();
        for (JsonNode entry : json.readTree(text).required("parked")) {
            Kind kind = Kind.valueOf(entry.required("kind").asString().toUpperCase(Locale.ROOT));
            entries.add(new Entry(new Missing(kind, entry.required("id").asString()),
                    entry.required("until").asString(), entry.required("why").asString()));
        }
        return new ParkedContent(file, JsonLines.of(json, text), List.copyOf(entries));
    }

    Set<Missing> parked() {
        Set<Missing> parked = new LinkedHashSet<>();
        entries.forEach(entry -> parked.add(entry.what()));
        return parked;
    }

    int lineOf(Missing what) {
        return lines.at("/parked/" + entries.stream().map(Entry::what).toList().indexOf(what));
    }
}
