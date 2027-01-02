package game.combat.npcHooks.venenatis

import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.interact.InteractionPolicy

/**
 * The source of the hits of a sticky web. Standing in it does not make the target fight back.
 *
 * @author cbartram
 */
class VenenatisHazard(boss: Npc, target: Mob) :
    CombatAttack<Npc>(boss, target, InteractionPolicy.STANDARD_SIZE, 1) {

    override fun calculateDamage(other: Mob): CombatDamage = CombatDamageRequest.zero(attacker, other).resolve()

    override fun attack() {}

    override fun suppressesCombatEngagement(damage: CombatDamage) = true
}
