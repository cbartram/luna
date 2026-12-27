package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.game.model.Position

/**
 * The way over land from the entrance of the agility course, past Otto's Grotto, to the yew west of the falls. The
 * course and the Waterfall Dungeon are entered by scripted crossings.
 *
 * @author cbartram
 */
object BarbarianOutpostRoutes : AreaRoutes {
    override val routes = mapOf(Position(2552, 3561) to listOf(SubZone.GNOME_STRONGHOLD_EAST_YEW))

    override val work: Map<SubZone, Pair<Set<Int>, Int>> by lazy {
        mapOf(SubZone.GNOME_STRONGHOLD_EAST_YEW to (TreeStump.ALIVE_TREE_MAP[Tree.YEW] to 1))
    }
}
