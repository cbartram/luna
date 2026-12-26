package api.bot.boss

import engine.bot.coordinator.skill.ScriptFixtures
import game.combat.npcHooks.scurrius.Scurrius
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks where bots step when bricks fall on them.
 *
 * @author cbartram
 */
class ScurriusBotFightTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun initialize() = ScriptFixtures.initialize()
    }

    private val boss = Position(3297, 9866)
    private val stand = Position(3300, 9867)

    @Test
    fun botsStepToAFreeTileBesideHim() {
        val refuge = ScurriusBotFight.refuge(stand, setOf(stand), boss)!!
        assertEquals(1, refuge.computeLongestDistance(stand))
        assertEquals(1, boss.computeFootprintDistance(refuge, 3, 1))
    }

    @Test
    fun botsDoNotStepToHisCorner() {
        val besideTheCorner = Position(3300, 9866)
        val refuge = ScurriusBotFight.refuge(besideTheCorner, setOf(besideTheCorner), boss)!!
        assertTrue(refuge in setOf(Position(3300, 9867), Position(3299, 9865)), "$refuge")
    }

    @Test
    fun botsDoNotStepIntoAnotherShadowOrIntoHim() {
        val shadows = Scurrius.FLOOR.filter { it.computeLongestDistance(stand) <= 1 }.toSet()
        val refuge = ScurriusBotFight.refuge(stand, shadows, boss)!!
        assertEquals(2, refuge.computeLongestDistance(stand))
        assertTrue(boss.computeFootprintDistance(refuge, 3, 1) > 0)
        assertNull(ScurriusBotFight.refuge(stand, Scurrius.FLOOR.toSet(), boss))
    }
}
