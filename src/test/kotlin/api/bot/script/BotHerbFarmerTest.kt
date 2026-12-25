package api.bot.script

import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotTradeItem
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.HerbloreStock
import api.predef.world
import game.bot.scripts.trading.TradeBotScript
import game.skill.farming.herb.HerbSeed
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Verifies who farms herbs, what these bots aim for and collect, and that seeds reach them.
 *
 * @author cbartram
 */
class BotHerbFarmerTest {

    companion object {
        private const val COINS = 995
        private val RANARR_SEED = HerbSeed.RANARR.seedId
        private val names = (0..2_000).map { "farmer$it" }
        private val farmer = names.first { BotHerbFarmer.chosen(it, 1, likesFarming = true) && !BotHerbalist.chosen(it) }
        private val both = names.first { BotHerbFarmer.chosen(it, 1, likesFarming = true) && BotHerbalist.chosen(it) }
        private val other = names.first { !BotHerbFarmer.chosen(it, 99, likesFarming = true) }

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val traders = ArrayList<Pair<BotMarketplace, TradeBotScript>>()

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(250L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(250.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
    }

    @AfterEach
    fun restore() {
        traders.forEach { (market, trader) -> market.releaseTradingSpot(trader) }
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun account(name: String, farming: Int, herblore: Int = 1): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        for ((id, level) in mapOf(Skill.FARMING to farming, Skill.HERBLORE to herblore, Skill.THIEVING to 1)) {
            val skill = bot.skill(id)
            `when`(skill.staticLevel).thenReturn(level)
            `when`(skill.level).thenReturn(level)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.username).thenReturn(name)
        `when`(bot.position).thenReturn(BotMarketplace.VARROCK.arrival)
        `when`(bot.preferences.skills).thenReturn(setOf(Skill.FARMING, Skill.HERBLORE))
        `when`(bot.preferences.activities).thenReturn(mapOf(BotActivity.TRAINING_SKILLS to 0.5))
        `when`(bot.preferences.canChooseActivity(any())).thenReturn(true)
        return bot
    }

    @Test
    fun aStableShareOfTheAccountsFarmsHerbs() {
        fun share(level: Int, likes: Boolean) = names.count { BotHerbFarmer.chosen(it, level, likes) } * 100 / names.size
        assertTrue(share(20, false) in 29..41)
        assertTrue(share(1, true) in 11..19)
        assertTrue(share(9, false) in 2..8)
        assertEquals(0, share(1, false))
        assertTrue(BotHerbFarmer.isHerbFarmer(account(farmer, 1)))
        assertFalse(BotHerbFarmer.isHerbFarmer(account(other, 99)))
    }

    @Test
    fun whoeverIsAFarmerStaysOneWhileItLearns() {
        for (likes in listOf(true, false)) for (name in names) {
            val levels = listOf(1, 9, 19, 20, 32, 99).map { BotHerbFarmer.chosen(name, it, likes) }
            assertEquals(levels.sorted(), levels, name)
        }
    }

    @Test
    fun aFarmerAimsForFarmingUntilItCanPlantRanarr() {
        assertEquals(Skill.FARMING, BotGoals.calling(account(farmer, 1)))
        assertEquals(Skill.FARMING, BotGoals.calling(account(farmer, 31)))
        assertNull(BotGoals.calling(account(farmer, 32)))
        assertNull(BotGoals.calling(account(other, 1)))
        assertEquals(listOf(9, 26, 32), listOf(1, 9, 31).map { BotHerbFarmer.step(it)!!.level })
    }

    @Test
    fun aFarmerWhoAlsoBrewsPlantsItsFirstHerbBeforeItLearnsToBrew() {
        assertEquals(Skill.FARMING, BotGoals.calling(account(both, 8)))
        assertEquals(Skill.HERBLORE, BotGoals.calling(account(both, 9)))
        assertEquals(Skill.FARMING, BotGoals.calling(account(both, 9, herblore = BotHerbalist.PRAYER_LEVEL)))
    }

    @Test
    fun aBrewerThatCannotFarmGoesOnWithHerblore() {
        val bot = account(both, 1)
        bot.memory.goals.setAim(Skill.FARMING, 9, "guam herbs", 1)
        bot.memory.goals.dropAim()
        assertEquals(Skill.HERBLORE, BotGoals.calling(bot))
        val plain = account(farmer, 1)
        plain.memory.goals.setAim(Skill.FARMING, 9, "guam herbs", 1)
        plain.memory.goals.dropAim()
        assertEquals(Skill.FARMING, BotGoals.calling(plain))
    }

    @Test
    fun aFarmerKeepsTheSeedsItCanPlant() {
        val bot = account(farmer, 32)
        InventoryProductionFixtures.bank(bot, Item(RANARR_SEED, 20), Item(HerbSeed.TORSTOL.seedId, 3))
        assertEquals(12, BotTradeManager.saleableAmount(bot, RANARR_SEED))
        assertEquals(3, BotTradeManager.saleableAmount(bot, HerbSeed.TORSTOL.seedId), "Torstol needs level 85.")
        assertEquals(mapOf(RANARR_SEED to 8, HerbSeed.HARRALANDER.seedId to 8), BotHerbFarmer.basket(bot))
        assertTrue(BotHerbFarmer.reserves(account(other, 32)).isEmpty())
    }

    /**
     * Puts the farmer in a market, asking for ranarr seeds, as [BotHerbFarmer.supply] sends it there.
     */
    private fun askingFarmer(): TradeBotScript {
        val bot = account(farmer, 32)
        InventoryProductionFixtures.inventory(bot, Item(COINS, 50_000))
        InventoryProductionFixtures.bank(bot, Item(HerbSeed.HARRALANDER.seedId, 8))
        val trip = BotHerbFarmer.supply(bot, kotlin.time.Duration.parse("20m"))!!
        assertEquals(setOf(RANARR_SEED), trip.items)
        val script = InventoryProductionFixtures.active(trip.script as TradeBotScript)
        val market = script.profitMarketplace()
        `when`(bot.position).thenReturn(market.arrival)
        `when`(bot.scriptStack.current()).thenReturn(script)
        fun set(name: String, value: Any) =
            TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)
        set("prepared", true)
        set("carriedOffer", mapOf(COINS to 50_000))
        set("expected", listOf(BotTradeItem(Item(RANARR_SEED, 8), 300, BotTradePurpose.BUY, bot)))
        assertNotNull(market.reserveTradingSpot(script))
        traders += market to script
        return script
    }

    @Test
    fun aBotTooLowForASeedBringsItToAFarmer() {
        val buyer = askingFarmer()
        val seller = account(other, 1)
        InventoryProductionFixtures.bank(seller, Item(RANARR_SEED, 1))
        val delivery = HerbloreStock.delivery(seller, System.currentTimeMillis())!!
        assertEquals(buyer.profitMarketplace(), delivery.profitMarketplace())
        assertEquals(RANARR_SEED, TradeBotScript::class.java.getDeclaredField("saleTarget")
            .apply { isAccessible = true }.get(delivery))
    }

    @Test
    fun aFarmerWithEmptyPatchesGoesToWhoeverSellsSeeds() {
        val bot = account(farmer, 32)
        InventoryProductionFixtures.bank(bot, Item(COINS, 50_000))
        assertNull(BotHerbFarmer.buySeeds(bot, 4), "Nobody sells any.")

        val seller = account(other, 1)
        InventoryProductionFixtures.inventory(seller, Item(RANARR_SEED, 1))
        val market = BotMarketplace.VARROCK
        `when`(seller.position).thenReturn(market.arrival)
        val stall = InventoryProductionFixtures.active(TradeBotScript(seller, BotTradePurpose.SELL, market))
        `when`(seller.scriptStack.current()).thenReturn(stall)
        fun set(name: String, value: Any) =
            TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(stall, value)
        set("prepared", true)
        set("carriedOffer", mapOf(RANARR_SEED to 1))
        set("offering", listOf(BotTradeItem(Item(RANARR_SEED, 1), 260, BotTradePurpose.SELL, seller)))
        assertNotNull(market.reserveTradingSpot(stall))
        traders += market to stall

        val visit = BotHerbFarmer.buySeeds(bot, 4) as TradeBotScript
        assertEquals(market, visit.profitMarketplace())
        assertNull(BotHerbFarmer.buySeeds(bot, 4), "One visit at a time.")

        val supplied = account(farmer, 32)
        InventoryProductionFixtures.bank(supplied, Item(COINS, 50_000), Item(HerbSeed.GUAM.seedId, 4))
        assertNull(BotHerbFarmer.buySeeds(supplied, 4), "Four seeds are enough for four patches.")
    }

    @Test
    fun anotherFarmerKeepsItsSeedInstead() {
        askingFarmer()
        val neighbour = account(names.last { BotHerbFarmer.chosen(it, 32, likesFarming = true) }, 32)
        InventoryProductionFixtures.bank(neighbour, Item(RANARR_SEED, 1))
        assertNull(HerbloreStock.delivery(neighbour, System.currentTimeMillis()))
    }
}
