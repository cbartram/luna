package io.luna.game.model.mob.combat;

import game.item.toxic.ToxicBlowpipe;
import com.google.common.collect.ImmutableSet;
import io.luna.game.model.def.EquipmentDefinition;
import io.luna.game.model.item.Equipment;
import io.luna.game.model.item.Item;
import io.luna.game.model.mob.Player;
import io.luna.util.RandomUtils;
import io.luna.util.Rational;

/**
 * The capes of Ava in Draynor Manor, which bring fired ammunition back to the slot that it came from.
 * <p>
 * One in five projectiles breaks with or without a cape, see {@link RangedAmmoRecovery}. The chances here are those of
 * a projectile that did not break, so that of all projectiles the attractor returns 60% and drops 20%, and the
 * accumulator returns 72% and drops 8%.
 *
 * @author cbartram
 */
public enum AvasDevice {
    ATTRACTOR(8058, new Rational(3, 4)),
    ACCUMULATOR(8059, new Rational(9, 10));

    /**
     * The bodies whose metal keeps the magnet from working. Bronze and white armour, Initiate platemail and some others
     * that look like metal are not among them.
     */
    private static final ImmutableSet<Integer> MAGNETIC_BODIES = ImmutableSet.<Integer>builder()
            .add(1101, 1105, 1107, 1109, 1111, 1113, 3140) // Chainbodies from iron to dragon
            .add(1115, 1119, 1121, 1123, 1125, 1127) // Platebodies from iron to rune
            .add(2583, 2591, 2599, 2607, 2615, 2623) // Trimmed and gold trimmed platebodies
            .add(2653, 2661, 2669, 3481, 8205) // Platebodies of the gods, and the gilded one
            .add(4069, 4504, 4509) // Decorative armour
            .add(4712, 4868, 4869, 4870, 4871, 4872) // Ahrim's robetop
            .add(4720, 4892, 4893, 4894, 4895, 4896) // Dharok's platebody
            .add(4728, 4916, 4917, 4918, 4919, 4920) // Guthan's platebody
            .add(4749, 4964, 4965, 4966, 4967, 4968) // Torag's platebody
            .add(4757, 4988, 4989, 4990, 4991, 4992) // Verac's brassard
            .build();

    /**
     * The item that is worn as a cape.
     */
    private final int id;

    /**
     * The chance that a projectile which did not break returns to the player.
     */
    private final Rational returnChance;

    AvasDevice(int id, Rational returnChance) {
        this.id = id;
        this.returnChance = returnChance;
    }

    /**
     * Rolls whether the cape of a player brings back a projectile that did not break, and puts it into its slot then.
     * A blowpipe takes its darts back, and other weapons that fire what is inside of them get nothing from a cape.
     *
     * @param player The player who fired.
     * @param ammo The single projectile.
     * @param fromWeapon Whether the ammunition was inside the weapon, where it goes back to, and not in the hand or the quiver.
     * @return {@code true} if the projectile is back in its slot, {@code false} if it still has to land somewhere.
     */
    static boolean collect(Player player, Item ammo, boolean fromWeapon) {
        AvasDevice device = worn(player);
        if (device == null) {
            return false;
        }
        if (fromWeapon) {
            return RandomUtils.roll(device.returnChance) && ToxicBlowpipe.takeBack(player, ammo);
        }
        return hasRoom(player.getEquipment(), ammo) && RandomUtils.roll(device.returnChance) &&
                player.getEquipment().add(ammo);
    }

    /**
     * Finds the cape that works for a player at the moment.
     *
     * @param player The player.
     * @return The worn cape, or {@code null} if the player wears none, or a body that keeps it from working.
     */
    public static AvasDevice worn(Player player) {
        Equipment equipment = player.getEquipment();
        if (MAGNETIC_BODIES.contains(equipment.computeIdForIndex(Equipment.CHEST))) {
            return null;
        }
        int cape = equipment.computeIdForIndex(Equipment.CAPE);
        for (AvasDevice device : values()) {
            if (device.id == cape) {
                return device;
            }
        }
        return null;
    }

    /**
     * Determines if the slot of a projectile is empty or holds more of the same.
     */
    private static boolean hasRoom(Equipment equipment, Item ammo) {
        EquipmentDefinition definition = EquipmentDefinition.ALL.get(ammo.getId()).orElse(null);
        if (definition == null) {
            return false;
        }
        Item current = equipment.get(definition.getIndex());
        return current == null || current.getId() == ammo.getId() && !current.isDynamic();
    }

    /**
     * @return The item that is worn as a cape.
     */
    public int getId() {
        return id;
    }
}
