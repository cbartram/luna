package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.obj.resource.harvestable.FlaxResource
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition

/**
 * The west of the Tree Gnome Stronghold, whose square is replaced: the fishing, flax, trees and stalls that bots work at.
 *
 * @author cbartram
 */
object EaglesPeakRoutes : AreaRoutes {

    private val FLAX_ZONES = listOf(SubZone.GNOME_STRONGHOLD_FLAX_1, SubZone.GNOME_STRONGHOLD_FLAX_2,
                                    SubZone.GNOME_STRONGHOLD_FLAX_3, SubZone.GNOME_STRONGHOLD_FLAX_4,
                                    SubZone.GNOME_STRONGHOLD_FLAX_5, SubZone.GNOME_STRONGHOLD_FLAX_6,
                                    SubZone.GNOME_STRONGHOLD_FLAX_7)

    private val WILLOW_ZONES = listOf(SubZone.GNOME_STRONGHOLD_WEST_WILLOWS,
                                      SubZone.GNOME_STRONGHOLD_NORTH_WEST_WILLOW,
                                      SubZone.GNOME_STRONGHOLD_EAST_WILLOWS,
                                      SubZone.GNOME_STRONGHOLD_NORTH_EAST_WILLOW)

    override val routes = mapOf(
        Position(2441, 3428) to FLAX_ZONES + WILLOW_ZONES + listOf(
            SubZone.GNOME_STRONGHOLD_FISHING, SubZone.GNOME_STRONGHOLD_WEST_MAGIC,
            SubZone.GNOME_STRONGHOLD_HILL_GIANTS, SubZone.GNOME_STRONGHOLD_THIEVING))

    override val work: Map<SubZone, Pair<Set<Int>, Int>>
        get() {
            val flax = GameObjectDefinition.ALL.filterNotNull().filter(FlaxResource::isResource).map { it.id() }.toSet()
            val willows = requireNotNull(TreeStump.ALIVE_TREE_MAP[Tree.WILLOW])
            return FLAX_ZONES.associateWith { flax to 2 } + WILLOW_ZONES.associateWith { willows to 1 } +
                    (SubZone.GNOME_STRONGHOLD_WEST_MAGIC to (requireNotNull(TreeStump.ALIVE_TREE_MAP[Tree.MAGIC]) to 1))
        }
}
