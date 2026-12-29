package com.shardbound.tools.sim;

import com.shardbound.battle.BattleAction;
import com.shardbound.progression.Attribute;
import com.shardbound.view.SessionView;

import java.time.Duration;
import java.util.Map;

/**
 * The buttons a player has. {@link RegionPlayer} decides only from the view each returns, so the same player can
 * drive the engine in memory or, later, the REST API. Positions are pixels, as the client sends them.
 */
interface GameDriver {

    SessionView view();

    /** Lets the time of a walk pass, for the server's speed check. */
    void walked(Duration time);

    SessionView choose(int choiceId);

    SessionView exit(String exit, int x, int y);

    SessionView interact(String target, int x, int y);

    SessionView encounter(String creep, int x, int y);

    SessionView recover(int x, int y);

    SessionView finishCutscene(String cutscene);

    SessionView battle(BattleAction action);

    SessionView levelUp(Map<Attribute, Integer> raises);

    SessionView leaveLantern();

    SessionView temper(String weapon);

    SessionView leaveSmith();

    SessionView equip(String weapon);

    /** Not a button: puts the weapon held at an upgrade the simulated player did not earn. */
    SessionView grantUpgrade(int upgrade);
}
