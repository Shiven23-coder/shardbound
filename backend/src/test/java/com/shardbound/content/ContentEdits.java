package com.shardbound.content;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** The real content with one file changed: how the content tests make broken content. */
final class ContentEdits {

    static final ContentFiles REAL = ContentFiles.fromDirectory(Path.of("../content"));

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ContentEdits() { }

    /** {@code files} with {@code file} changed by {@code edit}. */
    static ContentFiles withEdit(ContentFiles files, String file, Consumer<ObjectNode> edit) {
        ObjectNode root = (ObjectNode) JSON.readTree(files.text(file));
        edit.accept(root);
        Map<String, String> texts = new HashMap<>(files.all());
        texts.put(file, JSON.writeValueAsString(root));
        return ContentFiles.of(texts);
    }

    /** The real files with {@code file} changed by {@code edit}. */
    static ContentFiles withEdit(String file, Consumer<ObjectNode> edit) {
        return withEdit(REAL, file, edit);
    }
}
