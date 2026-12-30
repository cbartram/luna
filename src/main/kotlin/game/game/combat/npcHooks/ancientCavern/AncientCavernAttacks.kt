package game.combat.npcHooks.ancientCavern

import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.game.model.mob.combat.attack.RangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * The attacks from a distance of the dragons in the Ancient Cavern.
 *
 * @author cbartram
 */
object AncientCavernAttacks {

    /**
     * How far the dragons attack from.
     */
    const val RANGE = 10

    /**
     * The highest hit of their magic and ranged attacks.
     */
    private const val MAX_HIT = 18

    /**
     * Casts [spell] with the attack animation of [npc].
     */
    fun magic(npc: Npc, other: Mob, spell: CombatSpell): CombatAttack<Npc> {
        val look = spell.def
        return object : MagicCombatAttack<Npc>(npc, other, Animation(npc.combatDef().attackAnimation), null,
            look.projectile, look.endGraphic, look.endSound, spell, npc.combatDef().attackSpeed, RANGE) {

            override fun spellMaxHit(): Int = MAX_HIT
        }
    }

    /**
     * A magical missile, which Protect from Missiles stops and armour against magic wards off.
     */
    fun ranged(npc: Npc, other: Mob): CombatAttack<Npc> =
        object : RangedCombatAttack<Npc>(npc, other, npc.combatDef().attackAnimation, null,
            AmmoType.RUNE_ARROW.def.projectile::apply, null, npc.combatDef().attackSpeed, RANGE) {

            override fun calculateDamage(other: Mob): CombatDamage =
                CombatDamageRequest.Builder(attacker, other, CombatDamageType.RANGED)
                    .setBaseMaxHit(MAX_HIT)
                    .setBaseAccuracy(CombatFormula.calculateMagicDefendedRangedHitChance(attacker, other))
                    .build().resolve()
        }
}
