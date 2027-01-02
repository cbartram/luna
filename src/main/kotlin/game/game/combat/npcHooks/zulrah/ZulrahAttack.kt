package game.combat.npcHooks.zulrah

import engine.combat.status.hooks.VenomStatusEffect
import game.player.Sound
import io.luna.game.model.LocalProjectile
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.util.parser.impl.ImportedNpcs

/**
 * A projectile of Zulrah at the player, of Ranged or Magic. Damage and prayer count when she shoots. It puts venom on the
 * player unless it misses, also through a protection prayer.
 *
 * @author cbartram
 */
class ZulrahAttack(private val fight: ZulrahFight, val style: CombatDamageType) :
    CombatAttack<Npc>(fight.boss, fight.foe, InteractionPolicy.STANDARD_SIZE, ZulrahFight.ATTACK_TICKS) {

    companion object {

        const val RANGED_MOST = 41
        const val MAGIC_MOST = 30

        /**
         * Client cycles, of which a tick has 30, until something leaves her mouth, and how high that is.
         */
        const val LEAVES_AT = 20
        const val MOUTH_HEIGHT = 65

        private const val CYCLES_PER_TILE = 4
        private const val LEAST_FLIGHT = 25
        private const val RANGED_SPIT = 1044
        private const val MAGIC_SPIT = 1046

        /**
         * The client cycle in which an attack over [distance] tiles lands.
         */
        fun landsAt(distance: Int): Int = LEAVES_AT + LEAST_FLIGHT + CYCLES_PER_TILE * distance
    }

    override fun getNpcAttackSound(): Int = Sound.SNAKEHISS.id

    override fun calculateDamage(other: Mob): CombatDamage =
        CombatDamageRequest.builder(attacker, other, style)
            .setBaseMaxHit(if (style == CombatDamageType.RANGED) RANGED_MOST else MAGIC_MOST)
            .build().resolve()

    override fun attack() {
        val target = fight.foe
        val damage = nextDamage
        val source = fight.boss.centre()
        val landsAt = landsAt(source.computeLongestDistance(target.position))
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setSourcePosition(source)
            .setTargetEntity(target)
            .setId(ImportedNpcs.graphic(if (style == CombatDamageType.RANGED) RANGED_SPIT else MAGIC_SPIT))
            .setTiming(LEAVES_AT, landsAt)
            .setStartHeight(MOUTH_HEIGHT)
            .setEndHeight(31)
            .setInitialSlope(10)
            .build()
            .display()
        target.combat.impacts.schedule((landsAt + 29) / 30, {
            val shown = if (damage.amount.isPresent) damage
                else CombatDamageRequest.zero(attacker, target, CombatDamageType.MAGIC).resolve()
            target.submitAction(CombatDamageAction(shown, this, true))
            if (damage.isAccurate) target.status.add(VenomStatusEffect(target), false)
        }, {})
    }
}
