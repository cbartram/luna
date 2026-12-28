package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Falador to Goblin Village and to Ice Mountain below the Black Knights' Fortress.
 *
 * @author cbartram
 */
object GoblinVillageRoutes : AreaRoutes {

    override val routes = mapOf(Position(2965, 3380) to listOf(SubZone.GOBLIN_VILLAGE, SubZone.ICE_MOUNTAIN))
}
