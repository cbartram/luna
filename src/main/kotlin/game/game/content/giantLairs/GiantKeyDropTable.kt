package game.content.giantLairs

import api.drops.DropTable
import api.drops.DropTableItem
import api.drops.DropTableItemList
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.Entity
import io.luna.game.model.mob.Mob

/**
 * The roll for the [key] to a lair that comes on top of the other drops of a giant. Giants in the Wilderness give it more
 * often.
 *
 * @param usual How often a giant gives it elsewhere.
 * @param inWilderness How often a giant in the Wilderness gives it.
 * @author cbartram
 */
class GiantKeyDropTable(private val key: Int, private val usual: Double, private val inWilderness: Double) : DropTable() {

    override fun computeTable(mob: Mob?, source: Entity?): DropTableItemList =
        listOf(DropTableItem(key, 1..1, if (mob != null && mob.inWilderness()) inWilderness else usual))

    override fun computePossibleItems(): DropTableItemList = computeTable(null, null)
}
