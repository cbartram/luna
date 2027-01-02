package game.item.toxic

import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import engine.combat.status.hooks.VenomStatusEffect
import game.combat.npcHooks.KrakenWeapons
import io.luna.game.model.def.EquipmentPoisonDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.RandomUtils

/**
 * The venom that players put on others with the blowpipe, the trident of the swamp, the toxic staff and the serpentine helm.
 *
 * @author cbartram
 */
object PlayerVenom {

    /**
     * The chance of a hit with one of the weapons, and with one of them in the helm on a monster.
     */
    const val WEAPON = 0.25
    const val WEAPON_AND_HELM = 1.0

    /**
     * The chance that the helm gives on a monster with a poisoned weapon, and with any other melee weapon.
     */
    const val HELM_AND_POISON = 0.5
    const val HELM = 1.0 / 6

    /**
     * The chance that a hit of [type], which [attacker] launches at [victim] now, puts venom on it if it does damage.
     */
    @JvmStatic
    fun chance(attacker: Player, victim: Mob, type: CombatDamageType): Double {
        val helm = victim is Npc && SerpentineHelm.protects(attacker)
        return when {
            isToxic(attacker) -> if (helm) WEAPON_AND_HELM else WEAPON
            !helm -> 0.0
            isPoisoned(attacker, type) -> HELM_AND_POISON
            type == CombatDamageType.MELEE -> HELM
            else -> 0.0
        }
    }

    /**
     * Puts venom on the victim of [damage] with the [chance] of the attack.
     */
    @JvmStatic
    fun apply(damage: CombatDamage, chance: Double) {
        val victim = damage.victim
        if (chance <= 0.0 || !damage.isAccurate || damage.rawAmount <= 0 || !victim.isAlive) return
        if (RandomUtils.nextDouble() < chance) victim.status.add(VenomStatusEffect(victim), false)
    }

    private val TOXIC = setOf(ToxicBlowpipe.CHARGED, KrakenWeapons.Trident.SWAMP.charged, ToxicStaff.CHARGED)

    private fun isToxic(plr: Player): Boolean {
        val weapon = plr.equipment.weapon ?: return false
        return weapon.id in TOXIC && ChargedWeapons.contents(weapon).isNotEmpty()
    }

    private fun isPoisoned(plr: Player, type: CombatDamageType): Boolean = when (type) {
        CombatDamageType.MELEE -> isPoisoned(plr, Equipment.WEAPON)
        CombatDamageType.RANGED -> isPoisoned(plr, Equipment.WEAPON) || isPoisoned(plr, Equipment.AMMUNITION)
        else -> false
    }

    private fun isPoisoned(plr: Player, slot: Int): Boolean =
        plr.equipment[slot]?.let { EquipmentPoisonDefinition.ALL.get(it.id).isPresent } ?: false
}
