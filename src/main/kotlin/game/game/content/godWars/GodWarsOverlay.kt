package game.content.godWars

import api.predef.ext.*
import com.google.common.collect.ImmutableSet
import game.combat.npcHooks.godWars.GodWarsArmies.God
import io.luna.game.model.Locatable
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.controller.PlayerAreaListener
import io.luna.game.model.mob.overlay.WalkableInterface

/**
 * The kill counts of the four armies, in the top right corner. The 377 cache has no interface for them, so they use the
 * one of the temple of Mort'ton, whose first line has room for all four and whose other lines stay empty.
 *
 * @author cbartram
 */
class GodWarsOverlay : WalkableInterface(4959) {

    companion object {

        private const val COUNTS = 4969

        /**
         * What the interface says in the temple, by widget.
         */
        private val TEMPLE_TEXT = mapOf(COUNTS to "* Temple Repair *", 4963 to "Repair State :", 4964 to "%1%",
                                        4965 to "Resources :", 4966 to "%1%", 4967 to "Sanctity:", 4968 to "%1%")

        /**
         * The lines of the overlay for [player], which the client breaks at each `\n`.
         */
        fun lines(player: Player): String =
            God.values().sortedBy { it.title }.joinToString("\\n") { "${it.title}: ${GodWarsDungeon.kills(player, it)}" }

        /**
         * Writes the counts of [player] into the overlay, if it is open.
         */
        fun refresh(player: Player) {
            if (!player.overlays.has(GodWarsOverlay::class.java)) return
            for (widget in TEMPLE_TEXT.keys) {
                player.sendText(if (widget == COUNTS) lines(player) else "", widget)
            }
        }
    }

    /**
     * Shows the overlay in the God Wars Dungeon, and gives the temple its text back on the way out.
     */
    object AreaListener : PlayerAreaListener() {

        override fun enter(plr: Player) {
            plr.overlays.open(GodWarsOverlay())
            refresh(plr)
        }

        override fun exit(plr: Player) {
            TEMPLE_TEXT.forEach { (widget, text) -> plr.sendText(text, widget) }
            // Another area may already have opened its overlay during this position change.
            if (plr.overlays.has(GodWarsOverlay::class.java)) {
                plr.overlays.closeWalkable()
            }
        }

        override fun computeLocatables(): ImmutableSet<Locatable> = ImmutableSet.of(GodWarsDungeon.AREA)
    }
}
