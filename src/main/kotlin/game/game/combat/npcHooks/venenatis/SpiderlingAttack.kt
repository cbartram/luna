package game.combat.npcHooks.venenatis

import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The bite of a spiderling, which takes a prayer point whether it hits or not. It tells a player so the first time.
 *
 * @author cbartram
 */
class SpiderlingAttack(spiderling: Npc, target: Mob) :
    CombatAttack<Npc>(spiderling, target, InteractionPolicy.STANDARD_SIZE, spiderling.combatDef().attackSpeed) {

    private companion object {
        const val BITE = 6249
        const val PRAYER_DRAIN = 1
    }

    override fun calculateDamage(other: Mob): CombatDamage =
        CombatDamageRequest.builder(attacker, other, CombatDamageType.MELEE)
            .setBaseMaxHit(attacker.combatDef().maximumHit).build().resolve()

    override fun attack() {
        attacker.animation(Animation(ImportedNpcs.animation(BITE), AnimationPriority.HIGH))
        val target = victim
        if (target is Player && target.skill(Skill.PRAYER).level > 0) {
            VenenatisFight.drainPrayer(target, PRAYER_DRAIN)
            if ((attacker as? VenenatisFight.Spiderling)?.bitesFirst(target) != false) {
                target.sendMessage("The spiderling's bite drains your prayer.")
            }
        }
        target.submitAction(CombatDamageAction(nextDamage, this, true))
    }
}
