package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.content.revenantCaves.RevenantCaves
import io.luna.game.model.Position

/**
 * The three ways into the Revenant Caves, each with a way back to where it started.
 *
 * @author cbartram
 */
object RevenantCavesRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = RevenantCaves.ENTRANCES.groupBy({ it.from }, { it.to })
}
