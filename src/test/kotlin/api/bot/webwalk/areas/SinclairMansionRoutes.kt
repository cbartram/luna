package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.game.model.Position

/**
 * The ways from Seers' Village to the maples and the fishing spots around the Sinclair Mansion.
 *
 * @author cbartram
 */
object SinclairMansionRoutes : AreaRoutes {

    private val SEERS = Position(2725, 3485)

    override val routes = mapOf(SEERS to listOf(SubZone.SEERS_NORTH_EAST_FOREST_MAPLES,
                                                SubZone.SEERS_NORTH_CENTRAL_FOREST_MAPLES,
                                                SubZone.SEERS_NORTH_WEST_FOREST_MAPLES,
                                                SubZone.SEERS_NORTHERN_RIDGE_MAPLES,
                                                SubZone.NORTH_SEERS_VILLAGE_MAPLES))

    override val work by lazy {
        val maples = TreeStump.ALIVE_TREE_MAP[Tree.MAPLE]
        mapOf(SubZone.SEERS_NORTH_EAST_FOREST_MAPLES to (maples to 10),
              SubZone.SEERS_NORTH_CENTRAL_FOREST_MAPLES to (maples to 8),
              SubZone.SEERS_NORTH_WEST_FOREST_MAPLES to (maples to 14),
              SubZone.SEERS_NORTHERN_RIDGE_MAPLES to (maples to 8))
    }
}
