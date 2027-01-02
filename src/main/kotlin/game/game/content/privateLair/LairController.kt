package game.content.privateLair

import io.luna.game.model.Position
import io.luna.game.model.map.DynamicMapController
import io.luna.game.model.mob.Player

/**
 * Looks after a player inside of a [copy] of a [PrivateLair], and takes them out of it.
 *
 * @author cbartram
 */
open class LairController(player: Player, val copy: LairCopy) : DynamicMapController(player) {

    override fun enter(player: Player) = copy.entered(player)

    override fun exit(player: Player): Position {
        copy.left(player)
        // Somebody who teleported or respawned already is where they are going. The space around the copy is gone with it.
        return if (copy.map.assignedSpace.contains(player.position)) copy.lair.outside else player.position
    }

    override fun recovery(player: Player): Position = copy.lair.outside
}
