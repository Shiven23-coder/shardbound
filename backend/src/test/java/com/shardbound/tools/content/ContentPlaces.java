package com.shardbound.tools.content;

import com.shardbound.content.ContentFiles;
import com.shardbound.content.ContentProblem.Stage;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where everything with an id is written, so a problem can name its file and line. It reads the files as plain
 * JSON, so it also knows the parts of content that is too broken to load.
 *
 * <p>The startup checks say what is wrong in words ({@code Unknown NPC 'x' in speaker of node maren_greet});
 * {@link #of} finds the place those words name.
 */
final class ContentPlaces {

    /** A content file and a line in it (0: the file as a whole). */
    record Place(String file, int line) { }

    private static final Pattern IN_FILE = Pattern.compile("^(\\S+\\.(?:json|tmj))(?: (/\\S*)?)?:");
    private static final Pattern UNREADABLE = Pattern.compile("^Cannot read (\\S+\\.(?:json|tmj)):");
    private static final Pattern IN_MAP = Pattern.compile("^map (\\S+?):");
    private static final Pattern IN_CUTSCENE = Pattern.compile("^cutscene (\\S+?)(?: step (\\d+))?:");
    private static final Pattern CHOICE_NUMBER = Pattern.compile("^Choice (\\d+) ");
    private static final Pattern CHOICE = Pattern.compile("choice '(.*?)' on (\\w+)");
    private static final Pattern WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final Map<String, JsonLines> lines = new HashMap<>();
    private final Map<String, Place> nodes = new HashMap<>();
    private final Map<String, Place> dialogues = new HashMap<>();
    private final Map<String, Place> things = new HashMap<>();
    private final Map<String, Place> flags = new HashMap<>();
    private final Map<String, Place> objects = new HashMap<>();
    private final List<Place> choices = new ArrayList<>();                  // in the engine's numbering, from 1
    private final Map<String, Place> choicesByLabel = new HashMap<>();

    ContentPlaces(JsonMapper json, ContentFiles files) {
        for (Map.Entry<String, String> file : files.all().entrySet()) {
            String name = file.getKey();
            if (name.startsWith(ContentFiles.SCHEMA_DIR)) {
                continue;
            }
            lines.put(name, JsonLines.of(json, file.getValue()));
            try {
                index(name, json.readTree(file.getValue()));
            } catch (JacksonException e) {
                // not JSON: only its broken line is known
            }
        }
    }

    private void index(String file, JsonNode root) {
        if (file.startsWith(ContentFiles.DIALOGUE_DIR)) {
            indexDialogue(file, root);
        } else if (file.startsWith(ContentFiles.MAPS_DIR)) {
            indexMap(file, root);
        } else {
            indexIds(file, root, "");
        }
        indexFlags(file, root, "");
    }

    private void indexDialogue(String file, JsonNode root) {
        dialogues.putIfAbsent(root.path("id").asString(""), at(file, "/id"));
        for (int n = 0; n < root.path("nodes").size(); n++) {
            JsonNode node = root.path("nodes").get(n);
            nodes.putIfAbsent(node.path("id").asString(""), at(file, "/nodes/" + n + "/id"));
            for (int c = 0; c < node.path("choices").size(); c++) {
                Place place = at(file, "/nodes/" + n + "/choices/" + c + "/label");
                choices.add(place);
                choicesByLabel.putIfAbsent(choiceKey(node.path("id").asString(""),
                        node.path("choices").get(c).path("label").asString("")), place);
            }
        }
    }

    private void indexMap(String file, JsonNode root) {
        for (int l = 0; l < root.path("layers").size(); l++) {
            JsonNode layer = root.path("layers").get(l).path("objects");
            for (int o = 0; o < layer.size(); o++) {
                objects.putIfAbsent(objectKey(file, layer.get(o).path("name").asString("")),
                        at(file, "/layers/" + l + "/objects/" + o + "/name"));
            }
        }
    }

    private void indexIds(String file, JsonNode node, String pointer) {
        if (node.isObject() && node.path("id").isString()) {
            things.putIfAbsent(node.get("id").asString(), at(file, pointer + "/id"));
        }
        node.propertyNames().forEach(name -> indexIds(file, node.get(name), pointer + "/" + name));
        for (int i = 0; node.isArray() && i < node.size(); i++) {
            indexIds(file, node.get(i), pointer + "/" + i);
        }
    }

    /** The first place that reads or sets each flag: a FLAG condition, a SET_FLAG effect or a map object's property. */
    private void indexFlags(String file, JsonNode node, String pointer) {
        String type = node.path("type").asString("");
        if (type.equals("FLAG") || type.equals("SET_FLAG")) {
            flags.putIfAbsent(node.path("key").asString(""), at(file, pointer));
        }
        String property = node.path("name").asString("");
        if (List.of("showIf", "hideIf", "flag").contains(property) && node.path("value").isString()) {
            flags.putIfAbsent(node.get("value").asString(), at(file, pointer));
        }
        node.propertyNames().forEach(name -> indexFlags(file, node.get(name), pointer + "/" + name));
        for (int i = 0; node.isArray() && i < node.size(); i++) {
            indexFlags(file, node.get(i), pointer + "/" + i);
        }
    }

    private Place at(String file, String pointer) {
        return new Place(file, lines.get(file).at(pointer));
    }

    private static String choiceKey(String node, String label) {
        return node + "#" + label;
    }

    private static String objectKey(String mapFile, String object) {
        return mapFile + "#" + object;
    }

    Place node(String id) {
        return nodes.getOrDefault(id, new Place(ContentFiles.DIALOGUE_DIR, 0));
    }

    Place dialogue(String id) {
        return dialogues.getOrDefault(id, new Place(ContentFiles.DIALOGUE_DIR, 0));
    }

    Place object(String mapKey, String name) {
        String file = mapFile(mapKey);
        return objects.getOrDefault(objectKey(file, name), new Place(file, 0));
    }

    /** An item, quest, area, boss: anything with an id outside the dialogues and the maps. */
    Place thing(String id) {
        return things.getOrDefault(id, new Place(ContentFiles.WORLD, 0));
    }

    Place flag(String key) {
        return flags.getOrDefault(key, new Place(ContentFiles.WORLD, 0));
    }

    private static String mapFile(String mapKey) {
        return ContentFiles.MAPS_DIR + mapKey + ContentFiles.MAP_SUFFIX;
    }

    /** The place a startup check's message talks about; the stage's own file when it names nothing known. */
    Place of(Stage stage, String message) {
        Matcher unreadable = UNREADABLE.matcher(message);
        if (unreadable.find()) {
            return new Place(unreadable.group(1), brokenLine(unreadable.group(1)));
        }
        Matcher inFile = IN_FILE.matcher(message);
        if (inFile.find()) {
            return inFile(inFile.group(1), inFile.group(2), message.substring(inFile.end()));
        }
        Matcher inMap = IN_MAP.matcher(message);
        if (inMap.find()) {
            String file = mapFile(inMap.group(1));
            return namedIn(message.substring(inMap.end()), file);
        }
        Matcher inCutscene = IN_CUTSCENE.matcher(message);
        if (inCutscene.find()) {
            Place cutscene = thing(inCutscene.group(1));
            return inCutscene.group(2) == null ? cutscene
                    : at(cutscene.file(), "/steps/" + (Integer.parseInt(inCutscene.group(2)) - 1));
        }
        Matcher numbered = CHOICE_NUMBER.matcher(message);
        if (numbered.find() && Integer.parseInt(numbered.group(1)) <= choices.size()) {
            return choices.get(Integer.parseInt(numbered.group(1)) - 1);
        }
        Matcher labelled = CHOICE.matcher(message);
        if (labelled.find()) {
            return choicesByLabel.getOrDefault(choiceKey(labelled.group(2), labelled.group(1)), node(labelled.group(2)));
        }
        return named(stage, message);
    }

    private Place inFile(String file, String pointer, String rest) {
        if (!lines.containsKey(file)) {
            return new Place(file, 0);
        }
        if (brokenLine(file) > 0) {
            return new Place(file, brokenLine(file));
        }
        return pointer != null ? at(file, pointer) : namedIn(rest, file);
    }

    private int brokenLine(String file) {
        return lines.containsKey(file) ? lines.get(file).brokenAt() : 0;
    }

    /** The first word of the message that names something written in this file. */
    private Place namedIn(String message, String file) {
        Matcher word = WORD.matcher(message);
        while (word.find()) {
            Place object = objects.get(objectKey(file, word.group()));
            Place thing = things.get(word.group());
            if (object != null) {
                return object;
            }
            if (thing != null && thing.file().equals(file)) {
                return thing;
            }
        }
        return new Place(file, 0);
    }

    /** The most telling name in the message: a node before its dialogue, those before items and quests, flags last. */
    private Place named(Stage stage, String message) {
        for (Map<String, Place> known : List.of(nodes, dialogues, things, flags)) {
            Matcher word = WORD.matcher(message);
            while (word.find()) {
                Place place = known.get(word.group());
                if (place != null) {
                    return place;
                }
            }
        }
        return new Place(switch (stage) {
            case SCHEMA, CUTSCENES -> ContentFiles.WORLD;
            case DIALOGUE -> ContentFiles.DIALOGUE_DIR;
            case MAPS -> ContentFiles.REGIONS;
        }, 0);
    }
}
