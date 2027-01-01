package engine.combat.status.hooks

import api.combat.npc.NpcCombatHandler
import api.predef.ext.*
import com.google.gson.JsonObject
import engine.combat.status.StatusEffect
import engine.combat.status.StatusEffectType
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Hit.HitType

/**
 * Periodic venom damage status effect, the stronger form of [PoisonStatusEffect].
 *
 * Venom runs every `30` ticks. The first hit deals [FIRST_DAMAGE] and each one after it [DAMAGE_STEP] more, up to
 * [MAX_DAMAGE]. It never wears off by itself: a dose of antipoison turns it into poison of the same damage, and death
 * or a full cure ends it. [engine.combat.status.StatusAction.add] has the rules for how venom, poison and their cures
 * replace each other.
 *
 * @param mob The mob affected by venom.
 * @author cbartram
 */
class VenomStatusEffect(mob: Mob) :
    StatusEffect<Mob>(mob,
                      duration = 30.ticks,
                      type = StatusEffectType.VENOMED,
                      refreshable = false) {

    companion object {

        /**
         * The damage of the first venom hit.
         */
        const val FIRST_DAMAGE = 6

        /**
         * How much more damage each venom hit deals than the one before it.
         */
        const val DAMAGE_STEP = 2

        /**
         * The most damage that one venom hit deals.
         */
        const val MAX_DAMAGE = 20
    }

    /**
     * The damage of the next venom hit.
     */
    var nextDamage = FIRST_DAMAGE
        private set

    /**
     * Takes the place of [poison], whose next hit becomes the first venom hit.
     */
    fun replace(poison: PoisonStatusEffect) {
        countdown = poison.countdown
    }

    override fun startEffect(restored: Boolean) {
        if (mob is Player) {
            if (!restored) {
                mob.sendMessage("You have been poisoned by venom!")
            }
            PoisonStatusEffect.showVenomed(mob)
        }
    }

    override fun complete() {
        if (mob is Player) {
            PoisonStatusEffect.showPoisoned(mob, false)
        }
    }

    override fun run(): Boolean {
        val damage = if (mob is Npc) NpcCombatHandler.capPoisonDamage(mob, nextDamage) else nextDamage
        nextDamage = (nextDamage + DAMAGE_STEP).coerceAtMost(MAX_DAMAGE)
        if (damage > 0) {
            mob.damage(damage, HitType.VENOM)
        }
        return false
    }

    override fun load(obj: JsonObject?) {
        if (obj != null && mob is Player) {
            nextDamage = obj.get("damage").asInt.coerceIn(FIRST_DAMAGE, MAX_DAMAGE)
        }
    }

    override fun save(): JsonObject? {
        if (mob !is Player) return null
        val obj = JsonObject()
        obj.addProperty("damage", nextDamage)
        return obj
    }
}
