package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import game.skill.smithing.Smithing
import io.luna.game.model.Position

/**
 * The ways from the willows south of Yanille into the town, to its bank, its stations and its fields.
 *
 * @author cbartram
 */
object YanilleRoutes : AreaRoutes {

    override val routes = mapOf(Position(2609, 3060) to listOf(
        SubZone.YANILLE_BANK_WORK_AREA, SubZone.YANILLE_ANVILS, SubZone.YANILLE_WEST_RANGE,
        SubZone.YANILLE_WATER, SubZone.YANILLE_MARKETPLACE, SubZone.YANILLE_HOPS, SubZone.YANILLE_FIREMAKING,
        SubZone.YANILLE_DAIRY_COW, SubZone.NORTH_YANILLE_COW_FIELD))

    override val work by lazy { mapOf(SubZone.YANILLE_ANVILS to (Smithing.ANVIL_OBJECTS to 2)) }

    override val anchors = listOf(Zone.YANILLE)
}
