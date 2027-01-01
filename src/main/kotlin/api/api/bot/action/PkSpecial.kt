package api.bot.action

import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * A weapon whose special attack is worth saving for a fight against a player, and what the attack does. The numbers follow
 * the scripts in `game.combat.specialAttacks`.
 *
 * @param weapons All versions of the weapon.
 * @param type How it attacks.
 * @param hits How often it hits.
 * @param damage What it multiplies the maximum hit with.
 * @param accuracy What it multiplies the accuracy with.
 * @param instant Whether it does not wait for the last attack.
 * @author cbartram
 */
enum class PkSpecial(val weapons: Set<Int>, val type: CombatDamageType, val hits: Int = 1, val damage: Double = 1.0,
                     val accuracy: Double = 1.0, val instant: Boolean = false) {

    DRAGON_DAGGER(setOf(1215, 1231, 5680, 5698), CombatDamageType.MELEE, hits = 2, damage = 1.15, accuracy = 1.15),
    GRANITE_MAUL(setOf(4153), CombatDamageType.MELEE, instant = true),
    DRAGON_MACE(setOf(1434), CombatDamageType.MELEE, damage = 1.5, accuracy = 1.25),
    DRAGON_LONGSWORD(setOf(1305), CombatDamageType.MELEE, damage = 1.25),
    DRAGON_SCIMITAR(setOf(4587), CombatDamageType.MELEE, accuracy = 1.25),
    DRAGON_HALBERD(setOf(3204), CombatDamageType.MELEE, damage = 1.1),
    WHIP(setOf(4151), CombatDamageType.MELEE, accuracy = 1.25),
    MAGIC_SHORTBOW(setOf(861), CombatDamageType.RANGED, hits = 2),
    DARK_BOW(setOf(8116), CombatDamageType.RANGED, hits = 2, damage = 1.3),

    /**
     * An ordinary melee attack, to compare others with.
     */
    PLAIN(emptySet(), CombatDamageType.MELEE);

    companion object {
        private val byWeapon = entries.flatMap { special -> special.weapons.map { it to special } }.toMap()

        /**
         * Returns the special attack of [weapon], or `null` if it has none that bots plan for.
         */
        fun of(weapon: Int): PkSpecial? = byWeapon[weapon]
    }
}
