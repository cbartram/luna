package game.skill.agility

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.predef.agility
import engine.spawn.NewerMap
import game.skill.agility.shortcut.SteppingStones
import io.luna.game.action.Action
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Tests the stepping stones against the map of the installed cache.
 *
 * @author cbartram
 */
class SteppingStonesTest {

    companion object {

        private val LUM = SteppingStones.ROWS.first { row -> row.stones.any { it.first == 9315 } }
        private val KARAMJA = SteppingStones.ROWS.first { row -> row.stones.any { it.first == 2333 } }

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private fun stone(id: Int, position: Position): GameObject {
        val stone = mock(GameObject::class.java)
        `when`(stone.id).thenReturn(id)
        `when`(stone.position).thenReturn(position)
        `when`(stone.state).thenReturn(EntityState.ACTIVE)
        return stone
    }

    private fun bot(position: Position): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.position).thenReturn(position)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.agility.level).thenReturn(99)
        return bot
    }

    /** The tiles that a click on a stone takes a player to, in order. */
    private fun jumps(from: Position, stone: GameObject): List<Position> {
        val bot = bot(from)
        SteppingStones.jump(bot, stone)
        val action = ArgumentCaptor.forClass(Action::class.java)
        verify(bot).submitAction(action.capture())
        val steps = AgilityAction::class.java.getDeclaredField("steps").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (steps.get(action.value) as List<AgilityStep>).map { it.destination }
    }

    @Test
    fun `the stones are where the map has them`() {
        TestCache.require377()
        val map = NewerMap(SteppingStones.ROWS.flatMap { it.tiles }.map { it.x / 64 to it.y / 64 }.toSet())
        for (row in SteppingStones.ROWS) {
            for ((id, position) in row.stones) assertTrue(map.isPlaced(id, position), "stone $id at $position")
            for (bank in row.banks.toList()) assertEquals(0, map.flags(bank.x, bank.y, bank.z), "bank $bank")
        }
    }

    @Test
    fun `the lone stone of the Lum can be clicked from both banks`() {
        val stone = stone(9315, Position(3151, 3363))
        val policy = SteppingStones.reach(stone)
        assertEquals(InteractionType.SIZE, policy.type)
        for (bank in LUM.banks.toList()) assertTrue(bank.computeLongestDistance(stone.position) <= policy.distance)
    }

    @Test
    fun `stones beside each other need the player next to them`() {
        for ((id, position) in KARAMJA.stones) {
            assertEquals(InteractionPolicy.STANDARD_SIZE, SteppingStones.reach(stone(id, position)))
        }
    }

    @Test
    fun `a jump onto the lone stone ends on the other bank`() {
        val stone = stone(9315, Position(3151, 3363))
        val (west, east) = LUM.banks
        repeat(20) {
            assertEquals(east, jumps(west, stone).last())
            assertEquals(west, jumps(east, stone).last())
        }
    }

    @Test
    fun `a jump along a row goes one stone at a time or into the water`() {
        val (id, position) = KARAMJA.stones.first()
        repeat(20) {
            val tiles = jumps(KARAMJA.banks.first, stone(id, position))
            assertEquals(position, tiles.first())
            assertTrue(tiles.size == 1 || tiles.last() == KARAMJA.banks.second)
        }
    }
}
