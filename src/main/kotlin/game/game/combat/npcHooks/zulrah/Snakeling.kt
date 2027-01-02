package game.combat.npcHooks.zulrah

import game.combat.npcHooks.CombatCompanion
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.NpcAggressionProfile
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.CombatRestriction
import io.luna.util.parser.impl.ImportedNpcs

/**
 * A snakeling that hatched from one of Zulrah's orbs. It hunts her foe until it dies, which it does by itself after a
 * while, and together with her.
 *
 * @property casts Whether it uses Magic. It bites otherwise, and never does both.
 * @author cbartram
 */
class Snakeling(private val fight: ZulrahFight, position: Position, val casts: Boolean) :
    Npc(fight.foe.context, ImportedNpcs.npc(if (casts) MAGIC else MELEE), position), CombatCompanion, CombatRestriction {

    companion object {

        const val MELEE = 2045
        const val MAGIC = 2046

        /**
         * How long it lives if nobody kills it, which is 40 seconds, and how long it hatches.
         */
        const val LIFE_TICKS = 67
        const val HATCH_TICKS = 2

        private const val HATCHES = 2413
    }

    private var age = 0

    /**
     * Fights beside Zulrah, so that both may attack one player outside of multi combat.
     */
    override val leader: Mob
        get() = fight.boss

    init {
        respawnTicks = -1
        combat.retreatPolicy = RetreatPolicy.NONE
    }

    override fun canFight(opponent: Mob) = opponent === fight.foe

    override fun getAggressionProfile(): NpcAggressionProfile? = null

    /**
     * Comes out of its egg.
     */
    fun hatch() {
        animation(Animation(ImportedNpcs.animation(HATCHES), AnimationPriority.HIGH))
        combat.attackDelay = HATCH_TICKS
    }

    /**
     * Grows a tick older, keeps hunting the player, and returns whether it still lives.
     */
    fun grow(): Boolean {
        if (!isAlive || state != EntityState.ACTIVE) return false
        if (++age >= LIFE_TICKS) {
            perish()
            return false
        }
        if (age >= HATCH_TICKS && combat.target !== fight.foe) combat.attack(fight.foe)
        return true
    }

    /**
     * Dies without anybody's help.
     */
    fun perish() {
        if (isAlive && state == EntityState.ACTIVE) damage(health)
    }
}
