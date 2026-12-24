package api.bot.script

import api.bot.action.trading.BotMarketCooldown
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotTradePurpose
import api.predef.world
import engine.bot.coordinator.skill.BotAimJobs
import engine.bot.coordinator.skill.HerbloreScriptFactory
import game.bot.scripts.DruidicRitualBotScript
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotMemory
import io.luna.game.model.mob.controller.PlayerController
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import kotlin.time.Duration.Companion.minutes

/**
 * Verifies how a herbalist without ingredients starts: it asks for herbs, gives the market a rest after that, and only
 * then turns to the quest that everybody else begins with.
 *
 * @author cbartram
 */
class BotHerbalistShoppingTest {

    companion object {
        private const val COINS = 995
        private val herbalist = (0..1_000).map { "herbalist$it" }.first(BotHerbalist::chosen)
        private val other = (0..1_000).map { "herbalist$it" }.first { !BotHerbalist.chosen(it) }

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(30L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(30.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    /**
     * A level 1 account that can do the quest and has nothing but [coins].
     */
    private fun beginner(name: String, coins: Int = 10_000): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        val herblore = bot.skill(Skill.HERBLORE)
        `when`(herblore.staticLevel).thenReturn(1)
        `when`(herblore.level).thenReturn(1)
        `when`(herblore.experience).thenReturn(0.0)
        `when`(bot.skills.getSkill(Skill.HERBLORE)).thenReturn(herblore)
        `when`(bot.skill(Skill.HITPOINTS).staticLevel).thenReturn(40)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.username).thenReturn(name)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.position).thenReturn(BotMarketplace.VARROCK.arrival)
        `when`(bot.preferences.skills).thenReturn(setOf(Skill.HERBLORE))
        `when`(bot.controllers.primary).thenReturn(PlayerController(bot))
        if (coins > 0) InventoryProductionFixtures.inventory(bot, Item(COINS, coins))
        return bot
    }

    @Test
    fun aHerbalistShopsBeforeItTriesTheQuest() {
        val bot = beginner(herbalist)
        assertTrue(HerbloreScriptFactory.shouldUseDruidicFallback(bot, 1))
        assertNull(BotAimJobs.work(bot, Skill.HERBLORE, 30.minutes), "Nothing to brew yet, and no quest.")

        val trip = BotAimJobs.supply(bot, Skill.HERBLORE, 12.minutes, 12.minutes)!!
        assertInstanceOf(TradeBotScript::class.java, trip.script)
        assertTrue(trip.items.single() in setOf(199, 249), "items=${trip.items}")
        assertInstanceOf(TradeBotScript::class.java, HerbloreScriptFactory.getTrainingScript(bot, 1, ArrayList()))
    }

    @Test
    fun afterAskingInVainTheQuestIsNext() {
        val bot = beginner(herbalist)
        val visit = BotAimJobs.supply(bot, Skill.HERBLORE, 12.minutes, 12.minutes)!!.script as TradeBotScript
        runBlocking<Unit> { visit.completed() }

        val quest = BotAimJobs.supply(bot, Skill.HERBLORE, 12.minutes, 12.minutes)!!
        assertInstanceOf(DruidicRitualBotScript::class.java, quest.script)
        assertEquals(emptySet<Int>(), quest.items)
        assertInstanceOf(DruidicRitualBotScript::class.java, HerbloreScriptFactory.getTrainingScript(bot, 1, ArrayList()))
    }

    @Test
    fun aHerbalistWithoutCoinsGoesForTheQuest() {
        val bot = beginner(herbalist, coins = 0)
        assertInstanceOf(DruidicRitualBotScript::class.java, BotAimJobs.supply(bot, Skill.HERBLORE, 12.minutes, 12.minutes)!!.script)
    }

    @Test
    fun everybodyElseStartsWithTheQuest() {
        val bot = beginner(other)
        assertInstanceOf(DruidicRitualBotScript::class.java, BotAimJobs.work(bot, Skill.HERBLORE, 30.minutes))
        assertNull(BotAimJobs.supply(bot, Skill.HERBLORE, 12.minutes, 12.minutes))
        assertInstanceOf(DruidicRitualBotScript::class.java, HerbloreScriptFactory.getTrainingScript(bot, 1, ArrayList()))
    }

    @Test
    fun onlyAskingStartsTheCooldownOfATargetedPurchase() {
        fun readyAfter(asking: Boolean): Boolean {
            val bot = beginner(herbalist)
            val visit = TradeBotScript(bot, BotTradePurpose.BUY, BotMarketplace.VARROCK, purchaseTarget = Item(199, 5),
                purchasePrice = 30, purchaseDeadline = System.currentTimeMillis() + 60_000L, asking = asking)
            runBlocking<Unit> { visit.completed() }
            return BotMarketCooldown.ready(bot, BotTradePurpose.BUY)
        }
        assertFalse(readyAfter(asking = true))
        assertTrue(readyAfter(asking = false), "Buying from a known seller is no reason to stay away.")
    }
}
