package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways through the desert that pass the mining camp, from the Shantay Pass to the river further south and east.
 *
 * @author cbartram
 */
object MiningCampRoutes : AreaRoutes {
    override val routes = mapOf(
        Position(3304, 3110) to listOf(SubZone.ELID_CROCODILES_WEST_BANK, SubZone.DESERT_LIZARDS_NORTHWEST)
    )
}
