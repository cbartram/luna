package game.combat.npcHooks.revenants

import api.item.charge.ChargedWeapons
import api.predef.*
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMagicCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * The three weapons that revenants drop: Craw's bow, Viggora's chainmace and Thammaron's sceptre. They only attack with
 * [ETHER] inside, one for each attack, and are [BONUS_PERCENT] percent more accurate and stronger against the monsters of
 * the Wilderness. What they hold and what it takes to activate them is in `charged_weapons.jsonc`.
 *
 * @author cbartram
 */
object RevenantWeapons {

    const val BOW = 8120
    const val CHAINMACE = 8123
    const val SCEPTRE = 8126

    /**
     * The revenant ether that charges the weapons.
     */
    const val ETHER = 8127

    val CHARGED = setOf(BOW, CHAINMACE, SCEPTRE)

    /**
     * The weapons as revenants drop them, which can be worn but not used.
     */
    val UNCHARGED = setOf(8118, 8121, 8124)

    /**
     * What the weapons add to the accuracy and the highest hit against a monster in the Wilderness.
     */
    const val BONUS_PERCENT = 50

    private const val SCEPTRE_SPEED = 4
    private const val SCEPTRE_RANGE = 7

    /**
     * Whether the cache has the weapons. Older ones have another item, or none, under their numbers.
     */
    fun inCache(): Boolean = ItemDefinition.ALL.get(BOW).filter { it.name == "Craw's bow" }.isPresent

    /**
     * Whether [plr] wields one of the weapons and can't attack with it. The sceptre never stops a spell of their own.
     */
    fun isPowerless(plr: Player): Boolean {
        val weapon = plr.equipment.weapon ?: return false
        if (weapon.id !in UNCHARGED && weapon.id !in CHARGED || plr.combat.magic.isCasting) return false
        return ChargedWeapons.chargesLeft(weapon) == 0
    }

    /**
     * What to tell [plr], whose weapon [isPowerless].
     */
    fun powerlessMessage(plr: Player): String =
        if (ChargedWeapons.isCharged(plr.equipment.weapon)) "Your weapon is out of charges. Add revenant ether, or uncharge it."
        else "You need to use at least 1,000 revenant ether on your weapon to activate it."

    /**
     * Whether [plr] wields one of the weapons with a charge left.
     */
    fun isPowered(plr: Player): Boolean =
        plr.equipment.weapon.let { it != null && it.id in CHARGED && ChargedWeapons.chargesLeft(it) > 0 }

    /**
     * Whether the weapons are stronger against [victim].
     */
    fun hasBonus(victim: Mob): Boolean = victim is Npc && victim.inWilderness()

    /**
     * The highest hit of the sceptre's own spell for somebody with [magic], without the bonus.
     */
    fun sceptreMaxHit(magic: Int): Int = (magic / 3 - 8).coerceAtLeast(1)

    /**
     * Returns the attack of [plr] on [victim], or `null` if they cast a spell of their own.
     */
    fun attack(plr: Player, victim: Mob): CombatAttack<Player>? = when {
        plr.combat.magic.isCasting -> null
        plr.equipment.weapon?.id == BOW -> BowAttack(plr, victim)
        plr.equipment.weapon?.id == CHAINMACE -> ChainmaceAttack(plr, victim)
        else -> SceptreAttack(plr, victim, CombatSpell.FIRE_BLAST)
    }

    /**
     * The damage of an attack on [victim], with the bonus if it applies.
     */
    private fun request(attacker: Player, victim: Mob, type: CombatDamageType): CombatDamageRequest.Builder {
        val request = CombatDamageRequest.builder(attacker, victim, type)
        if (hasBonus(victim)) {
            request.setBaseAccuracy(CombatFormula.calculateHitChance(attacker, victim, type, 100 + BONUS_PERCENT, null))
            request.setPercentBonusStrength(BONUS_PERCENT / 100.0)
        }
        return request
    }

    /**
     * Takes the ether of one attack.
     *
     * @return `false` if there is none left, and the attack can't happen.
     */
    private fun useEther(attacker: Player): Boolean {
        if (ChargedWeapons.use(attacker) == null) return false
        if (ChargedWeapons.chargesLeft(attacker.equipment.weapon) == 0) {
            attacker.sendMessage("Your weapon has used its last charge.")
        }
        return true
    }

    private class ChainmaceAttack(attacker: Player, victim: Mob) :
        PlayerMeleeCombatAttack(attacker, victim, attacker.combat.styleDef) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MELEE).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? =
            if (useEther(attacker)) super.onAttack(damage) else null
    }

    private class BowAttack(attacker: Player, victim: Mob) : PlayerRangedCombatAttack(attacker, victim) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.RANGED).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? =
            if (useEther(attacker)) super.onAttack(damage) else null
    }

    /**
     * The spell of the sceptre, which needs no runes and looks like [look].
     */
    private class SceptreAttack(attacker: Player, victim: Mob, private val look: CombatSpell) :
        PlayerMagicCombatAttack(attacker, victim, look.def.castAnimation, look.def.startGraphic, look.def.projectile,
                                look.def.endGraphic, look.def.endSound, null, SCEPTRE_SPEED, SCEPTRE_RANGE) {

        override fun usesProjectileTiming() = true

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MAGIC)
                .setBaseMaxHit(sceptreMaxHit(attacker.magic.level)).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!useEther(attacker)) return null
            look.def.startSound?.let { attacker.playSound(it) }
            return damage
        }
    }
}
