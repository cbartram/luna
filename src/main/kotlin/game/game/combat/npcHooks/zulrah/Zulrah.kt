package game.combat.npcHooks.zulrah

import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.NpcAggressionProfile
import io.luna.game.model.mob.combat.CombatRestriction

/**
 * Zulrah in the shrine of one player. She stays where the [fight] puts her and does only what it says.
 *
 * @author cbartram
 */
class Zulrah(val fight: ZulrahFight, position: Position) :
    Npc(fight.foe.context, ZulrahForm.SERPENTINE.id, position), CombatRestriction {

    init {
        respawnTicks = -1
        walking.isLocked = true
        combat.isDisabled = true
        combat.retreatPolicy = RetreatPolicy.NONE
    }

    /**
     * The tile below her head.
     */
    fun centre(): Position = position.translate(size() / 2, size() / 2)

    override fun canFight(opponent: Mob) = opponent === fight.foe

    override fun getAggressionProfile(): NpcAggressionProfile? = null
}
