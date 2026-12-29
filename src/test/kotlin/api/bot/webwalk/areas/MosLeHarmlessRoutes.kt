package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the town of Mos Le'Harmless through the jungle into its cave, and back.
 *
 * @author cbartram
 */
object MosLeHarmlessRoutes : AreaRoutes {

    override val routes = mapOf(Position(3680, 2975) to listOf(SubZone.MOS_LE_HARMLESS_CAVE))
}
