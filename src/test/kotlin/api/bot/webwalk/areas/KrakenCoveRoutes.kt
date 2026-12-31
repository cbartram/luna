package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The way from the Piscatoris Fishing Colony through the cave into the Kraken Cove, and to its waterfiends.
 *
 * @author cbartram
 */
object KrakenCoveRoutes : AreaRoutes {

    override val climbs = listOf(Position(2277, 3611) to Position(2276, 9988),
                                 Position(2276, 9988) to Position(2278, 3610))

    override val routes = mapOf(Position(2335, 3687) to listOf(
        SubZone.KRAKEN_COVE, SubZone.KRAKEN_COVE_WATERFIENDS_WEST, SubZone.KRAKEN_COVE_WATERFIENDS_EAST))

    override val work = mapOf(
        SubZone.KRAKEN_COVE_WATERFIENDS_WEST to (setOf(ImportedNpcs.npc(2916)) to 8),
        SubZone.KRAKEN_COVE_WATERFIENDS_EAST to (setOf(ImportedNpcs.npc(2916)) to 4))
}
