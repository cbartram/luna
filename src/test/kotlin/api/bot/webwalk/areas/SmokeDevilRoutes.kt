package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Castle Wars to the smoke devils.
 *
 * @author cbartram
 */
object SmokeDevilRoutes : AreaRoutes {
    override val routes = mapOf(Position(2440, 3090) to listOf(SubZone.SMOKE_DEVIL_DUNGEON))
}
