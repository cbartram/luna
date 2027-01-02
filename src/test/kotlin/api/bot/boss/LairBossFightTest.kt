package api.bot.boss

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks when and where to a bot steps to keep its distance from Artio.
 *
 * @author cbartram
 */
class LairBossFightTest {

    private val floor = (0..20).flatMap { x -> (0..20).map { y -> Position(3000 + x, 3000 + y) } }.toSet()

    private fun at(x: Int, y: Int) = Position(3000 + x, 3000 + y)

    private fun choose(from: Position, bear: Position, warned: Set<Position> = emptySet(), tiles: Set<Position> = floor) =
        LairBossFight.kitePath(from, bear, tiles, warned, 9, 6, 3) { _, _ -> true }.lastOrNull()

    @Test
    fun `a bot beside her steps to where it can still hit her`() {
        val bear = at(9, 9)
        val tile = choose(at(8, 10), bear)!!
        assertTrue(LairBossFight.gap(tile, bear, 3) in 4..9)
    }

    @Test
    fun `a bot in a corner goes around her to more open floor`() {
        val bear = at(1, 1)
        val tile = choose(at(0, 0), bear)!!
        assertTrue(LairBossFight.gap(tile, bear, 3) >= 4)
        assertTrue(floor.any { LairBossFight.gap(it, bear, 3) > LairBossFight.gap(tile, bear, 3) })
    }

    @Test
    fun `a bot does not step to a warned tile`() {
        val bear = at(9, 9)
        val first = choose(at(8, 10), bear)!!
        val second = choose(at(8, 10), bear, setOf(first))!!
        assertNotEquals(first, second)
    }

    @Test
    fun `a melee bot goes to a free tile beside her`() {
        val boss = at(9, 9)
        val below = at(9, 8)
        val stand = LairBossFight.standBeside(at(9, 6), boss, 4, setOf(below)) { true }!!
        assertTrue(stand != below && boss.computeFootprintDistance(stand, 4, 1) == 1)
        assertNull(LairBossFight.standBeside(at(9, 6), boss, 4, floor) { true })
    }

    @Test
    fun `a bot walks step by step around a warned tile`() {
        val warned = setOf(at(1, 0))
        val path = BossDodge.route(at(0, 0), at(3, 0), warned) { _, _ -> true }
        assertTrue(path.last() == at(3, 0) && path.none { it in warned })
        assertTrue((listOf(at(0, 0)) + path).zipWithNext().all { (a, b) -> a.isWithinDistance(b, 1) })
    }

    @Test
    fun `a bot stays if there is no better tile`() {
        val tiles = floor.filter { it.x <= 3003 && it.y <= 3003 }.toSet()
        assertNull(choose(at(3, 0), at(0, 1), tiles = tiles))
    }

    @Test
    fun `a bot steps only between its shots and never while bound`() {
        assertTrue(LairBossFight.wantsToStep(1, 3, held = false, bound = false))
        assertFalse(LairBossFight.wantsToStep(1, 3, held = false, bound = true))
        assertFalse(LairBossFight.wantsToStep(1, 0, held = false, bound = false))
        assertFalse(LairBossFight.wantsToStep(8, 3, held = false, bound = false))
        assertTrue(LairBossFight.wantsToStep(2, 3, held = true, bound = false))
        assertFalse(LairBossFight.wantsToStep(5, 5, held = true, bound = false))
    }
}
