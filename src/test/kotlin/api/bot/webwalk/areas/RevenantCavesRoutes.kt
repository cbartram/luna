package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.bot.scripts.combat.npc.RevenantTrips
import game.content.revenantCaves.RevenantCaves
import io.luna.game.model.Position

/**
 * The three ways into the Revenant Caves, each with a way back to where it started, and the walk from the bank of
 * Edgeville to every part where bots hunt.
 *
 * @author cbartram
 */
object RevenantCavesRoutes : AreaRoutes {
    private val bank = Position(3094, 3493)

    override val routes = mapOf(bank to RevenantTrips.ZONES.toList() + SubZone.EDGEVILLE_JAIL)

    /** The tile where Krystilia stands is one of them. */
    override val tiles = RevenantCaves.ENTRANCES.groupBy({ it.from }, { it.to }) + (bank to listOf(Position(3108, 3514)))
}
