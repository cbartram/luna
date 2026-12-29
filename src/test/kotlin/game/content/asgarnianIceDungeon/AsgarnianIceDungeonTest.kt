package game.content.asgarnianIceDungeon

import api.bot.zone.SubZone
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The skeletal wyverns of the Asgarnian Ice Dungeon: the upper area is for a Slayer task, the lower cave for anyone.
 *
 * @author cbartram
 */
class AsgarnianIceDungeonTest {

    private val upper = listOf(3040 to 9569, 3042 to 9562, 3047 to 9560, 3066 to 9562, 3070 to 9560, 3070 to 9566,
                               3070 to 9586, 3071 to 9554, 3071 to 9574, 3071 to 9581, 3076 to 9557, 3076 to 9567,
                               3076 to 9578, 3078 to 9585).map { Position(it.first, it.second) }

    private val lower = listOf(3025 to 9543, 3025 to 9553, 3033 to 9554, 3039 to 9541, 3045 to 9553, 3057 to 9539,
                               3062 to 9553, 3066 to 9545).map { Position(it.first, it.second) }

    private val wyverns = SlayerTaskType.SKELETAL_WYVERN.npcs

    private fun held(position: Position) = wyverns.any { id -> TaskOnlyAreas.PLACES.any { it.holds(id, position) } }

    @Test
    fun onlyTheUpperWyvernsNeedATask() {
        upper.forEach { assertTrue(held(it), "$it") }
        lower.forEach { assertFalse(held(it), "$it") }
    }

    @Test
    fun botsHuntTheLowerWyvernsOnly() {
        val camp = SubZone.ASGARNIAN_WYVERNS.area
        lower.forEach { assertTrue(camp.contains(it), "$it") }
        upper.forEach { assertFalse(camp.contains(it), "$it") }
    }
}
