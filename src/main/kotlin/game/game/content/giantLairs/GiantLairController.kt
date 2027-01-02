package game.content.giantLairs

import game.content.privateLair.LairController
import game.content.privateLair.LairCopy
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * Looks after a player in the [lair] of a giant: sends the giant after them, and keeps the peace where it cannot go.
 *
 * @author cbartram
 */
open class GiantLairController(player: Player, copy: LairCopy, private val lair: GiantLair) :
    LairController(player, copy) {

    /**
     * How long the player has been in here.
     */
    private var ticks = 0

    override fun process() {
        ticks++
        lair.watch(copy, player, ticks)
    }

    override fun combat(victim: Mob): Boolean {
        if (!super.combat(victim)) return false
        if (copy.real(player.position)?.let(lair::isSafe) != true) return true
        player.sendMessage("You have to climb down first.")
        return false
    }
}
