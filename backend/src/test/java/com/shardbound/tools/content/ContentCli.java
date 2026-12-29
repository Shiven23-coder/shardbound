package com.shardbound.tools.content;

import com.shardbound.content.ContentFiles;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;

/** {@code npm run content:check} and {@code npm run content:graph}, run from {@code backend/} by scripts/tool.mjs. */
public final class ContentCli {

    static final Path CONTENT = Path.of("../content");
    static final Path PARKED = Path.of("../tools/content/parked.json");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ContentCli() {
    }

    public static void main(String[] args) {
        System.exit(check());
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
}
