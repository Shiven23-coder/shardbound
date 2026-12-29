package com.shardbound.engine;

import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleEngine;
import com.shardbound.content.GameContent;
import com.shardbound.event.EventBus;
import com.shardbound.exception.SaveIncompatibleException;
import com.shardbound.model.Faction;
import com.shardbound.quest.QuestStatus;
import com.shardbound.save.SaveCodec;
import com.shardbound.save.SaveSnapshot;
import com.shardbound.support.MutableClock;
import com.shardbound.web.IdempotencyKeys;
import com.shardbound.web.Requests;
import com.shardbound.world.AreaMap;
import com.shardbound.world.Facing;
import com.shardbound.world.WorldPosition;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Golden save files: every save format ever shipped must still load into the
 * CURRENT content. If a content change breaks one of these, it needs a save
 * upgrade, not a fixture edit.
 */
class SaveFixturesTest {

    private static GameSnapshots snapshots() {
        GameContent content = TestEngines.content();
        return new GameSnapshots(content, new BattleEngine(content.battle(), content.items()));
    }

    private static SaveSnapshot fixture(String name, int version) throws IOException {
        return SaveCodec.standard().readSave(Files.readString(Path.of("src/test/resources/saves/" + name)), version);
    }

    @Test
    void v1PrologueSaveLoadsIntoCurrentContent() throws IOException {
        GameState s = snapshots().restoreSave(fixture("v1/prologue-square.json", 1), "session", 7);
        assertEquals("p03", s.currentNode());
        assertEquals(Mode.DIALOGUE, s.mode());
        AreaMap square = TestEngines.content().world().mapOf("eldmere_square");
        assertEquals(WorldPosition.at("eldmere_square", square, square.spawn("from_lane").orElseThrow()), s.position());
        assertEquals(1, s.flag("dawn"), "the v1 square is after the storm night");
        assertEquals(s.stats().maxHp(), s.stats().hp(), "format 3 fills HP: v1's maximum was far lower (P-55)");
        assertEquals(s.stats().maxFp(), s.stats().fp());
        assertEquals(List.of("rending_cut", "crystal_pulse"), s.knownSkills());
        assertEquals("rusty_shortsword", s.inventory().equippedWeaponId());
        assertEquals(1, s.inventory().count("heartshard"));
        assertEquals(5, s.reputation(Faction.ELDMERE));
        assertEquals(10, s.affinity("corvin"));
        assertEquals(QuestStatus.ACTIVE, s.questStatus("q_strange_light"));
        assertEquals(List.of(new Step("p01", 1), new Step("p02", 3)), s.historyOldestFirst());
        assertEquals(95, s.playSeconds());
    }

    @Test
    void aV4SaveWakesWithTheLanternDraughtInsteadOfHealingDraughts() throws IOException {
        GameState s = snapshots().restoreSave(fixture("v3/lane-after-meadow.json", 3), "session", 7);
        assertEquals(Mode.WORLD, s.mode());
        assertEquals(0, s.inventory().count("healing_draught"), "retired in format 4 (P-63)");
        assertEquals(1, s.inventory().count("lantern_draught"));
        assertEquals(3, s.flaskCharges("lantern_draught"), "the flask starts full");
        assertEquals(1, s.inventory().count("energy_tonic"));
        assertEquals(131, s.stats().shards());
        assertEquals(63, s.stats().hp());
        assertNull(s.lastLantern(), "no Lantern rested at yet");
        assertNull(s.lostShards());
        assertTrue(s.creeps().isDefeated(CreepRoster.key("eldmere_cottage_lane", "meadow_creep_a")));
    }

    /** Written by 0.5.0's own code: the Rise after the Herald, the hatchet in hand and Brann's longsword won. */
    @Test
    void aSaveFromV050KeepsItsGearAndProgress() throws IOException {
        GameState s = snapshots().restoreSave(fixture("v4/rise-after-herald.json", 4), "session", 7);
        assertEquals(Mode.WORLD, s.mode());
        assertEquals("eldmere_ash_rise", s.position().areaId());
        assertEquals("woodcutter_hatchet", s.inventory().equippedWeaponId());
        assertEquals(1, s.inventory().count("iron_longsword"), "the Herald's reward");
        assertEquals(1, s.flag("herald_defeated"));
        assertEquals("ruins", s.lastLantern());
        assertEquals(2, s.flaskCharges("lantern_draught"));
        assertEquals(4, s.stats().level());
        assertEquals(2002, s.stats().shards());
        assertEquals(0, s.inventory().equippedUpgrade(), "format 5 starts every weapon at +0 (P-73)");
        assertEquals(Arrays.asList("lantern_draught", null, null, null), s.quickSlots(), "and binds the draught (P-74)");
    }

    /** Also written by 0.5.0: a run stored in the middle of the Herald fight, two rounds in. */
    @Test
    void aRunFromV050ResumesInTheMiddleOfTheHeraldFight() throws IOException {
        String json = Files.readString(Path.of("src/test/resources/saves/v4/run-herald-fight.json"));
        GameState s = snapshots().restoreRun(SaveCodec.standard().readRun(json, 4), "session", 7);
        assertEquals(Mode.BATTLE, s.mode());
        assertEquals("Ashen Herald", s.battle().enemy().boss().name());
        assertEquals(3, s.battle().round());
        assertEquals(166, s.battle().enemy().hp());
        assertEquals("lantern_draught", s.quickSlots().getFirst());
        assertEquals("woodcutter_hatchet", s.inventory().equippedWeaponId());
    }

    /** Written in format 5 (V6b): after Brann's lesson, the chests and caches on the way, and a rest that planted the seed. */
    @Test
    void aFormat5SaveKeepsItsTemperedWeaponSlotsAndPlantedSeed() throws IOException {
        GameState s = snapshots().restoreSave(fixture("v5/lane-smith-plus-one.json", 5), "session", 7);
        assertEquals(Mode.WORLD, s.mode());
        assertEquals("woodcutter_hatchet", s.inventory().equippedWeaponId());
        assertEquals(1, s.inventory().equippedUpgrade());
        assertEquals(0, s.inventory().upgrade("rusty_shortsword"));
        assertEquals(3, s.inventory().count("cinder_grit"));
        assertEquals(1, s.flag("brann_lesson"), "the free lesson is used");
        assertEquals(4, s.flaskCharges("lantern_draught"), "the Glimmer Seed's fourth draught");
        assertEquals(Arrays.asList(null, "lantern_draught", null, null), s.quickSlots(), "slots the player emptied stay empty");
    }

    /** Written by 0.6.0's own code: the Herald beaten, both Lanterns lit, a rat down on the way back to the Square. */
    @Test
    void aSaveFromV060KeepsTheHeraldsFallAndBothLanterns() throws IOException {
        GameState s = snapshots().restoreSave(fixture("v5/square-after-herald.json", 5), "session", 7);
        assertEquals(Mode.WORLD, s.mode());
        assertEquals("eldmere_square", s.position().areaId());
        assertEquals("woodcutter_hatchet", s.inventory().equippedWeaponId());
        assertEquals(5, s.inventory().count("cinder_grit"));
        assertEquals(1, s.flag("herald_defeated"));
        assertEquals(1, s.flag("lantern_lit_junction"));
        assertEquals(1, s.flag("lantern_lit_ruins"));
        assertEquals("ruins", s.lastLantern());
        assertEquals(1840, s.stats().shards());
        assertTrue(s.creeps().isDefeated(CreepRoster.key("eldmere_cottage_lane", "meadow_creep_a")));
        assertEquals(Map.of("eldmere_cottage_lane", List.of(), "eldmere_old_ruins", List.of(), "eldmere_square", List.of(),
                "eldmere_ash_rise", List.of()), s.explored().rowsView(),
                "format 6 knows the areas from the story and leaves the ground fogged (P-87); Mill Road was never visited");
        assertEquals(Map.of("ashen_herald", 1), s.bestiaryView(), "the one kill an older save records");
        assertEquals(Map.of(), s.playtest().bossAttemptsView(), "the counters start at zero, not at a guess from the flags");
        assertEquals(Map.of(), s.playtest().creepDeathsView());
    }

    /** Also written by 0.6.0: a run stored one round into a creep fight, the encounter's key still remembered. */
    @Test
    void aRunFromV060ResumesInTheMiddleOfTheCreepFight() throws IOException {
        GameState s = runFromV060();
        assertEquals(Mode.BATTLE, s.mode());
        assertEquals("storm_rat", s.battle().enemy().template().id());
        assertEquals(2, s.battle().round());
        assertEquals("eldmere_cottage_lane", s.position().areaId());
        assertEquals("woodcutter_hatchet", s.inventory().equippedWeaponId());
        assertEquals(Map.of("eldmere_cottage_lane", List.of(), "eldmere_old_ruins", List.of()), s.explored().rowsView());
        assertEquals(Map.of(), s.bestiaryView(), "the rat counts once this battle is over");
        GameEngine engine = TestEngines.inMemory(new MutableClock());
        s.setBus(new EventBus(s));
        while (s.mode() == Mode.BATTLE) {
            engine.battleAction(s, BattleAction.of(BattleAction.Kind.STRIKE));
        }
        assertEquals(Map.of("storm_rat", 1), s.bestiaryView());
    }

    /**
     * An encounter 0.6.0 applied whose answer was lost while the server moved to this version: the client's retry,
     * same key and no cells, must still be recognised (P-56), so the new field may not change an old request's hash.
     */
    @Test
    void aRequestAnsweredByV060IsStillRecognisedAsARepeat() throws IOException {
        GameState s = runFromV060();
        var body = new Requests.EncounterRequest("meadow_creep_a", s.position().x(), s.position().y(), Facing.LEFT, null);
        ActionKey retry = IdempotencyKeys.of("world/encounter", s.recentActions().entries().getFirst().key(), body);
        assertEquals(RecentActions.Match.REPEAT, s.recentActions().match(retry));
    }

    private static GameState runFromV060() throws IOException {
        String json = Files.readString(Path.of("src/test/resources/saves/v5/run-creep-fight.json"));
        return snapshots().restoreRun(SaveCodec.standard().readRun(json, 5), "session", 7);
    }

    @Test
    void restoringASnapshotLosesNothing() throws IOException {
        GameSnapshots snapshots = snapshots();
        // The first restore also fills in quests the save did not mention; after that it is a fixed point.
        SaveSnapshot once = snapshots.save(snapshots.restoreSave(fixture("v1/prologue-square.json", 1), "s", 7));
        SaveSnapshot twice = snapshots.save(snapshots.restoreSave(once, "s", 7));
        assertEquals(withoutTime(once), withoutTime(twice));
    }

    /** playSeconds keeps ticking between the two restores; everything else must match exactly. */
    private static SaveSnapshot withoutTime(SaveSnapshot s) {
        return new SaveSnapshot(s.currentNode(), s.world(), s.hp(), s.fp(), s.gold(), s.shards(), s.level(),
                s.attributes(), s.skills(), s.loadout(), s.creeps(), s.inventory(), s.equipped(), s.flags(),
                s.reputation(), s.affinity(), s.quests(), s.history(), s.rngSeed(), s.demoMode(), 0,
                s.flaskCharges(), s.lastLantern(), s.lostShards(), s.weaponUpgrades(), s.quickSlots(),
                s.explored(), s.bestiary(), s.playtest());
    }

    @Test
    void unknownContentIsRefused() throws IOException {
        SaveSnapshot original = fixture("v1/prologue-square.json", 1);
        SaveSnapshot gone = new SaveSnapshot("p999", original.world(), original.hp(), original.fp(), original.gold(),
                original.shards(), original.level(), original.attributes(), original.skills(), original.loadout(),
                original.creeps(), original.inventory(), original.equipped(), original.flags(), original.reputation(),
                original.affinity(), original.quests(), original.history(), original.rngSeed(), original.demoMode(),
                original.playSeconds(), original.flaskCharges(), original.lastLantern(), original.lostShards(),
                original.weaponUpgrades(), original.quickSlots(),
                original.explored(), original.bestiary(), original.playtest());
        assertThrows(SaveIncompatibleException.class, () -> snapshots().restoreSave(gone, "s", 7));
    }

    @Test
    void anUnknownAreaIsRefused() throws IOException {
        SaveSnapshot original = fixture("v1/prologue-square.json", 1);
        SaveSnapshot gone = new SaveSnapshot(original.currentNode(),
                new SaveSnapshot.WorldEntry("atlantis", null, 8, 8, "DOWN"), original.hp(), original.fp(),
                original.gold(), original.shards(), original.level(), original.attributes(), original.skills(),
                original.loadout(), original.creeps(), original.inventory(), original.equipped(), original.flags(),
                original.reputation(), original.affinity(), original.quests(), original.history(), original.rngSeed(),
                original.demoMode(), original.playSeconds(), original.flaskCharges(), original.lastLantern(),
                original.lostShards(), original.weaponUpgrades(), original.quickSlots(),
                original.explored(), original.bestiary(), original.playtest());
        assertThrows(SaveIncompatibleException.class, () -> snapshots().restoreSave(gone, "s", 7));
    }
}
