package api.bot.boss

import api.bot.action.BotSupplyPurchase
import api.bot.action.trading.BotTradeManager
import api.bot.bank.BankFood
import api.bot.script.InventoryProductionFixtures
import game.bot.scripts.BarrowsBotScript
import game.bot.scripts.food.BuyFoodAtMarketScript
import io.luna.game.model.World
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks how a bot buys runes for a visit to the Barrows, and how it goes to a market for food.
 *
 * @author cbartram
 */
class BarrowsShoppingTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initializeCombat()

        const val DEATH_RUNE = 560
        const val COINS = 995
        const val SHARK = 385
    }

    private fun bot(): Bot {
        val bot = InventoryProductionFixtures.bot()
        val world = mock(World::class.java, RETURNS_DEEP_STUBS)
        `when`(world.economy.getPrice(anyInt())).thenReturn(200)
        `when`(bot.world).thenReturn(world)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.asPlr()).thenReturn(bot)
        return bot
    }

    private fun quote(amount: Int, price: Long) =
        BotSupplyPurchase.Quote(Item(DEATH_RUNE, amount), price, price * amount, true)

    @Test
    fun runesAreBoughtInAsManyLotsAsItTakesUpToTheHighestPrice() = runBlocking<Unit> {
        val bot = bot()
        InventoryProductionFixtures.bank(bot, Item(COINS, 1_000_000))
        var paid = 0
        suspend fun shop(price: Long) = BossTripSupplies(bot).buyRunes(mapOf(DEATH_RUNE to 400), { true },
            { _, missing -> listOf(quote(minOf(missing, 100), price)) }) {
            paid++
            InventoryProductionFixtures.bank(bot, it.item)
        }
        // The guide price is 200, and the exchange takes at most a fifth more.
        shop(241)
        assertEquals(0, paid)
        shop(240)
        assertEquals(4, paid)
        assertEquals(400, bot.bank.computeAmountForId(DEATH_RUNE))
    }

    @Test
    fun allShoppingsOfAVisitLeaveTheSameCoins() = runBlocking<Unit> {
        val bot = bot()
        InventoryProductionFixtures.bank(bot, Item(COINS, 1000))
        val later = BossTripSupplies(bot, visitFloor = 800)
        assertEquals(800L, later.floor)
        var paid = 0
        suspend fun offer(amount: Int) = later.buyRunes(mapOf(DEATH_RUNE to amount), { true },
            { _, missing -> listOf(quote(missing, 200)) }) { paid++; InventoryProductionFixtures.bank(bot, it.item) }
        offer(2)
        assertEquals(0, paid)
        offer(1)
        assertEquals(1, paid)
    }

    @Test
    fun theSuppliesOfAVisitAreNotForSale() {
        val bot = bot()
        InventoryProductionFixtures.bank(bot, Item(DEATH_RUNE, 300), Item(SHARK, 40), Item(2434, 10))
        val sold = listOf(DEATH_RUNE, SHARK, 2434)
        fun saleable() = sold.map { BotTradeManager.saleableAmount(bot, it) }
        assertEquals(listOf(300, 10, 10), saleable())
        BossTripSupplies(bot).keepSupplies(BankFood.Budget(9, 800), 16, mapOf(DEATH_RUNE to 200))
        // The runes, forty sharks and four bottles are the visit's, and the rest may still go.
        assertEquals(listOf(100, 0, 6), saleable())
    }

    @Test
    fun runesThatCostMoreThanAChestAreOnlyUsedIfTheBotOwnsThem() {
        val bot = bot()
        val chest = BarrowsBotScript.chestWorth(bot)
        // Every guide price is 200, and a run uses two thirds of what it asks for.
        val most = (chest * 1.5 / 200).toInt()
        assertTrue(BarrowsBotScript.runesWorthIt(bot, mapOf(DEATH_RUNE to most)))
        assertFalse(BarrowsBotScript.runesWorthIt(bot, mapOf(DEATH_RUNE to most + 2)))
        InventoryProductionFixtures.bank(bot, Item(DEATH_RUNE, most + 2))
        assertTrue(BarrowsBotScript.runesWorthIt(bot, mapOf(DEATH_RUNE to most + 2)))
    }

    @Test
    fun aShoppingGoesToAMarketOnceAndOnlyIfFoodIsSoldThere() {
        val bot = bot()
        InventoryProductionFixtures.bank(bot, Item(COINS, 1000))
        val shopping = BossTripSupplies(bot)
        assertFalse(shopping.goToMarket(100, 9, sells = { false }))
        assertTrue(shopping.goToMarket(100, 9, sells = { true }))
        assertFalse(shopping.goToMarket(100, 9, sells = { true }))
        val pushed = ArgumentCaptor.forClass(BuyFoodAtMarketScript::class.java)
        verify(bot.scriptStack, times(1)).pushHead(pushed.capture())
        // The errand has the coins of the shopping to spend, less what it spent already.
        val errand = pushed.value
        assertEquals(1000L, errand.coinsLeft())
        bot.bank.remove(Item(COINS, 600))
        assertEquals(400L, errand.coinsLeft())
    }

    @Test
    fun aShoppingThatAPauseInterruptedLiftsThePauseOnceTheBotHasEverything() = runBlocking<Unit> {
        val bot = bot()
        `when`(bot.preferences.isSkiller).thenReturn(false)
        for (id in 0..6) {
            val skill = bot.skill(id)
            `when`(skill.staticLevel).thenReturn(if (id == 4 || id == 6) 1 else 78)
            `when`(skill.level).thenReturn(78)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        InventoryProductionFixtures.bank(bot, Item(4587), Item(1163), Item(1127), Item(1079), Item(4131),
            Item(BarrowsBotScript.SPADE), Item(SHARK, 16), Item(2434, 4))
        val shopping = BossTripSupplies(bot)
        shopping.prepareBarrows(BankFood.Budget(9, 320), 0, 0, emptyMap(), { true }) { true }
        assertFalse(BossTripSupplies.mayStartBarrows(bot))
        val script = BarrowsBotScript(bot)
        script.supplies = shopping
        script.stock()
        assertNull(script.supplies)
        assertTrue(BossTripSupplies.mayStartBarrows(bot))
    }
}
