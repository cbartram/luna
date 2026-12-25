package api.drops

import io.luna.game.model.Entity
import io.luna.game.model.mob.Mob

/**
 * A [table] whose items come as often as [boost] says, whatever they are worked out from.
 *
 * @author cbartram
 */
internal class BoostedDropTable(private val table: DropTable, private val boost: DropBoost) : DropTable(table.chance) {

    override fun canRollOnTable(mob: Mob?, source: Entity?): Boolean = table.canRollOnTable(mob, source)

    override fun computeTable(mob: Mob?, source: Entity?): DropTableItemList = boost.apply(table.computeTable(mob, source))

    override fun computePossibleItems(): DropTableItemList = boost.apply(table.computePossibleItems())
}
