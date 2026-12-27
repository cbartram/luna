package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.game.model.Position

/**
 * The ways into Canifis, from the Slayer Tower and from the ghouls of Mort Myre.
 *
 * @author cbartram
 */
object CanifisRoutes : AreaRoutes {
    private val town = listOf(SubZone.CANIFIS_MAIN, SubZone.CANIFIS_MARKETPLACE, SubZone.CANIFIS_MUSHROOM_PATCH)

    override val routes = mapOf(
        Position(3429, 3538) to town,
        Position(3429, 3463) to town
    )

    override val anchors = listOf(Zone.CANIFIS)
}
