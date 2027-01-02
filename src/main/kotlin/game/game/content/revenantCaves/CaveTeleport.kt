package game.content.revenantCaves

import api.predef.*
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.action.Action
import io.luna.game.action.ActionType
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.state.CombatContext

/**
 * The wait before a teleport out of the Revenant Caves for a player who fights its monsters. [teleport] starts after
 * [WAIT_TICKS] ticks without an attack by one of them. The player is not locked, and gives the teleport up by moving.
 *
 * @author cbartram
 */
class CaveTeleport private constructor(plr: Player, private val teleport: TeleportAction) :
    Action<Player>(plr, ActionType.SOFT, false, 1) {

    companion object {

        /**
         * How long an attack by a monster holds a teleport up.
         */
        const val WAIT_TICKS = 2

        /**
         * Starts [teleport], after a wait if the player is attacked in the Revenant Caves.
         */
        fun Player.submitTeleport(teleport: TeleportAction) {
            when {
                position !in RevenantCaves.AREA || !combat.isAttackedByNpc(CombatContext.COMBAT_TIMER_TICKS) ->
                    submitAction(teleport)

                actions.first(CaveTeleport::class.java) == null && teleport.isAllowed() -> {
                    // A cast ends the fight, as it does when the teleport starts at once.
                    actions.interruptWeak()
                    submitAction(CaveTeleport(this, teleport))
                }
            }
        }
    }

    private val start = plr.position
    private var waited = 0

    override fun run(): Boolean {
        if (!mob.isAlive || mob.position != start) return true
        waited = if (mob.combat.isAttackedByNpc(1)) 0 else waited + 1
        if (waited < WAIT_TICKS) return false
        mob.submitAction(teleport)
        return true
    }
}
