package io.luna.game.model.mob.combat.state;

import api.item.charge.ChargedWeapons;
import game.content.duelArena.DuelController;

import io.luna.game.model.def.AmmoDefinition;
import io.luna.game.model.def.ChargedWeaponDefinition;
import io.luna.game.model.def.ChargedWeaponDefinition.Hold;
import io.luna.game.model.item.Equipment;
import io.luna.game.model.item.Item;
import io.luna.game.model.mob.Player;

import java.util.List;
import java.util.stream.Collectors;

import static io.luna.game.model.def.AmmoDefinition.UNEQUIPPED;
import static java.util.Objects.requireNonNullElse;

/**
 * Tracks and manages the ranged-ammunition state for a {@link Player}.
 * <p>
 * This class caches the player's currently active {@link AmmoDefinition} so ranged combat logic can efficiently
 * determine whether ammunition is available, whether the equipped weapon is compatible with that ammunition, and
 * which equipped item should be consumed after each attack.
 * <p>
 * The cached ammo state should be refreshed whenever the player's weapon or ammunition slot changes.
 * <p>
 * A charged weapon with an ammunition hold fires what is inside it. Its ammo is read from the worn weapon each time, as
 * the contents change without an equipment change.
 *
 * @author lare96
 */
public class PlayerRangedCombat {

    /**
     * The message sent when a ranged attack needs ammo and none is equipped.
     */
    public static final String NO_AMMO_MESSAGE = "There is no ammo left in your quiver.";

    /**
     * The message sent when the equipped ammo can't be fired from the equipped weapon.
     */
    public static final String WRONG_AMMO_MESSAGE = "You can't use that type of ammunition with this weapon.";

    /**
     * The player whose ranged combat state is being tracked.
     */
    private final Player player;

    /**
     * The ammo this player is currently using.
     * <p>
     * This may represent explicit ammunition equipped in the ammunition slot, an ammoless ranged weapon such as
     * thrown weapons, or {@link AmmoDefinition#UNEQUIPPED} when no valid ranged ammo state is currently available.
     */
    private AmmoDefinition ammo = UNEQUIPPED;

    /**
     * Creates a new ranged combat state container for a player.
     *
     * @param player The player this state belongs to.
     */
    public PlayerRangedCombat(Player player) {
        this.player = player;
    }

    /**
     * Consumes or processes ammunition for the player's current ranged attack.
     * <p>
     * This method validates the currently equipped weapon against the cached ammo state and then applies the
     * appropriate consumption behavior:
     * <ul>
     *     <li>If the weapon fires what is inside it, {@link #useLoadedAmmo()} takes one use from it.</li>
     *     <li>If no valid ammo is cached, the attack cannot proceed.</li>
     *     <li>If explicit ammunition is required, one item is removed from the ammunition slot.</li>
     *     <li>If the weapon is ammoless and stackable, one weapon item is removed from the weapon slot.</li>
     *     <li>If the weapon is a crystal bow, its degradable state is processed instead of removing an item stack
     *     directly.</li>
     *     <li>If the weapon is ammoless and neither stackable nor degradable, no item is consumed.</li>
     * </ul>
     *
     * @return {@code true} if ammo handling succeeded and the ranged attack may continue, {@code false} if the player
     * lacks valid ammo or is using incompatible ammunition.
     * @throws IllegalStateException If no ranged weapon is equipped or the cached ranged state is invalid for the current
     * equipment setup.
     */
    public boolean removeAmmo() {
        Item rangedWeapon = player.getEquipment().get(Equipment.WEAPON);
        if (rangedWeapon == null) {
            // With ranged there should always be a weapon equipped.
            throw new IllegalStateException("No weapon is currently equipped while in ranging combat state.");
        }

        int weaponId = rangedWeapon.getId();
        if (firesLoadedAmmo()) {
            return useLoadedAmmo() != null;
        } else if (ammo == UNEQUIPPED) {
            // We have a ranged weapon equipped but no ammo.
            player.sendMessage(NO_AMMO_MESSAGE);
            return false;
        } else if (ammo.isNeedsWeapon()) {
            // We have ammo and are using a weapon that requires explicit ammo.
            if (!ammo.getWeapons().contains(weaponId)) {
                // Weapon and ammo are incompatible.
                player.sendMessage(WRONG_AMMO_MESSAGE);
                return false;
            }
            // Decrement the ammo from the ammunition slot.
            Item ammoItem = player.getEquipment().get(Equipment.AMMUNITION);
            player.getEquipment().set(Equipment.AMMUNITION, decrementAmmo(ammoItem));
            return true;
        } else if (ammo.isAmmoless()) {
            if (weaponId == 732 && player.getControllers().getPrimary() instanceof DuelController) {
                return true;
            }
            // We are using a ranged weapon that doesn't require ammo.
            if (rangedWeapon.getItemDef().isStackable()) {
                // We are using a stackable weapon like knives or throwing axes.
                player.getEquipment().set(Equipment.WEAPON, decrementAmmo(rangedWeapon));
            }
            // It doesn't use ammo, or it degrades in a hook somewhere else.
            return true;
        }
        throw new IllegalStateException("No valid ranged ammo/weapon is equipped while in ranging combat state.");
    }

    /**
     * Takes one use from a weapon that fires what is inside it, from all of its holds. The player is told what is
     * missing if the shot can't happen, and nothing is used then.
     *
     * @return The items that were used up, without those that a use chance saved, or {@code null} if nothing can be
     * fired.
     * @throws IllegalStateException If the worn weapon doesn't fire what is inside it.
     */
    public List<Item> useLoadedAmmo() {
        Item weapon = player.getEquipment().get(Equipment.WEAPON);
        if (!firesLoadedAmmo()) {
            throw new IllegalStateException("The worn weapon doesn't fire what is inside it.");
        }
        List<Item> contents = ChargedWeapons.contents(weapon);
        String missing = ChargedWeaponDefinition.get(weapon.getId()).orElseThrow().holds().stream()
                .filter(hold -> contents.stream()
                        .noneMatch(item -> hold.items().contains(item.getId()) && item.getAmount() >= hold.perUse()))
                .map(Hold::name)
                .collect(Collectors.joining(" and "));
        if (!missing.isEmpty()) {
            player.sendMessage("Your " + weapon.getItemDef().getName() + " does not have enough " +
                    missing.toLowerCase() + ".");
            return null;
        }
        if (getAmmo() == UNEQUIPPED) {
            player.sendMessage(WRONG_AMMO_MESSAGE);
            return null;
        }
        return ChargedWeapons.use(player);
    }

    /**
     * @return Whether the worn weapon fires what is inside it, so that the quiver is ignored.
     */
    public boolean firesLoadedAmmo() {
        return ammoHold() != null;
    }

    /**
     * @return The stack of darts or arrows inside the worn weapon, or {@code null} if it has none or doesn't fire what
     * is inside it.
     */
    public Item getLoadedAmmo() {
        Hold hold = ammoHold();
        if (hold == null) {
            return null;
        }
        return ChargedWeapons.contents(player.getEquipment().get(Equipment.WEAPON)).stream()
                .filter(item -> hold.items().contains(item.getId()))
                .findFirst()
                .orElse(null);
    }

    /**
     * @return The ammunition hold of the worn weapon, or {@code null} if it has none.
     */
    private Hold ammoHold() {
        Equipment equipment = player.getEquipment();
        Item weapon = equipment == null ? null : equipment.get(Equipment.WEAPON);
        if (weapon == null) {
            return null;
        }
        return ChargedWeaponDefinition.get(weapon.getId()).flatMap(ChargedWeaponDefinition::ammoHold).orElse(null);
    }

    /**
     * Decrements an equipped ammo-bearing item by one.
     * <p>
     * If the resulting stack size reaches zero, {@code null} is returned so the equipment slot can be cleared.
     *
     * @param oldItem The item stack to decrement.
     * @return The decremented item stack, or {@code null} if the stack was exhausted.
     */
    private Item decrementAmmo(Item oldItem) {
        oldItem = oldItem.addAmount(-1);
        if (oldItem.getAmount() == 0) {
            // We've reached the last of the item.
            oldItem = null;
        }
        return oldItem;
    }

    /**
     * Refreshes the cached {@link AmmoDefinition} after a weapon or ammunition-slot equipment change.
     * <p>
     * Only changes to {@link Equipment#WEAPON} and {@link Equipment#AMMUNITION} are handled. Ammoless ranged weapons
     * take priority over the ammunition slot. Otherwise, the cached state falls back to the currently equipped ammo
     * item, or {@link AmmoDefinition#UNEQUIPPED} if no registered ammo is equipped.
     *
     * @param index The equipment slot that changed.
     */
    public void refreshAmmo(int index) {
        if (index == Equipment.WEAPON || index == Equipment.AMMUNITION) {
            int weaponId = player.getEquipment().computeIdForIndex(Equipment.WEAPON);
            int ammoId = player.getEquipment().computeIdForIndex(Equipment.AMMUNITION);
            AmmoDefinition ammoDef = AmmoDefinition.NO_AMMO_WEAPONS.getOrDefault(weaponId, UNEQUIPPED);
            if (ammoDef != UNEQUIPPED) {
                // New weapon is ammoless, takes priority.
                ammo = ammoDef;
                return;
            }
            // New weapon is not ammoless, fallback to ammunition slot.
            ammo = AmmoDefinition.AMMO_REQUIRING_WEAPONS.getOrDefault(ammoId, UNEQUIPPED);
        }
    }

    /**
     * Sets the cached ammo definition for this player.
     * <p>
     * This should usually only be used by combat or equipment systems that are synchronizing the cached ranged state
     * with the player's current equipment.
     *
     * @param ammo The ammo definition to cache.
     */
    public void setAmmo(AmmoDefinition ammo) {
        this.ammo = requireNonNullElse(ammo, UNEQUIPPED);
    }

    /**
     * @return The definition of what the next shot fires. This is the cached definition, unless the worn weapon fires
     * what is inside it. Then it is that of the dart or arrow inside, or {@link AmmoDefinition#UNEQUIPPED}.
     */
    public AmmoDefinition getAmmo() {
        if (!firesLoadedAmmo()) {
            return ammo;
        }
        Item loaded = getLoadedAmmo();
        if (loaded == null) {
            return UNEQUIPPED;
        }
        AmmoDefinition thrown = AmmoDefinition.NO_AMMO_WEAPONS.get(loaded.getId());
        return thrown != null ? thrown :
                AmmoDefinition.AMMO_REQUIRING_WEAPONS.getOrDefault(loaded.getId(), UNEQUIPPED);
    }
}
