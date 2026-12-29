package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.game.model.Position

/**
 * The ways that bots walk on the Fremennik Isles: from the docks to the yaks, and from Neitiznot over the rope bridges to
 * Jatizso. The boats of Maria and Mord Gunnars are voyages, which the route test does not follow, so the ways start on the
 * docks.
 *
 * @author cbartram
 */
object FremennikIslesRoutes : AreaRoutes {

    override val routes = mapOf(Position(2311, 3781) to listOf(SubZone.NEITIZNOT_YAKS),
                                Position(2421, 3781) to listOf(SubZone.NEITIZNOT_YAKS))

    override val anchors = listOf(Zone.FREMENNIK_ISLES)
}
