package com.shardbound.tools.sim;

import com.shardbound.battle.Affinity;
import com.shardbound.battle.BattleAction;
import com.shardbound.battle.BattleAction.Kind;
import com.shardbound.battle.Element;
import com.shardbound.battle.ElementChart;
import com.shardbound.battle.Family;
import com.shardbound.view.BattleView;
import com.shardbound.view.BattleView.BagItemView;
import com.shardbound.view.BattleView.FighterView;
import com.shardbound.view.BattleView.SkillView;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * What the player does in a battle, from the battle on screen alone: a draught when low, Guard against an announced
 * blow, else the best attack (a skill the enemy is weak to; one it does not resist when it resists Strike; Strike).
 * The profile's mistakes roll on the player's own dice and never touch the game's.
 */
final class BattlePolicy {

    /** What the player could have got wrong, and did. */
    static final class Mistakes {
        int telegraphs;
        int missedGuards;
        int lowTurns;
        int forgottenDrinks;
        int attacks;
        int randomAttacks;
    }

    private final SkillProfile profile;
    private final ElementChart chart;
    private final SplittableRandom dice;
    private final boolean guardsCreeps;
    private final Mistakes mistakes = new Mistakes();

    /** @param guardsCreeps false: guards only against bosses, as the bot before P-78 did */
    BattlePolicy(SkillProfile profile, ElementChart chart, long seed, boolean guardsCreeps) {
        this.guardsCreeps = guardsCreeps;
        this.profile = profile;
        this.chart = chart;
        this.dice = new SplittableRandom(seed).split();       // neighbouring seeds share nothing, nor do game and player
    }

    Mistakes mistakes() {
        return mistakes;
    }

    /** @param losses battles already lost to this enemy; the player learns its telegraphs from them */
    BattleAction choose(BattleView battle, int losses) {
        FighterView player = battle.player();
        if (player.hp() * 100 < player.maxHp() * profile.drinksBelowPct()) {
            BagItemView draught = battle.menu().bag().stream()
                    .filter(i -> i.maxQty() != null && i.heal() > 0 && i.qty() > 0).findFirst().orElse(null);
            if (draught != null) {
                mistakes.lowTurns++;
                if (!slips(profile.forgetsDrinkPct())) {
                    return BattleAction.item(draught.id());
                }
                mistakes.forgottenDrinks++;
            }
        }
        if (battle.brace() != null && (guardsCreeps || battle.boss() != null)) {
            mistakes.telegraphs++;
            if (!slips(profile.missesGuardPct() * Math.pow(1 - profile.learnsPct() / 100, losses))) {
                return BattleAction.of(Kind.GUARD);
            }
            mistakes.missedGuards++;
        }
        mistakes.attacks++;
        if (slips(profile.randomAttackPct())) {
            mistakes.randomAttacks++;
            return anyAttack(battle);
        }
        return bestAttack(battle);
    }

    /** Certain mistakes and none take no roll, so a perfect player's dice are never thrown. */
    private boolean slips(double pct) {
        return pct >= 100 || pct > 0 && dice.nextDouble() * 100 < pct;
    }

    private BattleAction anyAttack(BattleView battle) {
        List<BattleAction> attacks = new ArrayList<>(List.of(BattleAction.of(Kind.STRIKE)));
        battle.menu().skills().stream().filter(SkillView::usable).forEach(s -> attacks.add(BattleAction.skill(s.slot())));
        return attacks.get(dice.nextInt(attacks.size()));
    }

    private BattleAction bestAttack(BattleView battle) {
        Family family = Family.valueOf(battle.enemy().family());
        boolean strikeResisted = chart.affinity(family, Element.PHYSICAL) == Affinity.R;
        BattleAction best = BattleAction.of(Kind.STRIKE);
        boolean unresisted = false;
        for (SkillView skill : battle.menu().skills()) {
            if (skill.id() == null || !skill.usable()) {
                continue;
            }
            Affinity affinity = chart.affinity(family, Element.valueOf(skill.element()));
            if (affinity == Affinity.W) {
                return BattleAction.skill(skill.slot());
            }
            if (strikeResisted && affinity == Affinity.N && !unresisted) {
                best = BattleAction.skill(skill.slot());
                unresisted = true;
            }
        }
        return best;
    }
}
