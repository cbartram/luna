package game.combat.npcHooks.iorwerthDungeon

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
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The attacks of those monsters of the Iorwerth Dungeon that no monster of the 377 cache shares.
 *
 * @author cbartram
 */
object IorwerthDungeonMonsters {

    val WATERFIEND = ImportedNpcs.npc(2916)
    val MOSS_GIANT = ImportedNpcs.npc(8736)
    val WARRIORS = intArrayOf(ImportedNpcs.npc(9502), ImportedNpcs.npc(9503))

    /**
     * How far waterfiends attack from.
     */
    const val WATERFIEND_RANGE = 10

    /**
     * The giants only cast at somebody beside them, so they can be fought from a safe spot.
     */
    const val MOSS_GIANT_RANGE = 1

    /**
     * Casts [spell] with the animation and the highest hit of [npc].
     */
    fun cast(npc: Npc, other: Mob, spell: CombatSpell, range: Int): CombatAttack<Npc> {
        val look = spell.def
        return object : MagicCombatAttack<Npc>(npc, other, Animation(npc.combatDef().attackAnimation), null, look.projectile,
            look.endGraphic, look.endSound, spell, npc.combatDef().attackSpeed, range) {

            override fun spellMaxHit(): Int = attacker.combatDef().maximumHit
        }
    }

    /**
     * A splinter of ice, which Protect from Missiles stops and armour against magic wards off.
     */
    fun ice(npc: Npc, other: Mob): CombatAttack<Npc> =
        object : RangedCombatAttack<Npc>(npc, other, npc.combatDef().attackAnimation, null,
            AmmoType.ICE_ARROW.def.projectile::apply, null, npc.combatDef().attackSpeed, WATERFIEND_RANGE) {

            override fun calculateDamage(other: Mob): CombatDamage =
                CombatDamageRequest.Builder(attacker, other, CombatDamageType.RANGED)
                    .setBaseMaxHit(attacker.combatDef().maximumHit)
                    .setBaseAccuracy(CombatFormula.calculateMagicDefendedRangedHitChance(attacker, other))
                    .build().resolve()
        }
}
