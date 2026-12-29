package com.shardbound.tools.content;

import com.shardbound.content.ContentProblem.Severity;

import java.util.Comparator;

/** One thing the content check found and where: a content file and its line, 0 when only the file is known. */
public record Finding(String file, int line, Severity severity, String message) implements Comparable<Finding> {

    private static final Comparator<Finding> ORDER = Comparator.comparing(Finding::file)
            .thenComparingInt(Finding::line).thenComparing(Finding::severity).thenComparing(Finding::message);

    public boolean isError() {
        return severity == Severity.ERROR;
    }

    @Override
    public int compareTo(Finding other) {
        return ORDER.compare(this, other);
    }

    /** {@code dialogue/brann.json:42  node brann_ember …}: a place an editor can open. */
    @Override
    public String toString() {
        return file + (line > 0 ? ":" + line : "") + "  " + (isError() ? "" : "warning: ") + message;
    }
}
