package game.content.fishingGuild

import api.bot.script.InventoryProductionFixtures
import game.skill.fishing.catchFish.CatchFishAction
import game.skill.fishing.catchFish.Fish
import game.skill.fishing.catchFish.FishingSpot
import game.skill.fishing.catchFish.Tool
import game.skill.fishing.fishingSpot.FishingSpotArea
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * The hidden Fishing boost of the Fishing Guild.
 *
 * @author cbartram
 */
class FishingGuildBoostTest {
    companion object {
        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initialize()

        private val DOCK = Position(2603, 3415)
        private val OUTSIDE = Position(2611, 3393)
        private const val ROLLS = 5000
    }

    @Test fun theBoostAddsSevenToTheCurrentLevelAndCountsAtMost99OfIt() {
        assertEquals(82, FishingGuild.catchLevel(angler(75, DOCK)))
        assertEquals(75, FishingGuild.catchLevel(angler(75, OUTSIDE)))
        assertEquals(17, FishingGuild.catchLevel(angler(10, DOCK)))
        assertEquals(106, FishingGuild.catchLevel(angler(102, DOCK)))
        assertEquals(102, FishingGuild.catchLevel(angler(102, OUTSIDE)))
    }

    @Test fun everyGuildSpotIsInsideTheGroundsAndNoOtherSpotIs() {
        for (area in FishingSpotArea.entries) {
            for (tile in area.tiles) {
                val inside = FishingGuild.catchLevel(angler(75, tile)) == 82
                assertEquals(area.name.contains("GUILD"), inside, "$area $tile")
            }
        }
    }

    @Test fun catchRollsUseTheBoost() {
        // Shrimps at level 1 succeed about 19% of the time, and at level 8 about 25%.
        assertTrue(catches(1, DOCK, Tool.SMALL_NET).getValue(Fish.SHRIMP.id) > ROLLS * 0.218)
        assertTrue(catches(1, OUTSIDE, Tool.SMALL_NET).getValue(Fish.SHRIMP.id) < ROLLS * 0.218)
    }

    @Test fun theBoostMeetsNoCatchRequirement() {
        assertEquals(emptyMap<Int, Int>(), catches(Fish.SHARK.level - 1, DOCK, Tool.SHARK_HARPOON))
        assertNotNull(catches(Fish.SHARK.level, DOCK, Tool.SHARK_HARPOON)[Fish.SHARK.id])
    }

    private fun angler(level: Int, at: Position): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.position).thenReturn(at)
        `when`(bot.skill(Skill.FISHING).level).thenReturn(level)
        `when`(bot.skill(Skill.FISHING).staticLevel).thenReturn(level)
        return bot
    }

    /**
     * Counts what [ROLLS] catch rolls bring up, by item.
     */
    private fun catches(level: Int, at: Position, tool: Tool): Map<Int, Int> {
        val bot = angler(level, at)
        val roll = CatchFishAction::class.java.getDeclaredMethod("roll").apply { isAccessible = true }
        val action = CatchFishAction(bot, mock(Npc::class.java), FishingSpot.entries.first(), tool)
        val caught = HashMap<Int, Int>()
        repeat(ROLLS) {
            roll.invoke(action)
            for (item in bot.inventory) {
                if (item != null) caught.merge(item.id, 1, Int::plus)
            }
            bot.inventory.clear()
        }
        return caught
    }
}
