package game.skill.smithing.blurite

import api.predef.*
import api.predef.ext.*
import game.content.knightsSword.KnightsSword
import io.luna.game.model.mob.Player

/**
 * The metal of the Blurite crossbow. Its bars are made by using the ore on a furnace, and become nothing but crossbow
 * limbs. It is no `BarType`, because the smelting interface, the Blast Furnace and bots know no blurite.
 *
 * @author cbartram
 */
object Blurite {

    /**
     * The blurite ore identifier.
     */
    const val ORE = 668

    /**
     * The blurite bar identifier.
     */
    const val BAR = 8115

    /**
     * The Smithing level needed to smelt a bar, and the experience for it.
     */
    const val SMELT_LEVEL = 13
    const val SMELT_EXP = 8.0

    /**
     * Whether [player] has finished the quest that teaches working blurite. Tells the player if not.
     */
    fun canWork(player: Player): Boolean {
        if (!KnightsSword.isComplete(player)) {
            player.sendMessage("You need to complete The Knight's Sword to work blurite.")
            return false
        }
        return true
    }
}
