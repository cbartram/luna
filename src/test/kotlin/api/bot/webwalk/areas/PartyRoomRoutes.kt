package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.game.model.Position

/**
 * The ways to the Party Room from the west of Falador, and to Seers' Village from Catherby.
 *
 * @author cbartram
 */
object PartyRoomRoutes : AreaRoutes {

    override val routes = mapOf(
        Position(2964, 3377) to listOf(SubZone.PARTY_ROOM, SubZone.FALADOR_EAST_BANK, SubZone.FALADOR_EAST_RANGE),
        Position(2809, 3440) to listOf(SubZone.SEERS_VILLAGE_MAIN, SubZone.SEERS_VILLAGE_ANVILS,
                                       SubZone.SEERS_VILLAGE_RANGE)
    )

    // The chest and the lever.
    override val work = mapOf(SubZone.PARTY_ROOM to (setOf(2416, 2417) to 2))

    override val anchors = listOf(Zone.FALADOR, Zone.SEERS_VILLAGE)
}
