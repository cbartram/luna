package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Draynor's bank into the Asgarnian Ice Dungeon.
 *
 * @author cbartram
 */
object AsgarnianIceDungeonRoutes : AreaRoutes {
    override val routes = mapOf(Position(3092, 3243) to listOf(SubZone.ASGARNIAN_ICE, SubZone.ASGARNIAN_WYVERNS,
                                                               SubZone.ASGARNIAN_DUNGEON_HOBGOBLINS))

    override val work = mapOf(SubZone.ASGARNIAN_ICE to (setOf(125, 3073) to 8),
                              SubZone.ASGARNIAN_WYVERNS to ((3068..3071).toSet() to 8))
}
