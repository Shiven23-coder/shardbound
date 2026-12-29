package com.shardbound.tools.sim;

import com.shardbound.battle.BattleAction;
import com.shardbound.content.GameContent;
import com.shardbound.engine.GameEngine;
import com.shardbound.engine.GameState;
import com.shardbound.progression.Attribute;
import com.shardbound.support.MutableClock;
import com.shardbound.view.SessionView;
import com.shardbound.world.Cell;
import com.shardbound.world.Facing;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Plays a new game in memory on the real engine, with a clock of its own: walking takes no time but is counted. */
final class EngineDriver implements GameDriver, AutoCloseable {

    /** The ground walked only fills the map (P-87), which this player does not look at. */
    private static final List<Cell> NOT_REPORTED = List.of();

    private final MutableClock clock = new MutableClock();
    private final GameEngine engine;
    private final GameState state;

    EngineDriver(GameContent content, long seed) {
        this.engine = new GameEngine(content, null, null, null, clock);
        this.state = engine.newGame(0, false, seed);
    }

    private Facing facing() {
        return state.position().facing();
    }

    @Override
    public SessionView view() {
        return engine.view(state);
    }

    @Override
    public void walked(Duration time) {
        clock.advance(time);
    }

    @Override
    public SessionView choose(int choiceId) {
        return engine.choose(state, choiceId);
    }

    @Override
    public SessionView exit(String exit, int x, int y) {
        return engine.exit(state, exit, x, y, facing(), NOT_REPORTED);
    }

    @Override
    public SessionView interact(String target, int x, int y) {
        return engine.interact(state, target, x, y, facing(), NOT_REPORTED);
    }

    @Override
    public SessionView encounter(String creep, int x, int y) {
        return engine.encounter(state, creep, x, y, facing(), NOT_REPORTED);
    }

    @Override
    public SessionView recover(int x, int y) {
        return engine.recover(state, x, y, facing(), NOT_REPORTED);
    }

    @Override
    public SessionView finishCutscene(String cutscene) {
        return engine.finishCutscene(state, cutscene);
    }

    @Override
    public SessionView battle(BattleAction action) {
        return engine.battleAction(state, action);
    }

    @Override
    public SessionView levelUp(Map<Attribute, Integer> raises) {
        return engine.levelUp(state, raises);
    }

    @Override
    public SessionView leaveLantern() {
        return engine.leaveLantern(state);
    }

    @Override
    public SessionView temper(String weapon) {
        return engine.temper(state, weapon);
    }

    @Override
    public SessionView leaveSmith() {
        return engine.leaveSmith(state);
    }

    @Override
    public SessionView equip(String weapon) {
        return engine.equip(state, weapon);
    }

    @Override
    public SessionView grantUpgrade(int upgrade) {
        state.inventory().setUpgrade(state.inventory().equippedWeaponId(), upgrade);
        return view();
    }

    @Override
    public void close() {
        engine.shutdown();
    }
}
