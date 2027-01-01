package game.content.wildernessLairs

import api.bot.script.InventoryProductionFixtures
import api.killcount.CountedBoss
import api.predef.*
import game.content.wildernessLairs.LairFee.lairFeeAmount
import game.content.wildernessLairs.LairFee.lairFeeKills
import game.content.wildernessLairs.LairFee.lairFeePaid
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mockingDetails

/**
 * Checks the fee that the Wilderness lairs share, its discount and who wins it.
 *
 * @author cbartram
 */
class LairFeeTest {

    companion object {
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val plr = InventoryProductionFixtures.bot()

    @BeforeEach
    fun forgetDrops() = clearInvocations(world.items)

    private fun coins(bot: Bot) = bot.inventory.computeAmountForId(COINS) to bot.bank.computeAmountForId(COINS)

    /** The coins that were dropped. */
    private fun dropped() = mockingDetails(world.items).invocations.filter { it.method.name == "register" }
        .sumOf { (it.arguments[0] as GroundItem).amount }

    @Test
    fun theInventoryPaysBeforeTheBank() {
        InventoryProductionFixtures.inventory(plr, Item(COINS, 20_000))
        InventoryProductionFixtures.bank(plr, Item(COINS, 70_000))
        assertTrue(LairFee.pay(plr))
        assertEquals(0 to 40_000, coins(plr))
        assertEquals(0, LairFee.due(plr))
        assertTrue(LairFee.pay(plr))
        assertEquals(0 to 40_000, coins(plr))
    }

    @Test
    fun eachKillTakesTenThousandOffTheNextFee() {
        assertEquals(listOf(50_000, 40_000, 30_000, 20_000, 10_000, 0, 0), (0..6).map {
            plr.lairFeeKills = it
            LairFee.due(plr)
        })
    }

    @Test
    fun payingUsesTheKillsUp() {
        InventoryProductionFixtures.inventory(plr, Item(COINS, 90_000))
        plr.lairFeeKills = 2
        assertTrue(LairFee.pay(plr))
        assertEquals(60_000 to 0, coins(plr))
        plr.lairFeePaid = false
        assertEquals(LairFee.FEE, LairFee.due(plr))
    }

    @Test
    fun bossesOutsideOfTheseLairsGiveNoDiscount() {
        LairFee.killed(plr, CountedBoss.CHAOS_ELEMENTAL)
        assertEquals(0, plr.lairFeeKills)
    }

    @Test
    fun aKillerWinsWhatTheVictimPaid() {
        InventoryProductionFixtures.inventory(plr, Item(COINS, 50_000))
        plr.lairFeeKills = 1
        assertTrue(LairFee.pay(plr))
        LairFee.died(plr, InventoryProductionFixtures.bot())
        assertEquals(40_000, dropped())
        assertFalse(plr.lairFeePaid)
        assertEquals(0, plr.lairFeeAmount)
    }

    @Test
    fun aMonsterDoesNotTakeTheFee() {
        InventoryProductionFixtures.inventory(plr, Item(COINS, 50_000))
        assertTrue(LairFee.pay(plr))
        LairFee.died(plr, null)
        assertTrue(plr.lairFeePaid)
        assertEquals(0, dropped())
    }

    @Test
    fun theFeeIsSafeOnceThePlayerHasLeftTheWilderness() {
        InventoryProductionFixtures.inventory(plr, Item(COINS, 50_000))
        assertTrue(LairFee.pay(plr))
        LairFee.leftWilderness(plr)
        LairFee.died(plr, InventoryProductionFixtures.bot())
        assertTrue(plr.lairFeePaid)

        // The next visit puts it at stake again.
        assertTrue(LairFee.pay(plr))
        LairFee.died(plr, InventoryProductionFixtures.bot())
        assertFalse(plr.lairFeePaid)
    }
}
