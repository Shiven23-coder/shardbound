package com.shardbound.tools.content;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.Map;

/** The line every value of a JSON document starts on, by its JSON pointer ({@code /nodes/3/type}). */
final class JsonLines {

    private final Map<String, Integer> lines = new HashMap<>();
    private int brokenAt;

    /** Reads as far as the document is valid; {@link #brokenAt} says where it stops being JSON. */
    static JsonLines of(JsonMapper json, String text) {
        JsonLines result = new JsonLines();
        try (JsonParser parser = json.createParser(text)) {
            JsonToken token;
            while ((token = parser.nextToken()) != null) {
                if (token != JsonToken.END_OBJECT && token != JsonToken.END_ARRAY && token != JsonToken.PROPERTY_NAME) {
                    result.lines.putIfAbsent(parser.streamReadContext().pathAsPointer().toString(),
                            parser.currentTokenLocation().getLineNr());
                }
            }
        } catch (JacksonException e) {
            result.brokenAt = e.getLocation() == null ? 1 : e.getLocation().getLineNr();
        }
        return result;
    }

    /** The line of the value, or of the nearest value around it that exists. */
    int at(String pointer) {
        for (String p = pointer; !p.isEmpty(); p = p.substring(0, p.lastIndexOf('/'))) {
            Integer line = lines.get(p);
            if (line != null) {
                return line;
            }
        }
        return 1;
    }

    /** The line where the document stops being valid JSON, or 0. */
    int brokenAt() {
        return brokenAt;
    }
}
