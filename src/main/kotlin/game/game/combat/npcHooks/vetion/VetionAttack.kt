package game.combat.npcHooks.vetion

import game.player.Sound
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType

/**
 * One attack of Vet'ion or Calvar'ion. It never hits [target] by itself: [fight] hits whoever stands on the wrong tiles
 * when the lightning strikes or the shield comes down, and protection prayers do not help against either.
 *
 * @author cbartram
 */
class VetionAttack(private val fight: VetionFight, target: Mob) :
    CombatAttack<Npc>(fight.boss, target, FROM_AFAR, fight.boss.combatDef().attackSpeed) {

    private companion object {
        val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 8)
    }

    override fun calculateDamage(other: Mob): CombatDamage = CombatDamageRequest.zero(attacker, other).resolve()

    override fun getNpcAttackSound() = Sound.KALTHITE_LIGHTNING.id

    override fun attack() = fight.attack(victim)

    /**
     * Hits [player] with [amount], which never misses.
     */
    fun hit(player: Player, type: CombatDamageType, amount: Int) {
        val damage = CombatDamageRequest.builder(attacker, player, type)
            .setBaseAccuracy(1.0)
            .setBaseMaxHit(0)
            .setFlatBonusDamage(amount)
            .ignoreProtectionPrayers()
            .build().resolve()
        player.submitAction(CombatDamageAction(damage, this, true))
    }
}
