package engine.bot.coordinator.skill

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.world
import game.bot.scripts.skills.PickpocketBotScript
import game.skill.thieving.pickpocketNpc.ThievingNpcType
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Verifies that thieves of every higher level bring home herb seeds, and that poor ones steal coins instead.
 *
 * @author cbartram
 */
class ThievingScriptFactoryTest {

    companion object {
        private const val COINS = 995
        private const val RANARR_SEED = 5295

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun thief(level: Int, coins: Int, seeds: Int = 0): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        val thieving = bot.skill(Skill.THIEVING)
        `when`(thieving.staticLevel).thenReturn(level)
        `when`(thieving.level).thenReturn(level)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.username).thenReturn("thief")
        `when`(bot.position).thenReturn(SubZone.DRAYNOR_MAIN.inside)
        InventoryProductionFixtures.inventory(bot, Item(COINS, coins))
        if (seeds > 0) InventoryProductionFixtures.bank(bot, Item(RANARR_SEED, seeds))
        return bot
    }

    /**
     * How many of 200 trips go to Master Farmers only.
     */
    private fun seedTrips(bot: Bot, level: Int, training: Boolean): Int = (1..200).count {
        val script = if (training) ThievingScriptFactory.getTrainingScript(bot, level, ArrayList())
            else ThievingScriptFactory.getProfitScript(bot, level, ArrayList())
        (script as? PickpocketBotScript)?.npcs == setOf(ThievingNpcType.MASTER_FARMER)
    }

    @Test
    fun thievesAboveLevel54StillVisitMasterFarmers() {
        for (level in listOf(55, 70, 99)) {
            val trips = seedTrips(thief(level, coins = 5_000_000), level, training = false)
            assertTrue(trips in 10..100, "level=$level trips=$trips")
        }
        assertTrue(seedTrips(thief(80, coins = 5_000_000), 80, training = true) > 0)
    }

    @Test
    fun poorThievesStealCoins() {
        val bot = thief(70, coins = 1)
        assertEquals(0, seedTrips(bot, 70, training = false))
        val script = ThievingScriptFactory.getProfitScript(bot, 70, ArrayList()) as PickpocketBotScript
        assertEquals(setOf(ThievingNpcType.PALADIN), script.npcs)
    }

    @Test
    fun aBankFullOfSeedsIsEnough() {
        assertEquals(0, seedTrips(thief(70, coins = 5_000_000, seeds = 60), 70, training = false))
    }

    @Test
    fun theShareGrowsWhileSeedsAreShort() {
        assertEquals(0.0, ThievingScriptFactory.masterFarmerShare(37, 0, seedsShort = true))
        val short = ThievingScriptFactory.masterFarmerShare(38, 0, seedsShort = true)
        val plenty = ThievingScriptFactory.masterFarmerShare(99, 0, seedsShort = false)
        assertTrue(short > plenty && plenty > 0.0, "short=$short plenty=$plenty")
    }
}
