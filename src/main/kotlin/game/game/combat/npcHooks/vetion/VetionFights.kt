package game.combat.npcHooks.vetion

import api.bot.action.prayer.MonsterStyles
import api.combat.death.DeathHookHandler
import api.combat.npc.NpcCombatHandler.combat
import api.predef.ext.*
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * Runs the fights against Vet'ion and Calvar'ion, each of whom only needs his [VetionStats] and a call of [register].
 *
 * @author cbartram
 */
object VetionFights {

    private val fights = HashMap<Npc, VetionFight>()

    /**
     * Returns the running fight against [boss], or `null` if nobody has fought him in this life.
     */
    fun of(boss: Npc): VetionFight? = fights[boss]?.takeUnless { it.isOver() }

    /**
     * Returns the fight against [boss], which starts now if there is none.
     */
    private fun fight(boss: Npc, stats: VetionStats): VetionFight = of(boss) ?: VetionFight(boss, stats).also { fight ->
        fights[boss] = fight
        boss.world.schedule(1) { task ->
            if (fights[boss] !== fight) {
                task.cancel()
            } else if (!fight.process()) {
                fights.remove(boss)
                task.cancel()
            }
        }
    }

    /**
     * Makes both forms with the numbers of [stats] fight.
     */
    fun register(stats: VetionStats) {
        for (id in listOf(stats.first, stats.second)) {
            // No prayer stops his own attacks, only the bites of his hounds.
            MonsterStyles.watch(id) { CombatDamageType.MELEE }
            combat(id) {
                softenIndirectDamage = { npc, amount -> of(npc)?.soften(amount) ?: amount }
                attack { VetionAttack(fight(npc, stats), other) }
                defend {
                    animationId = null
                    damage = soften(fight(npc, stats), damage)
                }
            }
        }
        DeathHookHandler.addNpcHook(stats.first) {
            preDeath(reset = false) { (victim as Npc).let { fight(it, stats).fall() } }
            // Only the second form leaves loot and counts as a kill.
            death { }
            postDeath(reset = false) { (victim as Npc).let { fight(it, stats).enrage() } }
        }
    }

    private fun soften(fight: VetionFight, damage: CombatDamage?): CombatDamage? {
        val amount = damage?.rawAmount ?: return damage
        val left = fight.soften(amount)
        if (left == amount) return damage
        val request = if (left == 0) CombatDamageRequest.zero(damage.attacker, damage.victim, damage.type)
            else CombatDamageRequest.builder(damage.attacker, damage.victim, damage.type)
                .setBaseAccuracy(1.0).setBaseMaxHit(0).setFlatBonusDamage(left).build()
        return request.resolve()
    }
}
