package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways into Sophanem, from the carpet at its north gate and over the bridge from Menaphos.
 *
 * @author cbartram
 */
object SophanemRoutes : AreaRoutes {

    override val routes = mapOf(
        Position(3286, 2813) to listOf(SubZone.SOPHANEM, SubZone.MENAPHOS),
        Position(3244, 2813) to listOf(SubZone.SOPHANEM))
}
