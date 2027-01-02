package io.luna.game.model.mob.combat;

import com.google.common.collect.ImmutableSet;
import io.luna.game.model.def.WeaponDefinition;

import static java.util.Objects.requireNonNull;

/**
 * The supported weapon interface categories used by the combat system.
 * <p>
 * Each weapon type represents a combat tab grouping that determines the available {@link CombatStyle} options,
 * interface layout, and related combat behavior for an equipped weapon.
 *
 * @author lare96
 */
public enum Weapon {

    /**
     * The staff weapon type.
     */
    STAFF,

    /**
     * The warhammer weapon type.
     */
    WARHAMMER,

    /**
     * The scythe weapon type.
     */
    SCYTHE,

    /**
     * The battleaxe weapon type.
     */
    BATTLEAXE,

    /**
     * The crossbow weapon type.
     */
    CROSSBOW,

    /**
     * The shortbow weapon type.
     */
    SHORTBOW,

    /**
     * The longbow weapon type.
     */
    LONGBOW,

    /**
     * The dagger weapon type.
     */
    DAGGER,

    /**
     * The sword weapon type.
     */
    SWORD,

    /**
     * The scimitar weapon type.
     */
    SCIMITAR,

    /**
     * The sickle weapon type.
     */
    SICKLE,

    /**
     * The longsword weapon type.
     */
    LONGSWORD,

    /**
     * The mace weapon type.
     */
    MACE,

    /**
     * The knife weapon type.
     */
    KNIFE,

    /**
     * The spear weapon type.
     */
    SPEAR,

    /**
     * The two-handed sword weapon type.
     */
    TWO_HANDED_SWORD,

    /**
     * The pickaxe weapon type.
     */
    PICKAXE,

    /**
     * The claws weapon type.
     */
    CLAWS,

    /**
     * The halberd weapon type.
     */
    HALBERD,

    /**
     * The unarmed weapon type.
     */
    UNARMED,

    /**
     * The whip weapon type.
     */
    WHIP,

    /**
     * The thrown axe weapon type.
     */
    THROWN_AXE,

    /**
     * The dart weapon type.
     */
    DART,

    /**
     * The javelin weapon type.
     */
    JAVELIN,

    /**
     * The dark bow, which fires two arrows at once and is slower than every other bow.
     */
    DARK_BOW,

    /**
     * A staff with a blade, which stabs, slashes and crushes, and autocasts like any other staff.
     */
    BLADED_STAFF,

    /**
     * A blowpipe, which shoots the darts that are inside it.
     */
    BLOWPIPE;

    /**
     * The weapons that autocast spells and that a mage holds.
     */
    public static final ImmutableSet<Weapon> STAVES = ImmutableSet.of(STAFF, BLADED_STAFF);

    /**
     * The weapons that fire what is worn in the ammunition slot.
     */
    public static final ImmutableSet<Weapon> BOWS = ImmutableSet.of(SHORTBOW, LONGBOW, CROSSBOW, DARK_BOW);

    /**
     * The cached definition representing this constant.
     */
    private WeaponDefinition def;

    /**
     * @return How many arrows an ordinary attack fires, which is 1 for everything but the dark bow.
     */
    public int getShots() {
        return this == DARK_BOW ? 2 : 1;
    }

    /**
     * @return The cached definition representing this constant.
     */
    public WeaponDefinition getDef() {
        if (def == null) {
            def = requireNonNull(WeaponDefinition.getWeapons().get(this), this + " has no valid WeaponDefinition.");
        }
        return def;
    }
}