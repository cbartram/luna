package io.luna.game.model.def;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Defines a weapon that holds items, such as runes or darts, and uses them up as it attacks.
 * <p>
 * The weapon has an id for when it is empty and one for when it is charged, which may be the same. A ranged weapon
 * marks one hold as its ammunition, and then fires what is in that hold instead of what is in the quiver.
 *
 * @param emptyId The id of the empty weapon.
 * @param chargedId The id of the charged weapon.
 * @param checkOption The item menu slot (1 to 4) of "Check", if the weapon has one.
 * @param unchargeOption The item menu slot (1 to 5) of "Uncharge", if the weapon has one.
 * @param holds What the weapon can hold.
 * @param unchargeDestroys Whether the items inside are lost when a player takes the charges out.
 * @author cbartram
 */
public record ChargedWeaponDefinition(int emptyId, int chargedId, OptionalInt checkOption,
                                      OptionalInt unchargeOption, ImmutableList<Hold> holds,
                                      boolean unchargeDestroys) {

    /**
     * Creates a weapon that gives back what is inside when it is uncharged.
     */
    public ChargedWeaponDefinition(int emptyId, int chargedId, OptionalInt checkOption, OptionalInt unchargeOption,
                                   ImmutableList<Hold> holds) {
        this(emptyId, chargedId, checkOption, unchargeOption, holds, false);
    }

    /**
     * One compartment of a weapon. It takes one kind of item at a time.
     *
     * @param name The name of the hold, such as "darts".
     * @param items The ids of the items that it accepts.
     * @param capacity The most items that it holds.
     * @param perUse The items that one attack takes.
     * @param useChance The chance, above 0 and at most 1, that an attack uses its items up.
     * @param ammo Whether the weapon fires what is in this hold.
     * @param activation The items that have to be inside before the weapon works. No attack uses them.
     * @author cbartram
     */
    public record Hold(String name, ImmutableSet<Integer> items, int capacity, int perUse, double useChance,
                       boolean ammo, int activation) {

        /**
         * A hold whose items are not fired.
         */
        public Hold(String name, ImmutableSet<Integer> items, int capacity, int perUse, double useChance) {
            this(name, items, capacity, perUse, useChance, false, 0);
        }
    }

    /**
     * All definitions, keyed by both the empty and the charged id.
     */
    private static volatile ImmutableMap<Integer, ChargedWeaponDefinition> all = ImmutableMap.of();

    /**
     * Replaces the loaded definitions.
     *
     * @param definitions The definitions. No id may belong to two of them.
     */
    public static void loadAll(Iterable<ChargedWeaponDefinition> definitions) {
        Map<Integer, ChargedWeaponDefinition> byId = new LinkedHashMap<>();
        for (ChargedWeaponDefinition def : definitions) {
            byId.put(def.emptyId, def);
            byId.put(def.chargedId, def);
        }
        all = ImmutableMap.copyOf(byId);
    }

    /**
     * @param id The empty or the charged id of a weapon.
     * @return The definition of that weapon.
     */
    public static Optional<ChargedWeaponDefinition> get(int id) {
        return Optional.ofNullable(all.get(id));
    }

    /**
     * @return Every loaded definition, once each.
     */
    public static ImmutableSet<ChargedWeaponDefinition> all() {
        return ImmutableSet.copyOf(all.values());
    }

    /**
     * @return The hold that the weapon fires, if it has one.
     */
    public Optional<Hold> ammoHold() {
        return holds.stream().filter(Hold::ammo).findFirst();
    }

    /**
     * @param itemId The id of an item.
     * @return The hold that accepts the item.
     */
    public Optional<Hold> holdFor(int itemId) {
        return holds.stream().filter(hold -> hold.items.contains(itemId)).findFirst();
    }
}
