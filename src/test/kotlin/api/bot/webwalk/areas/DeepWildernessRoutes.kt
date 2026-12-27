package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways into the camps of the deep Wilderness, from Edgeville and Varrock.
 *
 * @author cbartram
 */
object DeepWildernessRoutes : AreaRoutes {
    private val camps = listOf(SubZone.WILDERNESS_MOSS_GIANTS, SubZone.CHAOS_ELEMENTAL_WILDERNESS,
                               SubZone.DEEP_WILDERNESS_GREATER_DEMONS)

    override val routes = mapOf(
        Position(3094, 3493) to camps,
        Position(3214, 3424) to camps
    )
}
