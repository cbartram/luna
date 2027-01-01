package api.bot.boss

import api.bot.action.food.BotFood
import api.bot.action.trading.BotFoodDemand
import api.bot.action.trading.BotTradeManager
import api.bot.script.InventoryProductionFixtures
import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.memory.BotDiaryMemory
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks which bots keep food for five boss trips, what counts for it, and that they do not sell it.
 *
 * @author cbartram
 */
class BossFoodReserveTest {

    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initializeCombat()

        const val TROUT = 333
        const val TUNA = 361
        const val RAW_LOBSTER = 377
        const val LOBSTER = 379
        const val SHARK = 385
        val ADAMANT_OUTFIT = intArrayOf(1333, 1123, 1073, 1161)
    }

    /**
     * A bot with the levels for Scurrius and no other boss.
     */
    private fun fighter(vararg outfit: Int = ADAMANT_OUTFIT): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.username).thenReturn("fighter")
        `when`(bot.preferences.isSkiller).thenReturn(false)
        `when`(bot.combatLevel).thenReturn(61)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_RANGED, SKILL_MAGIC,
            SKILL_PRAYER)) {
            val level = when (id) { SKILL_PRAYER -> 43; SKILL_DEFENCE -> 45; else -> 50 }
            val skill = bot.skill(id)
            `when`(skill.staticLevel).thenReturn(level)
            `when`(skill.level).thenReturn(level)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        outfit.forEach { InventoryProductionFixtures.bank(bot, Item(it)) }
        return bot
    }

    private fun Bot.owns(id: Int, amount: Int): Bot = also { InventoryProductionFixtures.bank(it, Item(id, amount)) }

    @Test
    fun aTripFitsIntoTheFoodSlots() {
        assertEquals(BossFoodReserve.Need(10, 200), BossFoodReserve.need(BossTarget.SCURRIUS))
        assertEquals(BossFoodReserve.Need(7, 140), BossFoodReserve.need(BossTarget.MOLE))
        assertEquals(BossFoodReserve.Need(12, 240), BossFoodReserve.need(BossTarget.KALPHITE_QUEEN))
        for (target in BossTarget.entries) {
            val need = BossFoodReserve.need(target)
            assertTrue(need.leastHeal * 20 >= need.healing, "$target")
            assertTrue(need.leastHeal >= BossFood.policy(target, true).minimumBiteHealing, "$target")
        }
    }

    @Test
    fun onlyABotWithLevelsAndGearKeepsBossFood() {
        assertEquals(BossFoodReserve.need(BossTarget.SCURRIUS), BossFoodReserve.need(fighter()))
        assertNull(BossFoodReserve.need(fighter(outfit = intArrayOf())))
        assertEquals(Long.MAX_VALUE, BossFoodReserve.saleable(fighter(outfit = intArrayOf()), LOBSTER))
    }

    @Test
    fun fiveTripsOfFoodAreNotForSale() {
        val bot = fighter().owns(LOBSTER, 100)
        assertEquals(84, BotFoodDemand.retained(bot, LOBSTER))
        assertEquals(16L, BotFoodDemand.saleableLimit(bot, LOBSTER))
        assertTrue(BotTradeManager.saleableAmount(bot, LOBSTER) <= 16)
        assertFalse(BotFoodDemand.wouldRetain(bot, LOBSTER))

        val short = fighter().owns(LOBSTER, 80)
        assertEquals(80, BotFoodDemand.retained(short, LOBSTER))
        assertEquals(0L, BotFoodDemand.saleableLimit(short, LOBSTER))
        assertEquals(0, BotTradeManager.saleableAmount(short, LOBSTER))
        assertTrue(BotFoodDemand.wouldRetain(short, LOBSTER))
        assertFalse(BotFoodDemand.outgoingAllowed(short, mapOf(LOBSTER to 5)))
    }

    @Test
    fun theBestFoodIsKeptAndWeakFoodDoesNotCount() {
        val bot = fighter().owns(SHARK, 40).owns(TUNA, 60).owns(TROUT, 500)
        assertEquals(mapOf(SHARK to 40, TUNA to 20), BossFoodReserve.retained(bot))
        assertEquals(40L, BossFoodReserve.saleable(bot, TUNA))
        assertEquals(Long.MAX_VALUE, BossFoodReserve.saleable(bot, TROUT))
        assertFalse(BossFoodReserve.wants(bot, TROUT))
    }

    @Test
    fun aBotRunsOutBelowFourTrips() {
        assertTrue(BossFoodReserve.runningOut(fighter()))
        assertTrue(BossFoodReserve.runningOut(fighter().owns(TROUT, 500)))
        assertTrue(BossFoodReserve.runningOut(fighter().owns(LOBSTER, 66)))
        assertFalse(BossFoodReserve.runningOut(fighter().owns(LOBSTER, 67)))
        assertFalse(BossFoodReserve.runningOut(fighter(outfit = intArrayOf())))
        assertEquals(50, BossFoodReserve.missing(fighter().owns(LOBSTER, 34)))
        assertEquals(0, BossFoodReserve.missing(fighter().owns(SHARK, 50)))
    }

    @Test
    fun aPlannerFillsTheReserveUpAfterAFight() {
        fun restocks(lobsters: Int, vararg outfit: Int = ADAMANT_OUTFIT): Boolean {
            val bot = fighter(outfit = outfit).owns(LOBSTER, lobsters).owns(RAW_LOBSTER, 80)
            val cooking = bot.skill(SKILL_COOKING)
            `when`(cooking.staticLevel).thenReturn(60)
            `when`(cooking.level).thenReturn(60)
            val memory = BotMemory(bot)
            `when`(bot.memory).thenReturn(memory)
            assertEquals(BotFood.Kind.PLANNER, BotFood.kind(bot))
            memory.diary.begin(BotActivity.PROFIT_COMBAT.name, BotDiaryMemory.Standing(0L, 0, 0L))
            BotFood.closing(bot)
            return BotFood.afterSession(bot) != null
        }
        assertTrue(restocks(40), "Two trips are left, which is plenty for any other fight.")
        assertFalse(restocks(70))
        assertFalse(restocks(40, outfit = intArrayOf()), "Without the gear it needs no food for a boss.")
    }
}
