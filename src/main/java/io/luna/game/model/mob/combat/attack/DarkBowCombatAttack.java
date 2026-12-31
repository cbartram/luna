package io.luna.game.model.mob.combat.attack;

import game.player.Sound;
import io.luna.game.model.LocalProjectile;
import io.luna.game.model.Position;
import io.luna.game.model.def.AmmoDefinition;
import io.luna.game.model.item.Equipment;
import io.luna.game.model.item.Item;
import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.block.Graphic;
import io.luna.game.model.mob.combat.RangedAmmoRecovery;
import io.luna.game.model.mob.combat.damage.CombatDamage;
import io.luna.game.model.mob.combat.damage.CombatDamageAction;

/**
 * An attack with the dark bow, which fires two arrows at once. Each arrow has its own accuracy and damage roll, its own
 * hit, and its own chance to break, to return through a device of Ava or to fall to the ground. With a single arrow left
 * the bow fires that one.
 * <p>
 * The second arrow flies longer than the first. The flight times follow the hit delays of the Old School wiki.
 *
 * @author cbartram
 */
public class DarkBowCombatAttack extends PlayerRangedCombatAttack {

    /**
     * The client cycle on which both arrows leave the bow.
     */
    private static final int LAUNCH_CYCLE = 41;

    /**
     * The roll of the second arrow, or {@code null} if only one is fired.
     */
    private CombatDamage secondDamage;

    /**
     * The second arrow, including its poison.
     */
    private Item secondArrow;

    /**
     * Creates a new {@link DarkBowCombatAttack} with the worn arrows and the selected style.
     *
     * @param attacker The attacking player.
     * @param victim The mob being attacked.
     */
    public DarkBowCombatAttack(Player attacker, Mob victim) {
        super(attacker, victim);
    }

    /**
     * @return {@code true} if at least two arrows are in the ammunition slot.
     */
    protected final boolean hasTwoArrows() {
        Item arrows = attacker.getEquipment().get(Equipment.AMMUNITION);
        return arrows != null && arrows.getAmount() > 1;
    }

    @Override
    protected Sound getAttackSound() {
        return hasTwoArrows() ? Sound.DARK_BOW_TWO_ARROWS : Sound.DARK_BOW_ONE_ARROW;
    }

    @Override
    public CombatDamage onAttack(CombatDamage damage) {
        secondDamage = null;
        secondArrow = null;

        // Both arrows are rolled and taken before the first one flies: the last arrow takes its strength with it, and a
        // device of Ava puts arrows back into the slot as they fly.
        boolean two = hasTwoArrows();
        CombatDamage second = two ? calculateDamage(victim) : null;
        int arrowId = attacker.getEquipment().computeIdForIndex(Equipment.AMMUNITION);
        CombatDamage first = super.onAttack(damage);
        if (first == null) {
            return null;
        }
        if (two && attacker.getCombat().getRanged().removeAmmo()) {
            secondDamage = second;
            secondArrow = new Item(arrowId, 1);
            AmmoDefinition arrows = getLaunchedAmmo();
            Graphic start = arrows.getDoubleGraphic();
            setEffects(start == null ? arrows.getStartGraphic() : start, arrows.getProjectile(), arrows.getEndGraphic());
        }
        return first;
    }

    @Override
    public void attack() {
        super.attack();
        if (secondDamage == null) {
            return;
        }
        // The experience of the first arrow was awarded as this attack started. That of the second one joins it.
        CombatDamage hit = awardLaunchExperience(secondDamage);
        LocalProjectile arrow = displaySecondArrow();
        int landingDelay = arrow.getEndCycle() / 30;
        RangedAmmoRecovery recovery = RangedAmmoRecovery.launch(attacker, secondArrow);
        if (recovery != null) {
            recovery.land(getLaunchedTargetPosition(), landingDelay);
        }
        victim.getCombat().getImpacts().schedule(landingDelay + 1,
                () -> victim.submitAction(new CombatDamageAction(hit, this, true)), interrupted -> { });
    }

    /**
     * Shows the second arrow.
     *
     * @return The flight that decides when the second arrow hits.
     */
    protected LocalProjectile displaySecondArrow() {
        LocalProjectile arrow = flight(attacker, victim, getLaunchedAmmo().getProjectileId(), true);
        arrow.display();
        return arrow;
    }

    /**
     * Builds the flight of one of the two arrows. The range to an NPC is measured to its closest tile.
     *
     * @param source The mob that fires.
     * @param target The mob that is fired at.
     * @param graphicId The graphic in flight.
     * @param second Whether this is the second arrow, which flies on a higher curve and arrives later.
     * @return The flight.
     */
    protected static LocalProjectile flight(Mob source, Mob target, int graphicId, boolean second) {
        Position from = source.getPosition();
        Position to = target.getPosition();
        int size = target instanceof Npc ? Math.max(1, target.size()) : 1;
        int dx = Math.max(Math.max(to.getX() - from.getX(), from.getX() - (to.getX() + size - 1)), 0);
        int dy = Math.max(Math.max(to.getY() - from.getY(), from.getY() - (to.getY() + size - 1)), 0);
        int length = second ? 14 + Math.max(dx, dy) * 10 : 5 + Math.max(dx, dy) * 5;
        return LocalProjectile.followEntity(source.getContext())
                .setSourceEntity(source)
                .setTargetEntity(target)
                .setId(graphicId)
                .setTiming(LAUNCH_CYCLE, LAUNCH_CYCLE + length)
                .setStartHeight(40)
                .setEndHeight(36)
                .setInitialSlope(second ? 25 : 15)
                .setLaunchOffset(11)
                .build();
    }
}
