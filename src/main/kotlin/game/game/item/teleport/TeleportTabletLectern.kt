package game.item.teleport

import api.predef.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Where tablets are made. There are no houses to build a lectern in, so the books of the Wizards' Tower library serve.
 *
 * @author cbartram
 */
object TeleportTabletLectern {

    /**
     * The bookcases of the Wizards' Tower library. No other bookcase on the map has these ids.
     */
    val BOOKCASES = listOf(12539, 12540)

    /**
     * Asks which tablet to make. The make interface shows at most five items, so the six come in two groups.
     */
    fun open(plr: Player) {
        val (near, far) = TeleportTablet.entries.chunked(3)
        plr.newDialogue()
            .options("Varrock, Lumbridge or Falador.", { choose(it, near) },
                     "Camelot, Ardougne or Watchtower.", { choose(it, far) })
            .open()
    }

    /**
     * Opens the make interface for [tablets].
     */
    private fun choose(plr: Player, tablets: List<TeleportTablet>) {
        plr.overlays.open(object : MakeItemDialogue(*tablets.map { it.id }.toIntArray()) {
            override fun make(player: Player, id: Int, index: Int, forAmount: Int) {
                player.submitAction(MakeTeleportTabletAction(player, tablets[index], forAmount))
            }
        })
    }
}
