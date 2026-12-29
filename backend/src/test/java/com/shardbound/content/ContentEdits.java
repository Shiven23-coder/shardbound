package com.shardbound.content;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** The real content with one file changed: how the content tests make broken content. */
public final class ContentEdits {

    public static final ContentFiles REAL = ContentFiles.fromDirectory(Path.of("../content"));

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ContentEdits() { }

    /** {@code files} with {@code file} changed by {@code edit}. */
    public static ContentFiles withEdit(ContentFiles files, String file, Consumer<ObjectNode> edit) {
        ObjectNode root = (ObjectNode) JSON.readTree(files.text(file));
        edit.accept(root);
        Map<String, String> texts = new HashMap<>(files.all());
        texts.put(file, JSON.writeValueAsString(root));
        return ContentFiles.of(texts);
    }

    /** {@code files} with the one place {@code file} says {@code old} saying {@code now}: every other line stays put. */
    public static ContentFiles withText(ContentFiles files, String file, String old, String now) {
        String text = files.text(file);
        if (text.indexOf(old) < 0 || text.indexOf(old) != text.lastIndexOf(old)) {
            throw new IllegalArgumentException(file + " does not say this exactly once: " + old);
        }
        Map<String, String> texts = new HashMap<>(files.all());
        texts.put(file, text.replace(old, now));
        return ContentFiles.of(texts);
    }

    /** The real files with {@code file} changed by {@code edit}. */
    public static ContentFiles withEdit(String file, Consumer<ObjectNode> edit) {
        return withEdit(REAL, file, edit);
    }
}
