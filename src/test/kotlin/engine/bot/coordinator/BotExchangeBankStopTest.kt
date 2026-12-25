package engine.bot.coordinator

import api.bot.script.AbstractBotScript
import api.bot.script.BotAim
import api.bot.script.ProfitGatheringGoal
import api.bot.script.InventoryProductionFixtures
import api.bot.script.InventoryBotScript
import api.bot.script.ProductionPlan
import api.bot.script.ZonedBotScript
import api.bot.zone.SubZone
import api.predef.*
import engine.exchange.ExchangeService
import game.bot.scripts.ExchangeVisitBotScript
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.skills.CookFoodBotScript
import game.bot.scripts.skills.CutTreeBotScript
import game.bot.scripts.skills.MineBotScript
import io.luna.util.parser.impl.ImportedWidgets
import engine.exchange.ExchangeOffersInterface
import game.skill.mining.Ore
import game.skill.woodcutting.cutTree.Tree
import io.luna.game.model.Position
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.script.BotScriptStack
import kotlinx.coroutines.Job
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verifyNoInteractions
import kotlin.time.Duration.Companion.minutes

/**
 * What a bot leaves at a bank for a visit to the exchange, and what it does not.
 *
 * @author cbartram
 */
internal class BotExchangeBankStopTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val visit = mock(ExchangeVisitBotScript::class.java)

    @AfterEach
    fun restore() {
        `when`(world.exchange).thenReturn(null)
    }

    private fun bank(position: Position = SubZone.GRAND_EXCHANGE.inside): GameObject {
        val bank = mock(GameObject::class.java)
        `when`(bank.position).thenReturn(position)
        return bank
    }

    private fun bot(stack: BotScriptStack = mock(BotScriptStack::class.java)): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.username).thenReturn("banker")
        `when`(bot.scriptStack).thenReturn(stack)
        return bot
    }

    /** Runs [check] with an exchange that is open to bots. */
    private fun open(check: () -> Unit) {
        val exchange = mock(ExchangeService::class.java)
        `when`(exchange.isEnabled).thenReturn(true)
        `when`(world.exchange).thenReturn(exchange)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun running(script: AbstractBotScript) {
        AbstractBotScript::class.java.getDeclaredField("progress").apply { isAccessible = true }.set(script, Job())
    }

    private fun mining(bot: Bot) = MineBotScript(bot, setOf(Ore.IRON), 10.minutes, mutableListOf(SubZone.DWARVEN_MINE))

    /** Puts [script] on the stack of the bot, as the one that runs. */
    private fun runs(bot: Bot, script: ZonedBotScript, vararg others: ZonedBotScript) {
        running(script)
        `when`(bot.scriptStack.current()).thenReturn(script)
        `when`(bot.scriptStack.scripts).thenReturn(listOf(script, *others))
    }

    private fun stop(bot: Bot, bank: GameObject = bank(), now: Long = 1_000L) =
        MerchantingCoordinator.bankStop(bot, bank, now) { visit }

    @Test
    fun aClosedExchangeLooksAtNothingOfABotAtABank() {
        val stack = mock(BotScriptStack::class.java)
        val bot = bot(stack)
        val bank = bank()
        `when`(world.exchange).thenReturn(mock(ExchangeService::class.java))

        assertNull(MerchantingCoordinator.bankStop(bot, bank))

        verifyNoInteractions(stack, bank)
    }

    @Test
    fun aBankStopNearTheDesksLeavesTheWorkAtMostOnceAnHour() = open {
        val bot = bot()
        runs(bot, mining(bot))

        assertNull(stop(bot, bank(Position(2500, 3000))), "the way there and back is too long")
        assertSame(visit, stop(bot))
        assertNull(stop(bot, now = 1_000L + 59 * 60_000L))
        assertSame(visit, stop(bot, now = 1_000L + 60 * 60_000L))
    }

    @Test
    fun aBankStopLeavesNoScriptThatSomethingWaitsFor() = open {
        val bot = bot()
        val below = mining(bot)
        running(below)
        runs(bot, mining(bot), below)

        assertNull(stop(bot))
    }

    @Test
    fun aBankStopLeavesNoScriptOutsideTheList() = open {
        val bot = bot()
        runs(bot, CutTreeBotScript(bot, setOf(Tree.NORMAL), 10.minutes, mutableListOf(SubZone.DWARVEN_MINE)))

        assertNull(stop(bot))
    }

    @Test
    fun aBankStopLeavesNoFightOfAGroupAtABoss() = open {
        val bot = bot()
        runs(bot, NpcCombatScript(bot, 10.minutes, mutableListOf(SubZone.DWARVEN_MINE), groupBoss = true))

        assertNull(stop(bot))
    }

    @Test
    fun aBankStopLeavesNoWorkWithADeadline() = open {
        val bot = bot()
        val cooking = CookFoodBotScript(bot, null, 10.minutes, mutableListOf(SubZone.DWARVEN_MINE))
        runs(bot, cooking)
        InventoryBotScript::class.java.getDeclaredField("productionPlan").apply { isAccessible = true }
            .set(cooking, mock(ProductionPlan::class.java))

        assertNull(stop(bot))

        InventoryBotScript::class.java.getDeclaredField("productionPlan").apply { isAccessible = true }
            .set(cooking, null)
        assertSame(visit, stop(bot))
    }

    @Test
    fun aBankStopLeavesNoGatheringWithAGoal() = open {
        val bot = bot()
        val script = mining(bot)
        runs(bot, script)
        script.profitGathering = mock(ProfitGatheringGoal::class.java)

        assertNull(stop(bot))

        script.profitGathering = null
        assertSame(visit, stop(bot))
    }

    @Test
    fun aBankStopLeavesNoFightWithABossAsItsTarget() = open {
        val bot = bot()
        runs(bot, NpcCombatScript(bot, 10.minutes, mutableListOf(SubZone.GIANT_MOLE_LAIR)))

        assertNull(stop(bot))
    }

    @Test
    fun aBankStopLeavesNoScriptDuringAStint() = open {
        val bot = bot()
        runs(bot, mining(bot))
        mockStatic(BotAim::class.java).use {
            it.`when`<Boolean> { BotAim.inStint(bot) }.thenReturn(true)

            assertNull(stop(bot))
        }
        assertSame(visit, stop(bot))
    }

    @Test
    fun aBankStopLeavesNoScriptThatWouldNotDoItsBankWorkAgain() = open {
        val bot = bot()
        val script = mining(bot)
        runs(bot, script)
        ZonedBotScript::class.java.getDeclaredField("initialPreparationComplete").apply { isAccessible = true }
            .setBoolean(script, true)

        assertNull(stop(bot))
    }
}
