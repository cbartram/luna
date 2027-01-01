package api.bot.webwalk.areas

import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs
import io.luna.game.model.Position

/**
 * The ways of bots into the lairs of the Wilderness bosses and out again, by every door.
 *
 * @author cbartram
 */
object WildernessLairsRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<api.bot.zone.SubZone>>()

    override val tiles = WildernessLairs.ENTRANCES.filter { it.lair in WildernessLair.BOSS_LAIRS }.groupBy({ it.from }, { it.to })
}
