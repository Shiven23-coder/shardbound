package com.shardbound.tools.content;

import com.shardbound.content.ContentFiles;
import com.shardbound.content.JsonContentReader;
import com.shardbound.content.RawContent;
import com.shardbound.content.RawContent.DialogueDef;
import com.shardbound.content.WorldReader;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** {@code npm run content:check} and {@code npm run content:graph}, run from {@code backend/} by scripts/tool.mjs. */
public final class ContentCli {

    static final Path CONTENT = Path.of("../content");
    static final Path PARKED = Path.of("../tools/content/parked.json");
    private static final Path GRAPHS = Path.of("../reports/dialogue");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ContentCli() {
    }

    public static void main(String[] args) throws IOException {
        List<String> words = List.of(args);
        System.exit(switch (words.isEmpty() ? "" : words.getFirst()) {
            case "check" -> check();
            case "graph" -> graph(words.subList(1, words.size()));
            default -> usage();
        });
    }

    private static int usage() {
        System.out.println("Usage: check | graph [dialogue ...]");
        return 1;
    }

    /** Prints what is wrong with the content; the exit code is 1 when something must be fixed. */
    private static int check() {
        ContentCheck.Report report = ContentCheck.run(JSON, ContentFiles.fromDirectory(CONTENT),
                ParkedContent.read(JSON, PARKED));
        report.findings().forEach(System.out::println);
        report.skipped().forEach(skipped -> System.out.println("not checked: " + skipped));
        long errors = report.errors().size();
        System.out.println(report.passed()
                ? "The content is sound (" + report.findings().size() + " warnings)."
                : errors + (errors == 1 ? " error." : " errors."));
        return report.passed() ? 0 : 1;
    }

    /** Writes one flowchart per named dialogue, or for all of them, and the overview. */
    private static int graph(List<String> names) throws IOException {
        ContentFiles files = ContentFiles.fromDirectory(CONTENT);
        RawContent raw = new JsonContentReader(files).read();
        Set<String> known = raw.dialogues().stream().map(DialogueDef::id).collect(Collectors.toCollection(TreeSet::new));
        for (String name : names) {
            if (!known.contains(name)) {
                System.out.println("There is no dialogue " + name + ". There are: " + String.join(", ", known));
                return 1;
            }
        }
        DialogueMermaid mermaid = new DialogueMermaid(raw, new WorldReader(files).readWorld());
        Files.createDirectories(GRAPHS);
        for (DialogueDef dialogue : raw.dialogues()) {
            if (names.isEmpty() || names.contains(dialogue.id())) {
                write(dialogue.id(), mermaid.dialogue(dialogue));
            }
        }
        write("overview", mermaid.overview());
        return 0;
    }

    private static void write(String name, String chart) throws IOException {
        Path file = GRAPHS.resolve(name + ".mmd");
        Files.writeString(file, chart);
        System.out.println(file.normalize());
    }
}
