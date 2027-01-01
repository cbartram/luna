package api.bot.script

import api.bot.action.tools.BotTools
import api.bot.action.trading.BotMarketplace
import api.predef.world
import engine.bot.coordinator.skill.BotAimJobs
import game.bot.scripts.food.SellCatchScript
import game.bot.scripts.tools.BuyToolAtShopScript
import game.bot.scripts.trading.TradeBotScript
import game.skill.cooking.cookFood.Food
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.memory.BotMemory
import io.luna.game.model.mob.controller.PlayerController
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import kotlin.time.Duration.Companion.minutes

/**
 * Checks who lives from fishing and cooking, which fish a cook buys, and which fishing tools a bot goes out for.
 *
 * @author cbartram
 */
class BotFoodMakersTest {

    companion object {
        private const val COINS = 995
        private const val POT = 301
        private const val HARPOON = 311
        private const val RAW_LOBSTER = 377
        private const val RAW_SHARK = 383
        private val fisher = (0..1_000).map { "fisher$it" }.first(BotFisher::chosen)
        private val cook = (0..1_000).map { "cook$it" }.first { BotCook.chosen(it) && !BotFisher.chosen(it) }

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val prices = HashMap<Int, Long>()

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenAnswer { prices[it.getArgument<Int>(0)] ?: 30L }
        `when`(economy.getRealPrice(anyInt())).thenAnswer { (prices[it.getArgument<Int>(0)] ?: 30L).toDouble() }
        `when`(fixtureWorld.economy).thenReturn(economy)
        for ((raw, cooked, price) in listOf(Triple(359, 361, 80L), Triple(377, 379, 120L), Triple(371, 373, 150L),
            Triple(7944, 7946, 200L), Triple(383, 385, 260L))) {
            prices[raw] = price
            prices[cooked] = price * 3 / 2
        }
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun Bot.level(skill: Int, level: Int): Bot = also {
        val value = skill(skill)
        `when`(value.staticLevel).thenReturn(level)
        `when`(value.level).thenReturn(level)
        `when`(skills.getSkill(skill)).thenReturn(value)
    }

    private fun bot(name: String, likes: Int, coins: Int = 100_000): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.username).thenReturn(name)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.position).thenReturn(BotMarketplace.VARROCK.arrival)
        `when`(bot.preferences.skills).thenReturn(setOf(likes))
        `when`(bot.controllers.primary).thenReturn(PlayerController(bot))
        if (coins > 0) InventoryProductionFixtures.inventory(bot, Item(COINS, coins))
        return bot.level(Skill.HITPOINTS, 40)
    }

    @Test
    fun aStableQuarterLivesFromIt() {
        val names = (0 until 4_000).map { "account$it" }
        for (chosen in listOf(BotFisher::chosen, BotCook::chosen)) {
            val share = names.count(chosen)
            assertTrue(share in 850..1_150, "share=$share")
            assertEquals(names.filter(chosen), names.map { it.uppercase() }.filter(chosen).map { it.lowercase() })
        }
        assertFalse(BotFisher.chosen(""))
        val fisher = names.first(BotFisher::chosen)
        assertTrue(BotFisher.isFisher(bot(fisher, Skill.FISHING)))
        assertFalse(BotFisher.isFisher(bot(fisher, Skill.MINING)), "It has to like Fishing.")
    }

    @Test
    fun milestonesLeadToTheNextFish() {
        assertEquals(listOf(35, 40, 50, 76, null), listOf(1, 35, 40, 50, 76).map { BotFisher.step(it)?.level })
        assertEquals(listOf(30, 40, 45, 62, 80, null), listOf(1, 30, 40, 45, 62, 80).map { BotCook.step(it)?.level })
    }

    @Test
    fun aCookBuysRawFishThatItCanCookAtAProfit() {
        val bot = bot(cook, Skill.COOKING).level(Skill.COOKING, 85)
        val worth = BotCook.worthCooking(bot)
        assertTrue(Food.SHARK in worth && Food.LOBSTER in worth, "worth=$worth")

        val trip = BotAimJobs.supply(bot, Skill.COOKING, 12.minutes, 12.minutes)!!
        assertInstanceOf(TradeBotScript::class.java, trip.script)
        assertTrue(trip.items.single() in BotFisher.FISH, "items=${trip.items}")

        assertFalse(Food.SHARK in BotCook.worthCooking(bot(cook, Skill.COOKING).level(Skill.COOKING, 79)))
    }

    @Test
    fun aCookGivesCoinsForTheExperienceWithinItsMeans() {
        prices[383] = 266
        prices[385] = 317
        prices[371] = 162
        prices[373] = 194
        fun worth(coins: Int, level: Int) = BotCook.worthCooking(bot(cook, Skill.COOKING, coins).level(Skill.COOKING, level))
        assertTrue(Food.SHARK in worth(coins = 100_000, level = 80))
        assertTrue(Food.SWORDFISH in worth(coins = 100_000, level = 45))
        assertFalse(Food.SHARK in worth(coins = 5_000, level = 80), "A poor cook cannot afford to lose on a lot.")
        assertFalse(Food.SWORDFISH in worth(coins = 5_000, level = 45))

        val rich = bot(cook, Skill.COOKING, coins = 10_000_000)
        assertEquals(105.0, BotCook.experienceValue(rich, Food.SHARK), "Half a coin for each of its 210 points.")
        assertEquals(20.0, BotCook.experienceValue(bot(cook, Skill.COOKING, coins = 20_000), Food.SHARK))
        assertEquals(0.0, BotCook.experienceValue(bot("angler", Skill.FISHING, coins = 10_000_000), Food.SHARK))
    }

    @Test
    fun aCookDoesNotSellTheFishRawThatItBoughtToCook() {
        prices[383] = 266
        prices[385] = 317
        assertFalse(SellCatchScript.sellsRaw(bot(cook, Skill.COOKING).level(Skill.COOKING, 80), Food.SHARK))
        assertTrue(SellCatchScript.sellsRaw(bot("angler", Skill.FISHING).level(Skill.COOKING, 80), Food.SHARK))
    }

    @Test
    fun aFisherNeedsItsToolAndACookItsFishOrCoins() {
        fun fisher(level: Int, vararg owned: Int) = bot(fisher, Skill.FISHING).level(Skill.FISHING, level).also {
            owned.forEach { id -> InventoryProductionFixtures.bank(it, Item(id)) }
        }
        assertFalse(BotFisher.isReady(fisher(60)))
        assertTrue(BotFisher.isReady(fisher(60, POT)))
        assertFalse(BotFisher.isReady(fisher(39, POT)))
        assertTrue(BotFisher.isReady(fisher(39, HARPOON)))

        fun cook(coins: Int, raw: Int = 0) = bot(cook, Skill.COOKING, coins).level(Skill.COOKING, 60).also {
            if (raw > 0) InventoryProductionFixtures.bank(it, Item(RAW_LOBSTER, raw))
        }
        assertFalse(BotCook.isReady(cook(coins = 500)))
        assertFalse(BotCook.isReady(cook(coins = 500, raw = 20)))
        assertTrue(BotCook.isReady(cook(coins = 500, raw = 60)))
        assertTrue(BotCook.isReady(cook(coins = 100_000)))
    }

    @Test
    fun theirTradeReplacesWhateverElseTheyAimFor() {
        fun calling(name: String, skill: Int, vararg owned: Int): Int? {
            val bot = bot(name, skill).level(skill, 60)
            owned.forEach { InventoryProductionFixtures.bank(bot, Item(it)) }
            `when`(bot.preferences.activities).thenReturn(mapOf(BotActivity.TRAINING_SKILLS to 0.5))
            `when`(bot.preferences.canChooseActivity(any())).thenReturn(true)
            return BotGoals.calling(bot)
        }
        assertEquals(Skill.FISHING, calling(fisher, Skill.FISHING, POT))
        assertNull(calling(fisher, Skill.FISHING), "It has to get a tool first.")
        assertEquals(Skill.COOKING, calling(cook, Skill.COOKING))
        val other = (0..1_000).map { "fisher$it" }.first { !BotFisher.chosen(it) }
        assertNull(calling(other, Skill.FISHING, POT))
    }

    @Test
    fun aCookPaysForTheMealsAndTheExperience() {
        val bot = bot(cook, Skill.COOKING).level(Skill.COOKING, 85)
        val most = BotCook.highestBid(bot, RAW_LOBSTER)
        assertEquals(240L, most, "A cooked lobster brings 180, and its 120 points are worth 60.")
        assertEquals(most, BotHerbalist.highestBid(bot, RAW_LOBSTER, 120L, 500L))
        assertEquals(100L, BotHerbalist.highestBid(bot, RAW_LOBSTER, 120L, 100L))

        assertEquals(500L, BotHerbalist.highestBid(bot, 1511, 30L, 500L), "Logs have nothing to do with cooking.")
        val other = bot((0..1_000).map { "cook$it" }.first { !BotCook.chosen(it) }, Skill.COOKING)
        assertEquals(500L, BotHerbalist.highestBid(other.level(Skill.COOKING, 85), RAW_LOBSTER, 120L, 500L))
    }

    @Test
    fun aCookWithALotOrWithoutCoinsBuysNothing() {
        assertNull(BotCook.supply(bot(cook, Skill.COOKING, coins = 0).level(Skill.COOKING, 85), 12.minutes))
        val stocked = bot(cook, Skill.COOKING).level(Skill.COOKING, 85)
        BotFisher.FISH.forEach { InventoryProductionFixtures.bank(stocked, Item(it, 60)) }
        assertNull(BotCook.supply(stocked, 12.minutes))
    }

    @Test
    fun aFishIsOnlyCaughtToSellWhenSomebodyCanCookIt() {
        val bot = bot("angler", Skill.FISHING).level(Skill.COOKING, 45)
        assertTrue(BotCook.cookable(bot, RAW_LOBSTER))
        assertFalse(BotCook.cookable(bot, RAW_SHARK))
        assertTrue(BotCook.cookable(bot, 407), "An oyster is no food.")
        assertTrue(BotCook.cookable(bot("angler", Skill.FISHING).level(Skill.COOKING, 80), RAW_SHARK))
    }

    @Test
    fun aBotWantsTheToolForTheBestFishItCanCatch() {
        fun missing(level: Int, vararg owned: Int): List<Int> {
            val bot = bot("angler", Skill.FISHING).level(Skill.FISHING, level)
            owned.forEach { InventoryProductionFixtures.bank(bot, Item(it)) }
            assertEquals(BotTools.missing(bot, Skill.FISHING).size, BotTools.rank(bot, Skill.FISHING))
            return BotTools.missing(bot, Skill.FISHING)
        }
        assertEquals(emptyList<Int>(), missing(34))
        assertEquals(listOf(HARPOON), missing(35))
        assertEquals(listOf(POT, HARPOON), missing(40))
        assertEquals(listOf(HARPOON, POT), missing(50))
        assertEquals(listOf(HARPOON), missing(60, POT))
        assertEquals(emptyList<Int>(), missing(60, POT, HARPOON))
    }

    @Test
    fun aToolTripTakesEnoughCoinsForEveryShopInReach() {
        assertEquals(16L, BuyToolAtShopScript.purse(listOf(5L)), "The next one sold may cost 6.")
        assertEquals(70L, BuyToolAtShopScript.purse(listOf(20L, 50L, 20L)), "The dearest shop may be the nearest.")
    }

    @Test
    fun nobodySellsItsOnlyFishingTool() {
        val bot = bot("angler", Skill.FISHING).level(Skill.FISHING, 60)
        InventoryProductionFixtures.bank(bot, Item(POT))
        assertFalse(BotTools.sells(bot, POT))
    }
}
