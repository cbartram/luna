package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.game.model.Position

/**
 * The ways over the Wilderness Ditch, from Edgeville, Varrock and Falador's side.
 *
 * @author cbartram
 */
object WildernessDitchRoutes : AreaRoutes {
    private val north = listOf(SubZone.ABYSS_ENTRY_MAGE)

    override val routes = mapOf(
        Position(3094, 3493) to north,
        Position(3214, 3424) to north,
        Position(2945, 3370) to north
    )

    override val anchors = listOf(Zone.WILDERNESS)
}
