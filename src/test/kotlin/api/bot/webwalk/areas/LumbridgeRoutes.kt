package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import game.skill.mining.Ore
import game.skill.smithing.Smithing
import io.luna.game.model.Position

/**
 * The ways into Lumbridge, its farms and the swamp from Draynor Village and Al Kharid.
 *
 * @author cbartram
 */
object LumbridgeRoutes : AreaRoutes {

    private val places = listOf(SubZone.LUMBRIDGE_SWAMP, SubZone.SOUTH_LUMBRIDGE_MINE, SubZone.LUMBRIDGE_MILL_WHEAT,
                                SubZone.NORTH_LUMBRIDGE_COW_FIELD, SubZone.LUMBRIDGE_SHEEP_PEN,
                                SubZone.LUMBRIDGE_CHICKEN_COOP, SubZone.LUMBRIDGE_COW_PEN,
                                SubZone.LUMBRIDGE_DAIRY_COW, SubZone.EAST_LUMBRIDGE_DAIRY_COW,
                                SubZone.LUMBRIDGE_RIVER, SubZone.LUMBRIDGE_WOODLAND,
                                SubZone.NORTH_LUMBRIDGE_FARMING, SubZone.LUMBRIDGE_COURT_YARD,
                                SubZone.LUMBRIDGE_FURNACE)

    override val routes = mapOf(
        Position(3092, 3245) to places,
        Position(3270, 3167) to places)

    override val work
        get() = mapOf(
        SubZone.SOUTH_LUMBRIDGE_MINE to (Ore.COAL.rocks.map { it.first }.toSet() to 5),
            SubZone.LUMBRIDGE_FURNACE to (Smithing.FURNACE_OBJECTS to 1))

    override val anchors = listOf(Zone.LUMBRIDGE)
}
