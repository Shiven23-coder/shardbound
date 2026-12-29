package com.shardbound.tools.sim;

import com.shardbound.content.GameContent;
import com.shardbound.engine.TestEngines;
import com.shardbound.world.AreaMap;
import com.shardbound.world.CollisionGrid;
import com.shardbound.world.MapObject;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;

import java.util.BitSet;
import java.util.List;
import java.util.Map;

/**
 * A second region of two tiny areas that is no part of the game: the simulator must play whatever region it is
 * given. A storm rat stands in the only way through the first; the second holds the boss.
 *
 * <pre>
 *   fen_path   L . . r . . c E      fen_end   . . T
 * </pre>
 */
final class MadeUpRegion {

    static final String ROUTE = """
            {
              "region": "fen", "description": "made up", "targetLevel": 2, "budgetMinutes": 5,
              "builds": { "plain": { "about": "whatever it finds", "raises": ["STRENGTH"] } },
              "paces": { "once": "every creep once", "long": "the rat until level 2" },
              "steps": [
                { "talk": "", "choices": ["Ignore the shouting"] },
                { "rest": "fen_lantern" },
                { "open": "fen_chest" },
                { "repeat": [{ "fight": "fen_rat" }, { "rest": "fen_lantern" }], "untilLevel": 2, "paces": ["long"] },
                { "go": "fen_end" },
                { "boss": "fen_trigger" }
              ],
              "skipped": [],
              "targets": []
            }
            """;

    private MadeUpRegion() {
    }

    static GameContent content() {
        GameContent real = TestEngines.content();
        World.Start start = real.world().start();
        World fen = new World(
                new World.Start("fen_path", "fen_start", start.dialogue(), Map.of("dawn", 1), start.kit()),
                Map.of("fen", new World.Region("fen", "The Fen", "eldmere", new World.Place("fen_path", "fen_start"),
                        List.of(new World.LightState("dawn", null)))),
                Map.of("fen_path", new World.Area("fen_path", "fen", "Fen Path", "fen_path"),
                        "fen_end", new World.Area("fen_end", "fen", "Fen End", "fen_end")),
                List.of(new World.Edge("fen_path", "fen_end", 1, null)),
                Map.of("fen_path", corridor("fen_path", 8, List.of(
                                object("fen_start", ObjectType.SPAWN_POINT, 1, Map.of()),
                                object("fen_lantern", ObjectType.LANTERN, 0, Map.of("lanternId", "ruins", "name", "Fen Lantern",
                                        "spawn", "fen_start", "dialogue", "ruins_lantern")),
                                object("fen_rat", ObjectType.CREEP_SPAWN, 3, Map.of("template", "storm_rat", "levelMin", "2",
                                        "levelMax", "2", "aggroRadius", "1")),
                                object("fen_chest", ObjectType.CHEST, 6, Map.of("item", "cinder_grit", "qty", "1",
                                        "flag", "chest_fen", "look", "cache", "hideIf", "chest_fen")),
                                object("to_end", ObjectType.EXIT, 7, Map.of("toArea", "fen_end", "toSpawn", "from_path")))),
                        "fen_end", corridor("fen_end", 3, List.of(
                                object("from_path", ObjectType.SPAWN_POINT, 0, Map.of()),
                                object("fen_trigger", ObjectType.TRIGGER, 2, Map.of("boss", "ashen_herald"))))));
        return new GameContent(real.npcs(), real.items(), real.encounters(), real.achievements(), real.endings(),
                real.objectives(), real.questManager(), real.graph(), fen, real.worldRules(), real.battle(),
                real.progression(), real.gear(), real.cutscenes());
    }

    private static AreaMap corridor(String key, int width, List<MapObject> objects) {
        return new AreaMap(key, width, 1, 32, new CollisionGrid(width, 1, new BitSet()), objects);
    }

    private static MapObject object(String name, ObjectType type, int x, Map<String, String> properties) {
        return new MapObject(name, type, x, 0, 1, 1, properties);
    }
}
