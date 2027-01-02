package game.combat.npcHooks.revenants

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.combat.magic.CombatSpellHandler
import api.combat.npc.dsl.NpcAttackCombatHookReceiver
import api.predef.*
import api.predef.ext.*
import engine.combat.prayer.CombatPrayer
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.CombatRestriction
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import java.util.concurrent.ThreadLocalRandom

/**
 * The fight of the revenants. They use melee, Ranged and Magic, mostly the one that their target withstands worst and
 * prays nothing against. Their Magic may freeze, and it hits everybody on the tile of their target. Below half health
 * they heal [HEAL] at most every [HEAL_COOLDOWN] ticks, between [MIN_HEALS] and [MAX_HEALS] times in one life.
 *
 * @author cbartram
 */
object Revenants {

    /**
     * The revenants, from the imp to the dragon.
     */
    val IDS: Set<Int> by lazy { SlayerTaskType.REVENANT.npcs }

    private const val HEAL = 20
    private const val HEAL_COOLDOWN = 15
    private const val MIN_HEALS = 8
    private const val MAX_HEALS = 25
    private const val FREEZE_TICKS = 8
    private const val FREEZE_CHANCE = 4
    private const val RANGE = 8

    /**
     * How many players a spell hits besides its target, if they stand on the same tile.
     */
    private const val MOST_STACKED = 9

    /**
     * The flash of lightning over a revenant that heals.
     */
    private const val HEAL_GRAPHIC = 346

    private class Healing(var left: Int, var readyAt: Long = 0)

    private var Npc.healing by Attr.nullableObj(Healing::class)

    /**
     * Heals [npc] if it is below half health and may.
     */
    private fun heal(npc: Npc) {
        if (npc.health * 2 >= npc.totalHealth) return
        val healing = npc.healing
            ?: Healing(ThreadLocalRandom.current().nextInt(MIN_HEALS, MAX_HEALS + 1)).also { npc.healing = it }
        val now = npc.world.currentTick
        if (healing.left <= 0 || now < healing.readyAt) return
        healing.left--
        healing.readyAt = now + HEAL_COOLDOWN
        npc.health = minOf(npc.health + HEAL, npc.totalHealth)
        npc.graphic(io.luna.game.model.mob.block.Graphic(HEAL_GRAPHIC, 100))
    }

    /**
     * The style to attack [victim] with. Protection prayers are avoided, and of the rest the one against the lowest
     * defence bonus comes twice as often as the others together.
     */
    private fun style(victim: Mob, melee: Boolean): CombatDamageType {
        val styles = mutableListOf(CombatDamageType.MAGIC, CombatDamageType.RANGED)
        if (melee) styles += CombatDamageType.MELEE
        val random = ThreadLocalRandom.current()
        if (victim !is Player) return styles.random()
        val open = styles.filterNot { victim.combat.prayers.isActive(protection(it)) }.ifEmpty { styles }
        if (random.nextInt(3) == 0) return open.random()
        return open.minBy { victim.equipment.getBonus(defence(it)) }
    }

    private fun protection(type: CombatDamageType) = when (type) {
        CombatDamageType.MAGIC -> CombatPrayer.PROTECT_FROM_MAGIC
        CombatDamageType.RANGED -> CombatPrayer.PROTECT_FROM_MISSILES
        else -> CombatPrayer.PROTECT_FROM_MELEE
    }

    private fun defence(type: CombatDamageType) = when (type) {
        CombatDamageType.MAGIC -> EquipmentBonus.MAGIC_DEFENCE
        CombatDamageType.RANGED -> EquipmentBonus.RANGED_DEFENCE
        else -> EquipmentBonus.CRUSH_DEFENCE
    }

    /**
     * The next attack of a revenant.
     */
    fun attack(receiver: NpcAttackCombatHookReceiver): CombatAttack<out Npc> = with(receiver) {
        heal(npc)
        val animation = npc.combatDef().attackAnimation
        when (style(other, canReachMelee())) {
            CombatDamageType.MELEE -> melee(animationId = animation, launch = { EthereumBracelet.absorb(it) })
            CombatDamageType.RANGED -> ranged(start = null, projectile = AmmoType.RUNE_ARROW.def.projectile::apply,
                                              animationId = animation, range = RANGE,
                                              launch = { EthereumBracelet.absorb(it) })

            else -> magic(npc, other, animation)
        }
    }

    /**
     * The other players on the tile of [victim] that [npc] may hurt. The caves are no multi combat area, but that does
     * not protect them.
     */
    internal fun stackedOn(npc: Npc, victim: Mob): List<Player> =
        if (victim !is Player) emptyList()
        else npc.world.locator.findPlayersOnTile(victim) {
            it !== victim && it.isAlive && it.combat.isAttackable && it.controllers.checkCombat(npc) &&
                CombatRestriction.permits(npc, it)
        }.take(MOST_STACKED)

    private fun magic(npc: Npc, other: Mob, animation: Int): CombatAttack<Npc> {
        val look = CombatSpell.ICE_BLITZ.def
        return object : MagicCombatAttack<Npc>(npc, other, Animation(animation), null, look.projectile, look.endGraphic,
                                               look.endSound, null, npc.combatDef().attackSpeed, RANGE) {

            override fun calculateDamage(other: Mob): CombatDamage =
                CombatDamageRequest.Builder(attacker, other, CombatDamageType.MAGIC)
                    .setBaseMaxHit(attacker.combatDef().maximumHit)
                    .build().resolve()

            override fun onAttack(damage: CombatDamage): CombatDamage? = EthereumBracelet.absorb(super.onAttack(damage))

            override fun secondaryHits(): List<CombatDamage> =
                stackedOn(attacker, victim).mapNotNull { EthereumBracelet.absorb(calculateDamage(it)) }

            override fun onDamageApplied(damage: CombatDamage) {
                super.onDamageApplied(damage)
                if (damage.rawAmount > 0 && ThreadLocalRandom.current().nextInt(FREEZE_CHANCE) == 0) {
                    CombatSpellHandler.immobilize(attacker, damage.victim, FREEZE_TICKS.ticks)
                }
            }
        }
    }
}
