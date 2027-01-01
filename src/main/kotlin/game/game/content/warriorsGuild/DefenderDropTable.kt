package game.content.warriorsGuild

import api.drops.DropTable
import api.drops.DropTableItem
import api.drops.DropTableItemList
import io.luna.game.model.Entity
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * The roll for a defender that comes on top of the other drops of a cyclops. A player only gets the one that is next
 * for them.
 *
 * @author cbartram
 */
class DefenderDropTable(private val room: CyclopsRoom) : DropTable() {

    override fun canRollOnTable(mob: Mob?, source: Entity?): Boolean =
        source is Player && Defender.droppedFor(source, room) != null

    override fun computeTable(mob: Mob?, source: Entity?): DropTableItemList =
        if (source is Player) listOfNotNull(Defender.droppedFor(source, room)).map(::drop) else emptyList()

    override fun computePossibleItems(): DropTableItemList = room.defenders.map(::drop)

    private fun drop(defender: Defender) = DropTableItem(defender.id, 1..1, room.chance)
}
