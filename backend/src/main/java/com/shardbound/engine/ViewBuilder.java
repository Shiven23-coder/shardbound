package com.shardbound.engine;

import com.shardbound.exception.ItemRefusal;
import com.shardbound.exception.SmithRefusal;
import com.shardbound.rules.ItemUse;
import com.shardbound.progression.SmithRules;
import com.shardbound.rules.Tempering;
import com.shardbound.view.CutsceneView;
import com.shardbound.cutscene.Cutscene;
import com.shardbound.battle.BossTemplate;
import com.shardbound.battle.BraceCue;
import com.shardbound.view.ChoiceView;
import com.shardbound.view.BattleView;
import com.shardbound.view.HudView;
import com.shardbound.progression.Attribute;
import com.shardbound.progression.LevelUp;
import com.shardbound.progression.PlayerStats;
import com.shardbound.progression.ProgressionRules;
import com.shardbound.view.LanternMenuView;
import com.shardbound.view.SmithView;
import com.shardbound.world.Chest;
import com.shardbound.world.Lantern;
import com.shardbound.model.Stats;
import com.shardbound.view.SessionView;
import com.shardbound.view.SessionView.AffinityView;
import com.shardbound.view.SessionView.DialogueView;
import com.shardbound.view.SessionView.EndingView;
import com.shardbound.view.SessionView.InventoryView;
import com.shardbound.view.SessionView.ItemView;
import com.shardbound.view.SessionView.JournalView;
import com.shardbound.view.SessionView.QuestView;
import com.shardbound.view.SessionView.ReputationView;
import com.shardbound.view.ToastView;
import com.shardbound.view.WeaponView;
import com.shardbound.view.WorldView;
import com.shardbound.battle.BattleContent;
import com.shardbound.battle.BattleOutcome;
import com.shardbound.battle.BattleState;
import com.shardbound.battle.CreepTemplate;
import com.shardbound.battle.Fighter;
import com.shardbound.battle.HitLine;
import com.shardbound.battle.Skill;
import com.shardbound.battle.StatusRule;
import com.shardbound.world.CreepSpawn;
import com.shardbound.content.GameContent;
import com.shardbound.item.Consumable;
import com.shardbound.item.Flask;
import com.shardbound.item.Inventory;
import com.shardbound.item.Item;
import com.shardbound.item.ItemStack;
import com.shardbound.item.Weapon;
import com.shardbound.model.Faction;
import com.shardbound.model.Npc;
import com.shardbound.quest.Quest;
import com.shardbound.quest.QuestStatus;
import com.shardbound.dialogue.Choice;
import com.shardbound.dialogue.DialogueNode;
import com.shardbound.world.AreaMap;
import com.shardbound.world.MapObject;
import com.shardbound.world.ObjectType;
import com.shardbound.world.World;
import com.shardbound.world.WorldPosition;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;

/**
 * Turns a GameState into the SessionView JSON shape (V2_SPEC §8). Every value
 * React shows is decided here, in Java: which choices are locked and why,
 * item order, quest order, usable items. Draining the toast queue makes
 * each toast appear exactly once.
 */
public class ViewBuilder {

    public static final int JOURNAL_SIZE = 20;

    private final GameContent content;

    public ViewBuilder(GameContent content) {
        this.content = content;
    }

    /** Full view for the current state. Time O(n) over the state's collections and the area's objects. */
    public SessionView build(GameState s) {
        DialogueNode node = s.currentNode() == null ? null : content.graph().node(s.currentNode());
        return new SessionView(
                s.sessionId(), s.mode(), s.demoMode(), world(s),
                s.mode() == Mode.DIALOGUE ? dialogue(s, node) : null,
                hud(s), inventory(s), quests(s), reputation(s), affinity(s), journal(s),
                drainToasts(s),
                battle(s),
                s.mode() == Mode.LANTERN ? lanternMenu(s) : null,
                s.mode() == Mode.SMITH ? smith(s, node) : null,
                s.mode() == Mode.CUTSCENE ? cutscene(s) : null,
                s.mode() == Mode.ENDED ? ending(s, node) : null,
                objective(s),
                s.offerReload());
    }

    /** The cutscene playing (P-68), its {@code say} lines chosen for this player: the first variant that holds. */
    private CutsceneView cutscene(GameState s) {
        Cutscene c = content.cutscenes().get(s.cutscene());
        List<CutsceneView.ActorView> actors = c.actors().stream()
                .map(a -> new CutsceneView.ActorView(a.id(), a.sprite(), a.x(), a.y(), a.facing(), a.name())).toList();
        List<CutsceneView.StepView> steps = new ArrayList<>();
        for (Cutscene.Step step : c.steps()) {
            String text = step.variants().stream().filter(v -> v.conditions().test(s)).map(Cutscene.Variant::text)
                    .findFirst().orElse(step.text());
            steps.add(new CutsceneView.StepView(step.kind().name(), step.actor(), step.speaker(), text,
                    step.path().stream().map(t -> new CutsceneView.TileView(t.x(), t.y())).toList(), step.facing(),
                    step.camera(), step.x(), step.y(), step.zoom(), step.ms(), step.track(), step.effect(), step.state()));
        }
        return new CutsceneView(c.id(), actors, steps);
    }

    /** The Lantern menu (P-61): the Lantern rested at, the player's level, Shards, attributes, stats and skills. */
    private LanternMenuView lanternMenu(GameState s) {
        Lantern lantern = content.world().lantern(s.lastLantern()).orElseThrow();
        Stats stats = s.stats();
        List<LanternMenuView.AttributeView> attributes = new ArrayList<>();
        for (Attribute attribute : Attribute.values()) {
            attributes.add(new LanternMenuView.AttributeView(attribute, stats.attributes().get(attribute)));
        }
        List<LanternMenuView.LoadoutSlotView> loadout = new ArrayList<>();
        List<String> slots = s.loadout();
        for (int slot = 0; slot < slots.size(); slot++) {
            Skill skill = slots.get(slot) == null ? null : content.battle().skills().get(slots.get(slot));
            loadout.add(skill == null ? new LanternMenuView.LoadoutSlotView(slot, null, null, null, 0)
                    : new LanternMenuView.LoadoutSlotView(slot, skill.id(), skill.name(), skill.element().name(), skill.fpCost()));
        }
        List<LanternMenuView.KnownSkillView> known = s.knownSkills().stream()
                .map(id -> content.battle().skills().get(id))
                .map(k -> new LanternMenuView.KnownSkillView(k.id(), k.name(), k.element().name(), k.fpCost(),
                        k.description()))
                .toList();
        ProgressionRules rules = content.progression();
        return new LanternMenuView(lantern.id(), lantern.name(), stats.level(), stats.shards(),
                new LevelUp(rules).cost(stats.level()), rules.levels().attributeMax(), attributes,
                statsOf(stats.derived(), s.inventory().equippedWeapon(), s.inventory().equippedUpgrade()), loadout, known);
    }

    /** The smith panel (P-73): the weapons carried, the equipped one first, then best first. */
    private SmithView smith(GameState s, DialogueNode node) {
        SmithRules smith = content.gear().smith();
        List<SmithView.SmithWeaponView> weapons = s.inventory().weaponsByTier().stream()
                .sorted(Comparator.comparing(w -> !w.id().equals(s.inventory().equippedWeaponId())))
                .map(w -> smithWeapon(s, w, smith)).toList();
        return new SmithView(content.npcs().get(node.speaker()).name(), s.stats().shards(), smith.maxUpgrade(), weapons);
    }

    private SmithView.SmithWeaponView smithWeapon(GameState s, Weapon weapon, SmithRules smith) {
        PlayerStats p = s.stats().derived();
        int upgrade = s.inventory().upgrade(weapon.id());
        boolean equipped = weapon.id().equals(s.inventory().equippedWeaponId());
        SmithRefusal refusal = Tempering.refusal(s, weapon, smith);
        if (refusal == SmithRefusal.MAX_LEVEL) {
            return new SmithView.SmithWeaponView(weaponView(p, weapon, upgrade), equipped, null, null, refusal);
        }
        SmithRules.Cost cost = smith.cost(upgrade);
        return new SmithView.SmithWeaponView(weaponView(p, weapon, upgrade), equipped,
                (int) Math.round(p.attackRating(weapon, upgrade + 1)),
                new SmithView.TemperCostView(cost.shards(), cost.materialId(),
                        content.items().get(cost.materialId()).name(), cost.materialQty(),
                        s.inventory().count(cost.materialId())),
                refusal);
    }

    /** The stats a level-up changes, for the menu and the preview (P-61). */
    public static LanternMenuView.StatsView statsOf(PlayerStats p, @Nullable Weapon weapon, int upgrade) {
        return new LanternMenuView.StatsView(p.maxHp(), p.maxFp(), p.defence(),
                (int) Math.round(p.attackRating(weapon, upgrade)),
                p.speed(), p.critPct(weapon));
    }

    /** The current objective (P-46): the first whose conditions hold; none once the game has ended. */
    private @Nullable String objective(GameState s) {
        if (s.mode() == Mode.ENDED) {
            return null;
        }
        return content.objectives().stream().filter(o -> o.conditions().test(s)).map(Objective::text).findFirst().orElse(null);
    }

    /** The area, its light state, the player, the NPCs present and the objects absent right now. */
    private WorldView world(GameState s) {
        WorldPosition p = s.position();
        World world = content.world();
        World.Area area = world.area(p.areaId());
        AreaMap map = world.mapOf(p.areaId());
        List<WorldView.NpcView> npcs = new ArrayList<>();
        List<WorldView.CreepView> creeps = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        List<WorldView.LanternView> lanterns = new ArrayList<>();
        List<WorldView.ChestView> chests = new ArrayList<>();
        List<WorldView.BossView> bosses = new ArrayList<>();
        for (MapObject o : map.objects()) {
            if (!WorldObjects.active(s, p.areaId(), o)
                    || (o.type() == ObjectType.CREEP_SPAWN && s.creeps().isDefeated(CreepRoster.key(p.areaId(), o.name())))) {
                hidden.add(o.name());                       // absent now, or a creep that is down until a respawn
            } else if (o.type() == ObjectType.NPC) {
                npcs.add(new WorldView.NpcView(o.name(), o.property("npcId"), map.centre(o.x()), map.centre(o.y())));
            } else if (o.type() == ObjectType.CREEP_SPAWN) {
                creeps.add(creep(s, p.areaId(), map, CreepSpawn.of(o)));
            } else if (o.type() == ObjectType.LANTERN) {
                Lantern lantern = Lantern.of(p.areaId(), o);
                lanterns.add(new WorldView.LanternView(o.name(), lantern.id(), lantern.name(), map.centre(o.x()),
                        map.centre(o.y()), s.flag(lantern.litFlag()) != 0));
            } else if (o.type() == ObjectType.BOSS) {
                BossTemplate boss = content.battle().bosses().get(o.property("bossId"));
                bosses.add(new WorldView.BossView(o.name(), boss.id(), boss.name(), boss.sprite(), map.centre(o.x()),
                        map.centre(o.y())));
            } else if (o.type() == ObjectType.CHEST) {
                chests.add(new WorldView.ChestView(o.name(), map.centre(o.x()), map.centre(o.y()),
                        s.flag(Chest.of(p.areaId(), o).flag()) != 0, Chest.isCache(o)));
            }
        }
        LostShards lost = s.lostShards();
        WorldView.LostShardsView lostShards = lost == null || !lost.areaId().equals(p.areaId()) ? null
                : new WorldView.LostShardsView(map.centre(lost.tileX()), map.centre(lost.tileY()), lost.amount());
        return new WorldView(area.id(), area.name(), area.region(), map.key(), lightState(s, world.regions().get(area.region())),
                new WorldView.PlayerView(p.x(), p.y(), p.facing()), npcs, creeps, hidden, lanterns, chests, bosses, lostShards);
    }

    private WorldView.CreepView creep(GameState s, String areaId, AreaMap map, CreepSpawn spawn) {
        String key = CreepRoster.key(areaId, spawn.name());
        CreepTemplate template = content.battle().creeps().get(spawn.template());
        return new WorldView.CreepView(spawn.name(), template.id(), template.name(), template.sprite(),
                s.creeps().level(key), map.centre(spawn.object().x()), map.centre(spawn.object().y()),
                spawn.aggroRadius(), s.creeps().wasFled(key), content.battle().rules().fleeIgnoreTiles());
    }

    /** The first light state whose flag is set; the last one is the default. */
    private static String lightState(GameState s, World.Region region) {
        for (World.LightState state : region.lightStates()) {
            if (state.flag() == null || s.flag(state.flag()) != 0) {
                return state.id();
            }
        }
        return region.lightStates().getLast().id();
    }

    private DialogueView dialogue(GameState s, DialogueNode node) {
        List<ChoiceView> choices = choices(s, node);
        return new DialogueView(node.id(), node.title(), node.speaker(), node.body(), choices, isMessage(node, choices));
    }

    /** One unlocked option that ends the dialogue and changes nothing: a message to close, not a choice. */
    private boolean isMessage(DialogueNode node, List<ChoiceView> shown) {
        if (shown.size() != 1 || shown.getFirst().locked()) {
            return false;
        }
        Choice only = content.graph().choicesFrom(node.id()).stream()
                .filter(c -> c.id() == shown.getFirst().id()).findFirst().orElseThrow();
        return only.endsDialogue() && only.effects().isEmpty();
    }

    /** Locked choices keep their reason, unless hidden_when_locked. O(k · c). */
    private List<ChoiceView> choices(GameState s, DialogueNode node) {
        List<ChoiceView> result = new ArrayList<>();
        for (Choice choice : content.graph().choicesFrom(node.id())) {
            boolean locked = !choice.conditions().test(s);
            if (locked && choice.hiddenWhenLocked()) {
                continue;
            }
            result.add(new ChoiceView(choice.id(), choice.label(), locked,
                    locked ? choice.conditions().describe() : null));
        }
        return result;
    }

    private HudView hud(GameState s) {
        var st = s.stats();
        Weapon weapon = s.inventory().equippedWeapon();
        int upgrade = s.inventory().equippedUpgrade();
        return new HudView(st.hp(), st.maxHp(), st.fp(), st.maxFp(), st.gold(), st.shards(), st.level(),
                (int) Math.round(st.derived().attackRating(weapon, upgrade)), st.derived().defence(),
                weapon == null ? null : weaponView(st.derived(), weapon, upgrade), quickSlots(s));
    }

    /** The four quick slots (P-74); an item whose stack ran out stays, at 0. */
    private List<HudView.QuickSlotView> quickSlots(GameState s) {
        List<HudView.QuickSlotView> result = new ArrayList<>();
        List<@Nullable String> slots = s.quickSlots();
        for (int slot = 0; slot < slots.size(); slot++) {
            Item item = slots.get(slot) == null ? null : content.items().get(slots.get(slot));
            if (item == null) {
                result.add(new HudView.QuickSlotView(slot, null, null, null, 0, null, false, null));
                continue;
            }
            Integer maxQty = item instanceof Flask flask ? s.maxCharges(flask) : null;
            int qty = item instanceof Flask ? s.flaskCharges(item.id()) : s.inventory().count(item.id());
            ItemRefusal refusal = qty > 0 ? ItemUse.refusal(s, item) : null;
            result.add(new HudView.QuickSlotView(slot, item.id(), item.name(), item.type().name(), qty, maxQty,
                    s.mode().allowsBag() && qty > 0 && refusal == null, refusal));
        }
        return result;
    }

    /** A weapon with the attack rating and crit this player would have with it (P-65). */
    public static WeaponView weaponView(PlayerStats p, Weapon weapon, int upgrade) {
        return new WeaponView(weapon.id(), weapon.name(), weapon.tier().name(), weapon.description(), weapon.base(),
                (int) Math.round(p.attackRating(weapon, upgrade)), p.critPct(weapon),
                weapon.strGrade(), weapon.dexGrade(), weapon.arcGrade(), upgrade);
    }

    /** Weapons best-first (Inventory.weaponsByTier), then everything else in pickup order. O(n log n). */
    private InventoryView inventory(GameState s) {
        Inventory inv = s.inventory();
        boolean outsideBattle = s.mode().allowsBag();
        List<ItemView> items = new ArrayList<>();
        for (Weapon weapon : inv.weaponsByTier()) {
            items.add(new ItemView(weapon.id(), weapon.name(), "WEAPON", weapon.description(), 1,
                    weapon.id().equals(inv.equippedWeaponId()),
                    weaponView(s.stats().derived(), weapon, inv.upgrade(weapon.id())),
                    null, null, false, null, null));
        }
        for (ItemStack<Item> stack : inv.stacksView()) {
            Item item = stack.item();
            if (item instanceof Weapon) {
                continue;
            }
            ItemRefusal refusal = ItemUse.refusal(s, item);
            if (item instanceof Flask flask) {
                int charges = s.flaskCharges(flask.id());
                items.add(new ItemView(flask.id(), flask.name(), item.type().name(), flask.description(), charges,
                        false, null, flask.healFor(s.stats().maxHp()), 0,
                        outsideBattle && charges > 0 && refusal == null, s.maxCharges(flask), charges > 0 ? refusal : null));
                continue;
            }
            Integer heal = item instanceof Consumable c ? c.heal() : null;
            Integer fp = item instanceof Consumable c ? c.fp() : null;
            boolean usable = outsideBattle && item instanceof Consumable && refusal == null;
            items.add(new ItemView(item.id(), item.name(), item.type().name(), item.description(), stack.qty(),
                    false, null, heal, fp, usable, null, refusal));
        }
        return new InventoryView(inv.usedSlots(), Inventory.CAPACITY, items);
    }

    /** Non-LOCKED quests in topological order (Kahn's algorithm, spec §6.5). O(q). */
    private List<QuestView> quests(GameState s) {
        List<QuestView> result = new ArrayList<>();
        for (String questId : content.questManager().logOrder()) {
            QuestStatus status = s.questStatus(questId);
            if (status == QuestStatus.LOCKED) {
                continue;
            }
            Quest quest = content.questManager().quest(questId);
            result.add(new QuestView(quest.id(), quest.title(), quest.description(), status.name(), quest.isMain()));
        }
        return result;
    }

    private List<ReputationView> reputation(GameState s) {
        List<ReputationView> result = new ArrayList<>();
        for (Faction faction : Faction.values()) {
            result.add(new ReputationView(faction.name(), faction.displayName(), s.reputation(faction)));
        }
        return result;
    }

    /** Only NPCs the player has affinity with (has met), in content order. O(npcs). */
    private List<AffinityView> affinity(GameState s) {
        List<AffinityView> result = new ArrayList<>();
        for (Npc npc : content.npcs().values()) {
            if (s.affinityView().containsKey(npc.id())) {
                result.add(new AffinityView(npc.id(), npc.name(), s.affinity(npc.id())));
            }
        }
        return result;
    }

    private List<JournalView> journal(GameState s) {
        List<JournalView> result = new ArrayList<>();
        for (Step step : s.recentHistory(JOURNAL_SIZE)) {
            DialogueNode node = content.graph().node(step.nodeId());
            Choice choice = content.graph().choiceById(step.choiceId());
            result.add(new JournalView(node == null ? step.nodeId() : node.title(),
                    choice == null ? "—" : choice.label()));
        }
        return result;
    }

    private List<ToastView> drainToasts(GameState s) {
        List<ToastView> result = new ArrayList<>();
        Queue<Toast> queue = s.toastQueue();
        while (!queue.isEmpty()) {
            Toast toast = queue.poll();
            result.add(new ToastView(toast.kind(), toast.text(), toast.tier(), toast.subject(), toast.upgrade()));
        }
        return result;
    }

    /** The battle in progress, or (once) the battle that just ended; null otherwise. */
    private @Nullable BattleView battle(GameState s) {
        BattleState b = s.mode() == Mode.BATTLE ? s.battle() : s.takeFinishedBattle();
        if (b == null) {
            return null;
        }
        BattleContent battle = content.battle();
        List<BattleView.SkillView> skills = new ArrayList<>();
        List<String> loadout = s.loadout();
        for (int slot = 0; slot < loadout.size(); slot++) {
            Skill skill = loadout.get(slot) == null ? null : battle.skills().get(loadout.get(slot));
            skills.add(skill == null ? new BattleView.SkillView(slot, null, null, null, 0, null, false)
                    : new BattleView.SkillView(slot, skill.id(), skill.name(), skill.element().name(), skill.fpCost(),
                            skill.description(), s.stats().fp() >= skill.fpCost()));
        }
        List<BattleView.BagItemView> bag = new ArrayList<>();
        for (ItemStack<Item> stack : quickSlottedFirst(s)) {
            if (stack.item() instanceof Flask f) {
                bag.add(new BattleView.BagItemView(f.id(), f.name(), s.flaskCharges(f.id()),
                        f.healFor(s.stats().maxHp()), 0, s.maxCharges(f), s.flaskCharges(f.id()) > 0 ? ItemUse.refusal(s, f) : null));
            } else if (stack.item() instanceof Consumable c) {
                bag.add(new BattleView.BagItemView(c.id(), c.name(), stack.qty(), c.heal(), c.fp(), null,
                        ItemUse.refusal(s, c)));
            }
        }
        List<BattleView.HitView> hits = new ArrayList<>();
        for (HitLine hit : b.hits()) {
            hits.add(new BattleView.HitView(hit.onPlayer(), hit.amount(), hit.crit(),
                    hit.affinity() == null ? null : hit.affinity().name(),
                    hit.status() == null ? null : hit.status().name(),
                    hit.element() == null ? null : hit.element().name(), hit.line()));
        }
        BattleView.RewardsView rewards = null;
        if (b.rewards() != null) {
            List<String> names = b.rewards().items().entrySet().stream()
                    .map(e -> content.items().get(e.getKey()).amount(e.getValue())).toList();
            rewards = new BattleView.RewardsView(b.rewards().shards(), names);
        }
        BattleView.MenuView menu = new BattleView.MenuView(b.canFlee(), skills, bag, s.stats().fp(), s.stats().maxFp());
        BossTemplate boss = b.enemy().boss();
        BattleView.BossBarView bossBar = boss == null ? null
                : new BattleView.BossBarView(boss.name(), b.enemy().phase(), boss.phases().get(1).atPct(), b.phaseLine());
        BraceCue cue = boss == null ? battle.brace() : boss.brace();
        BattleView.BraceView brace = b.telegraphMove() == null || b.outcome() != BattleOutcome.ONGOING ? null
                : new BattleView.BraceView(cue.warningFor(b.telegraphMove()), cue.guardDetail());
        return new BattleView(fighter(b.enemy(), battle, false), fighter(b.player(), battle, true), b.round(), b.text(),
                b.telegraph(), menu, hits, b.outcome() == BattleOutcome.ONGOING ? null : b.outcome().name(), rewards,
                b.telegraphMove(), bossBar, brace);
    }

    /** The bag as the BAG page lists it (P-74): the quick-slotted items in slot order, then the rest as found. */
    private static List<ItemStack<Item>> quickSlottedFirst(GameState s) {
        List<@Nullable String> slots = s.quickSlots();
        return s.inventory().stacksView().stream()
                .sorted(Comparator.comparingInt(stack -> {
                    int slot = slots.indexOf(stack.item().id());
                    return slot < 0 ? slots.size() : slot;
                }))
                .toList();
    }

    private static BattleView.FighterView fighter(Fighter f, BattleContent battle, boolean player) {
        List<BattleView.StatusView> statuses = new ArrayList<>();
        f.statuses().active().forEach((status, turns) -> {
            StatusRule rule = battle.status(status);
            statuses.add(new BattleView.StatusView(status.name(), rule.name(), rule.letter(), rule.icon(), turns));
        });
        return new BattleView.FighterView(f.name(), f.level(), f.hp(), f.maxHp(), statuses, f.sprite(),
                player ? null : f.family().name());
    }

    private EndingView ending(GameState s, DialogueNode node) {
        Ending ending = content.endingAtNode(node.id());
        String id = ending == null ? node.id() : ending.id();
        String title = ending == null ? node.title() : ending.title();
        return new EndingView(id, title, node.body(), s.endingSeconds(), s.endingsFound(), content.endings().size());
    }
}
