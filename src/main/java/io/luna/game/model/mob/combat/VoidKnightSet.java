package io.luna.game.model.mob.combat;

import com.google.common.collect.ImmutableSet;
import io.luna.game.model.item.Equipment;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.combat.damage.CombatDamageType;

/**
 * The Void Knight equipment. The top, the robe, the gloves and one helm form a set, and the helm decides which style the
 * set boosts. A missing piece means no boost at all.
 * <p>
 * A boost multiplies the effective level, after the prayer, the stance and the fixed addition, and rounds down.
 *
 * @author cbartram
 */
public enum VoidKnightSet {
    MELEE(VoidKnightSet.MELEE_HELM, CombatDamageType.MELEE, 110, 110),
    RANGED(VoidKnightSet.RANGER_HELM, CombatDamageType.RANGED, 110, 110),
    MAGIC(VoidKnightSet.MAGE_HELM, CombatDamageType.MAGIC, 145, 100);

    public static final int TOP = 7973;
    public static final int ROBE = 7974;
    public static final int GLOVES = 7975;
    public static final int MAGE_HELM = 7976;
    public static final int RANGER_HELM = 7977;
    public static final int MELEE_HELM = 7978;

    /**
     * Every piece. Bots neither buy nor wear them.
     */
    public static final ImmutableSet<Integer> PIECES =
            ImmutableSet.of(TOP, ROBE, GLOVES, MAGE_HELM, RANGER_HELM, MELEE_HELM);

    private final int helm;
    private final CombatDamageType type;
    private final int accuracyPercent;
    private final int strengthPercent;

    VoidKnightSet(int helm, CombatDamageType type, int accuracyPercent, int strengthPercent) {
        this.helm = helm;
        this.type = type;
        this.accuracyPercent = accuracyPercent;
        this.strengthPercent = strengthPercent;
    }

    /**
     * The effective level of an attack roll, raised if {@code player} wears the set of {@code type}.
     */
    public static int accuracy(Player player, CombatDamageType type, int effectiveLevel) {
        VoidKnightSet set = worn(player, type);
        return set == null ? effectiveLevel : effectiveLevel * set.accuracyPercent / 100;
    }

    /**
     * The effective level of a maximum hit, raised if {@code player} wears the set of {@code type}. The magic set
     * raises accuracy only.
     */
    public static int strength(Player player, CombatDamageType type, int effectiveLevel) {
        VoidKnightSet set = worn(player, type);
        return set == null ? effectiveLevel : effectiveLevel * set.strengthPercent / 100;
    }

    private static VoidKnightSet worn(Player player, CombatDamageType type) {
        VoidKnightSet set = type == CombatDamageType.MELEE ? MELEE :
                type == CombatDamageType.RANGED ? RANGED : MAGIC;
        Equipment equipment = player.getEquipment();
        return equipment.computeIdForIndex(Equipment.HEAD) == set.helm &&
                equipment.computeIdForIndex(Equipment.CHEST) == TOP &&
                equipment.computeIdForIndex(Equipment.LEGS) == ROBE &&
                equipment.computeIdForIndex(Equipment.HANDS) == GLOVES ? set : null;
    }
}
