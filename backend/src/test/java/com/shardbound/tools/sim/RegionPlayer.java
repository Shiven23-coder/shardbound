package com.shardbound.tools.sim;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleOutcome;
import com.shardbound.content.GameContent;
import com.shardbound.ds.Graph;
import com.shardbound.engine.Mode;
import com.shardbound.tools.sim.Footpath.Tile;
import com.shardbound.tools.sim.Footpath.TileTest;
import com.shardbound.tools.sim.RegionRoute.Boss;
import com.shardbound.tools.sim.RegionRoute.Fight;
import com.shardbound.tools.sim.RegionRoute.Go;
import com.shardbound.tools.sim.RegionRoute.GrantUpgrade;
import com.shardbound.tools.sim.RegionRoute.Open;
import com.shardbound.tools.sim.RegionRoute.Repeat;
import com.shardbound.tools.sim.RegionRoute.Rest;
import com.shardbound.tools.sim.RegionRoute.Step;
import com.shardbound.tools.sim.RegionRoute.Talk;
import com.shardbound.tools.sim.RegionRoute.Temper;
import com.shardbound.view.BattleView;
import com.shardbound.view.ChoiceView;
import com.shardbound.view.LanternMenuView;
import com.shardbound.view.SessionView;
import com.shardbound.view.SessionView.ItemView;
import com.shardbound.view.SmithView.SmithWeaponView;
import com.shardbound.view.WorldView;
import com.shardbound.view.WorldView.CreepView;
import com.shardbound.world.AreaMap;
import com.shardbound.world.CollisionGrid;
import com.shardbound.world.MapObject;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plays a region's route through a {@link GameDriver} as a person would, seeing only the view the client gets. It
 * walks around creeps and fights those it cannot pass, comes back after a death, picks its Lost Shards up on the
 * way, buys levels at Lanterns and holds the weapon the game rates highest.
 */
final class RegionPlayer {

    /** Battles against one enemy before the player counts as stuck. */
    static final int MAX_BATTLES = 20;
    private static final int MAX_REPEATS = 200;
    private static final int MAX_TRIES = 100;

    private final GameDriver driver;
    private final GameContent content;
    private final RegionRoute route;
    private final Build build;
    private final String pace;
    private final BattlePolicy policy;
    private final RunResult result = new RunResult();
    private final Graph<String, Way> ways = new Graph<>();        // the areas and the exits between them
    private final boolean savesForTheSmith;
    private final Set<String> down = new HashSet<>();             // creeps beaten since the last rest or death

    private SessionView view;
    private String area;                                          // where the route wants the player

    /** An exit of an area and what the area graph says the way costs. */
    private record Way(String exit, int weight) { }

    RegionPlayer(GameDriver driver, GameContent content, RegionRoute route, Build build, String pace, BattlePolicy policy) {
        this.driver = driver;
        this.content = content;
        this.route = route;
        this.build = build;
        this.pace = pace;
        this.policy = policy;
        this.view = driver.view();
        this.area = view.world().areaId();
        World world = content.world();
        world.maps().forEach((id, map) -> map.objectsOf(ObjectType.EXIT)
                .forEach(exit -> ways.addEdge(id, exit.property("toArea"), new Way(exit.name(),
                        world.edgeBetween(id, exit.property("toArea")).orElseThrow().weight()))));
        this.savesForTheSmith = route.steps().stream().anyMatch(step -> step instanceof Repeat repeat
                && repeat.untilUpgrade() > 0 && repeat.who().includes(build.id(), pace));
    }

    RunResult play() {
        play(route.steps());
        result.mistakes = policy.mistakes();
        return result;
    }

    private void play(List<Step> steps) {
        for (Step step : steps) {
            perform(step);
        }
    }

    private void perform(Step step) {
        if (!step.who().includes(build.id(), pace)) {
            return;
        }
        if (step instanceof Repeat repeat) {
            repeat(repeat);
            return;
        }
        if (step instanceof Go go) {
            area = go.area();
        }
        // A death on the way wakes the player elsewhere: it starts the step again from there
        for (int tries = 0; !attempt(step); tries++) {
            if (tries == MAX_TRIES) {
                throw new IllegalStateException("never got past " + step);
            }
        }
    }

    /** Does the step, from wherever the player stands; false if it died before it was done. */
    private boolean attempt(Step step) {
        if (step instanceof Talk talk && talk.target().isEmpty()) {
            read();
            return answer(talk.choices());
        }
        if (!arrive()) {
            return false;
        }
        return switch (step) {
            case Go go -> true;
            case Talk talk -> use(talk.target()) && answer(talk.choices());
            case Fight fight -> fight(fight.creep());
            case Open open -> use(open.chest()) && holdTheBestWeapon();
            case Rest rest -> rest(rest.lantern());
            case Temper temper -> use(temper.smith()) && temper(temper.choices());
            case Boss boss -> fightBoss(boss.trigger());
            case GrantUpgrade grant -> {
                view = driver.grantUpgrade(grant.upgrade());
                yield true;
            }
            case Repeat repeat -> throw new IllegalStateException("handled by perform");
        };
    }

    private void repeat(Repeat repeat) {
        for (int laps = 0; laps < MAX_REPEATS; laps++) {
            for (Step step : repeat.steps()) {
                if (reached(repeat)) {
                    return;
                }
                perform(step);
            }
        }
        throw new IllegalStateException("the goal of a repeat was never reached at level " + view.hud().level());
    }

    private boolean reached(Repeat repeat) {
        return repeat.untilLevel() > 0
                ? view.hud().level() >= repeat.untilLevel()
                : heldUpgrade() >= repeat.untilUpgrade();
    }

    // ---------------------------------------------------------------------
    // walking
    // ---------------------------------------------------------------------

    /** Walks to the route's area, picking up Lost Shards on the way; false if the player died. */
    private boolean arrive() {
        while (true) {
            pickUpLostShards();
            String here = view.world().areaId();
            if (here.equals(area)) {
                return true;
            }
            String next = ways.dijkstra(here, Way::weight).pathTo(area).get(1);
            String exit = ways.edgesFrom(here).stream().filter(e -> e.to().equals(next)).findFirst().orElseThrow()
                    .value().exit();
            MapObject way = object(exit);
            Tile tile = walk(way, way::covers);
            if (tile == null) {
                return false;
            }
            AreaMap map = map();
            view = driver.exit(exit, map.centre(tile.x()), map.centre(tile.y()));
        }
    }

    /** Walks up to an object, or onto it if it is a trigger, and uses it; false if the player died on the way. */
    private boolean use(String name) {
        MapObject target = object(name);
        int range = content.worldRules().interactRange();
        Tile tile = walk(target, target.type() == ObjectType.TRIGGER ? target::covers
                : (x, y) -> target.distanceTo(x, y) <= range);
        if (tile == null) {
            return false;
        }
        AreaMap map = map();
        view = driver.interact(name, map.centre(tile.x()), map.centre(tile.y()));
        read();
        return true;
    }

    /** Takes back what the last death dropped here, unless a creep stands over it. */
    private void pickUpLostShards() {
        WorldView.LostShardsView lost = view.world().lostShards();
        if (lost == null) {
            return;
        }
        AreaMap map = map();
        int lostX = map.tileOf(lost.x());
        int lostY = map.tileOf(lost.y());
        TileTest beside = (x, y) -> Math.max(Math.abs(x - lostX), Math.abs(y - lostY)) <= 1;
        BitSet avoided = thresholds(null);
        avoided.or(inSight(null));
        Footpath.find(grid(), standing(), beside, avoided)
                .ifPresent(path -> {
                    Tile tile = follow(path);
                    view = driver.recover(map.centre(tile.x()), map.centre(tile.y()));
                });
    }

    /**
     * Walks to the nearest tile that is a goal, around living creeps; where there is no way around, the creep in the
     * way is fought first. Never steps on another exit or trigger. Null if the player died.
     */
    private @Nullable Tile walk(MapObject target, TileTest goal) {
        BitSet thresholds = thresholds(target);
        String sought = target.type() == ObjectType.CREEP_SPAWN ? target.name() : null;
        while (true) {
            CollisionGrid grid = grid();
            BitSet avoided = inSight(sought);
            avoided.or(thresholds);
            var safe = Footpath.find(grid, standing(), goal, avoided);
            if (safe.isPresent()) {
                return follow(safe.get());
            }
            List<Tile> through = Footpath.find(grid, standing(), goal, thresholds).orElseThrow(() ->
                    new IllegalStateException("no way to " + target.name() + " in " + view.world().areaId()
                            + " without stepping on another exit or trigger"));
            Tile met = through.stream().filter(t -> creepAt(t.x(), t.y(), sought) != null).findFirst().orElseThrow();
            CreepView creep = creepAt(met.x(), met.y(), sought);
            result.fightsInTheWay++;
            if (!meet(creep, follow(through.subList(0, through.indexOf(met) + 1)))) {
                return null;
            }
        }
    }

    private Tile follow(List<Tile> path) {
        long millis = (long) (path.size() - 1) * content.worldRules().stepMs();
        result.walkedMillis += millis;
        driver.walked(Duration.ofMillis(millis));
        return path.getLast();
    }

    /** Tiles that would take the player out of the area or start something else. */
    private BitSet thresholds(@Nullable MapObject target) {
        List<String> hidden = view.world().hiddenObjects();
        AreaMap map = map();
        BitSet tiles = new BitSet();
        map.objects().stream()
                .filter(o -> o.type() == ObjectType.EXIT || o.type() == ObjectType.TRIGGER && !hidden.contains(o.name()))
                .filter(o -> !o.equals(target))
                .forEach(o -> mark(tiles, map, o.x(), o.y(), o.x() + o.width() - 1, o.y() + o.height() - 1));
        return tiles;
    }

    /** Tiles where a living creep other than {@code sought} would attack. */
    private BitSet inSight(@Nullable String sought) {
        AreaMap map = map();
        BitSet tiles = new BitSet();
        for (CreepView creep : view.world().creeps()) {
            int x = map.tileOf(creep.x());
            int y = map.tileOf(creep.y());
            mark(tiles, map, x - creep.aggroRadius(), y - creep.aggroRadius(), x + creep.aggroRadius(), y + creep.aggroRadius());
        }
        tiles.stream().filter(cell -> creepAt(cell % map.width(), cell / map.width(), sought) == null)
                .forEach(tiles::clear);
        return tiles;
    }

    private static void mark(BitSet tiles, AreaMap map, int fromX, int fromY, int toX, int toY) {
        for (int y = Math.max(0, fromY); y <= Math.min(map.height() - 1, toY); y++) {
            for (int x = Math.max(0, fromX); x <= Math.min(map.width() - 1, toX); x++) {
                tiles.set(y * map.width() + x);
            }
        }
    }

    /** The creep that would attack a player on this tile, as the server picks it (P-54); null for none or {@code sought}. */
    private @Nullable CreepView creepAt(int x, int y, @Nullable String sought) {
        AreaMap map = map();
        return view.world().creeps().stream()
                .filter(c -> !c.wary() && Math.max(Math.abs(x - map.tileOf(c.x())), Math.abs(y - map.tileOf(c.y()))) <= c.aggroRadius())
                .min(Comparator.comparing(CreepView::id)).filter(c -> !c.id().equals(sought)).orElse(null);
    }

    private AreaMap map() {
        return content.world().mapOf(view.world().areaId());
    }

    private CollisionGrid grid() {
        Set<String> hidden = new HashSet<>(view.world().hiddenObjects());
        return map().collisionWith(o -> !hidden.contains(o.name()));
    }

    private Tile standing() {
        AreaMap map = map();
        return new Tile(map.tileOf(view.world().player().x()), map.tileOf(view.world().player().y()));
    }

    private MapObject object(String name) {
        return map().object(name).orElseThrow(() ->
                new IllegalStateException("there is no " + name + " in " + view.world().areaId()));
    }

    // ---------------------------------------------------------------------
    // battles
    // ---------------------------------------------------------------------

    private boolean fight(String name) {
        MapObject spawn = object(name);
        CreepView creep = view.world().creeps().stream().filter(c -> c.id().equals(name)).findFirst().orElse(null);
        if (creep == null && !down.contains(name)) {
            throw new IllegalStateException("there is no " + name + " in " + area + " now");
        }
        if (creep != null) {                                          // else it stood in the way and is down already
            Tile tile = walk(spawn, (x, y) -> spawn.distanceTo(x, y) <= creep.aggroRadius());
            if (tile == null || !meet(creep, tile)) {
                return false;
            }
        }
        if (result.shardsAfter.putIfAbsent(name, result.shardsEarned) != null) {
            result.refights++;
        }
        return true;
    }

    /** Fights the creep whose sight the player stepped into; false if the player died. */
    private boolean meet(CreepView creep, Tile tile) {
        AreaMap map = map();
        view = driver.encounter(creep.id(), map.centre(tile.x()), map.centre(tile.y()));
        Fought fought = battle(0);
        if (fought.won()) {
            result.creepBeaten(creep.template(), fought.turns());
            down.add(creep.id());
            pickUpLostShards();
            return true;
        }
        down.clear();
        if (++result.creepDeaths == MAX_BATTLES) {
            throw new IllegalStateException(creep.name() + " Lv " + creep.level() + " is too strong for this player");
        }
        holdTheBestWeapon();
        return false;
    }

    /** The boss's intro the first time, the fight, and the epilogue after a victory; false after a defeat. */
    private boolean fightBoss(String trigger) {
        if (result.bossBattles == 0) {
            result.levelAtBoss = view.hud().level();
            result.upgradeAtBoss = heldUpgrade();
            result.weaponAtBoss = view.hud().weapon() == null ? "" : view.hud().weapon().id();
            result.shardsAtBoss = result.shardsEarned;
        }
        if (!use(trigger)) {
            return false;
        }
        watchCutscene();
        Fought fought = battle(result.bossBattles);
        result.bossBattles++;
        if (result.bossBattles == 1) {
            result.firstBossTurns = fought.turns();
            result.firstBossDraughts = fought.draughts();
        }
        if (fought.won()) {
            result.bossFell = true;
            watchCutscene();
            return true;
        }
        down.clear();
        holdTheBestWeapon();
        return result.bossBattles == MAX_BATTLES;
    }

    private record Fought(boolean won, int turns, int draughts) { }

    private Fought battle(int losses) {
        if (view.mode() != Mode.BATTLE) {
            throw new IllegalStateException("expected a battle, not " + view.mode());
        }
        int turns = 0;
        int draughts = 0;
        while (view.mode() == Mode.BATTLE) {
            BattleAction action = policy.choose(view.battle(), losses);
            if (action.kind() == BattleAction.Kind.ITEM) {
                draughts++;
            }
            view = driver.battle(action);
            turns++;
        }
        result.battleTurns += turns;
        BattleView ended = view.battle();
        if (ended.rewards() != null) {
            result.shardsEarned += ended.rewards().shards();
        }
        return new Fought(BattleOutcome.WON.name().equals(ended.outcome()), turns, draughts);
    }

    // ---------------------------------------------------------------------
    // dialogue
    // ---------------------------------------------------------------------

    private boolean answer(List<String> choices) {
        for (String choice : choices) {
            choose(choice);
        }
        if (view.mode() != Mode.WORLD) {
            throw new IllegalStateException("the choices " + choices + " leave the player in " + where());
        }
        return true;
    }

    private void choose(String label) {
        if (view.dialogue() == null) {
            throw new IllegalStateException("no dialogue is open to choose \"" + label + "\"");
        }
        ChoiceView choice = view.dialogue().choices().stream()
                .filter(c -> !c.locked() && c.label().startsWith(label)).findFirst().orElseThrow(() ->
                        new IllegalStateException("there is no choice \"" + label + "\" in " + where()));
        view = driver.choose(choice.id());
        read();
        if (view.mode() == Mode.BATTLE) {
            battle(0);
            read();
        }
    }

    private void read() {
        if (view.mode() == Mode.DIALOGUE) {
            result.wordsRead += words(view.dialogue().text());
        }
    }

    private void watchCutscene() {
        if (view.mode() == Mode.CUTSCENE) {
            view.cutscene().steps().stream().filter(s -> s.text() != null)
                    .forEach(s -> result.wordsRead += words(s.text()));
            view = driver.finishCutscene(view.cutscene().id());
        }
    }

    private static int words(String text) {
        return (int) List.of(text.replace("[page]", " ").strip().split("\\s+")).stream().filter(w -> !w.isEmpty()).count();
    }

    private String where() {
        return view.dialogue() == null ? view.mode().name() : "the dialogue page " + view.dialogue().nodeId();
    }

    // ---------------------------------------------------------------------
    // Lanterns, levels and weapons
    // ---------------------------------------------------------------------

    private boolean rest(String lantern) {
        if (!use(lantern)) {
            return false;
        }
        if (view.mode() == Mode.DIALOGUE) {                           // a cold Lantern: light it, then rest
            choose(view.dialogue().choices().getFirst().label());
            if (!use(lantern)) {
                return false;
            }
        }
        if (view.mode() != Mode.LANTERN) {
            throw new IllegalStateException(lantern + " cannot be lit yet: " + where());
        }
        down.clear();
        buyLevels();
        holdTheBestWeapon();
        view = driver.leaveLantern();
        if (view.hud().hp() < view.hud().maxHp()) {                   // more Vigor than when the rest began
            use(lantern);
            view = driver.leaveLantern();
        }
        return true;
    }

    private void buyLevels() {
        for (LanternMenuView menu = view.lantern(); menu.shards() >= menu.nextLevelCost() && wantsLevel(menu.level());
                menu = view.lantern()) {
            view = driver.levelUp(Map.of(build.raiseAt(menu.level()), 1));
        }
    }

    private boolean wantsLevel(int level) {
        boolean saves = savesForTheSmith && level >= route.targetLevel() && heldUpgrade() < build.saveForUpgrade();
        return level < build.maxLevel() && !saves;
    }

    private boolean temper(List<String> choices) {
        choices.forEach(this::choose);
        if (view.mode() != Mode.SMITH) {
            throw new IllegalStateException("the choices " + choices + " open no smith panel but leave the player in " + where());
        }
        while (heldUpgrade() < build.saveForUpgrade()) {
            SmithWeaponView held = view.smith().weapons().stream().filter(SmithWeaponView::equipped).findFirst().orElseThrow();
            if (held.refusal() != null) {
                break;
            }
            view = driver.temper(held.weapon().id());
        }
        view = driver.leaveSmith();
        return true;
    }

    private int heldUpgrade() {
        return view.hud().weapon() == null ? 0 : view.hud().weapon().upgrade();
    }

    /** Holds the build's weapon if it is carried, else the one the Bag rates highest. Always true: nothing can stop it. */
    private boolean holdTheBestWeapon() {
        List<ItemView> weapons = view.inventory().items().stream().filter(i -> i.weapon() != null).toList();
        weapons.stream().filter(i -> i.id().equals(build.weapon())).findFirst()
                .or(() -> weapons.stream().max(Comparator.comparingInt(i -> i.weapon().attack())))
                .filter(best -> !best.equipped())
                .ifPresent(best -> view = driver.equip(best.id()));
        return true;
    }
}
