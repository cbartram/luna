package api.bot.boss

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VetionWayBackTest {

    private val boss = Position(3294, 10201, 1)
    private val places = VetionBotFight.places(boss)

    @Test
    fun `a bot walks back to its own side`() {
        assertEquals(places[1], VetionBotFight.wayBack(places[1], places, listOf(places[0], places[2], places[3]), emptySet()))
        assertEquals(places[1], VetionBotFight.wayBack(places[1], places, emptyList(), emptySet()))
    }

    @Test
    fun `a bot takes another side if its own is taken, crowded or about to be hit`() {
        val others = listOf(places[0], places[1])
        for (crowd in listOf(others, others + places[1].translate(1, 0))) {
            val way = VetionBotFight.wayBack(places[1], places, crowd, emptySet())!!
            assertTrue(way !in crowd && crowd.none { it.isWithinDistance(way, 1) })
        }
        val way = VetionBotFight.wayBack(places[1], places, others.take(1), setOf(places[1]))!!
        assertTrue(way != places[1] && !way.isWithinDistance(places[0], 2))
        assertEquals(null, VetionBotFight.wayBack(places[1], places, emptyList(), places.toSet()))
    }

    @Test
    fun `four bots that walk back together end up apart`() {
        val stood = ArrayList<Position>()
        for (bot in 0..3) stood += VetionBotFight.wayBack(places[bot], places, stood, emptySet())!!
        assertEquals(4, stood.toSet().size)
        assertTrue(stood.all { tile -> stood.none { it != tile && it.isWithinDistance(tile, 1) } })
    }
}
