package game.content.revenantCaves

import api.bot.script.InventoryProductionFixtures
import engine.coins.CoinLedger
import engine.coins.CoinSource
import game.content.revenantCaves.RevenantCaves.revenantFeePaid
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks the entry fee of the Revenant Caves.
 *
 * @author cbartram
 */
class RevenantCavesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()

        private const val COINS = 995
    }

    @Test
    fun theFeeComesFromTheInventoryAndThenTheBank() {
        val bot = InventoryProductionFixtures.bot()
        InventoryProductionFixtures.inventory(bot, Item(COINS, 40_000))
        InventoryProductionFixtures.bank(bot, Item(COINS, 70_000))

        assertTrue(RevenantCaves.pay(bot))

        assertEquals(0, bot.inventory.computeAmountForId(COINS))
        assertEquals(10_000, bot.bank.computeAmountForId(COINS))
        assertTrue(bot.revenantFeePaid)
        assertTrue(RevenantCaves.canEnter(bot))
    }

    @Test
    fun nothingIsTakenWhenTheCoinsAreShort() {
        val bot = InventoryProductionFixtures.bot()
        InventoryProductionFixtures.inventory(bot, Item(COINS, 40_000))
        InventoryProductionFixtures.bank(bot, Item(COINS, 50_000))

        assertFalse(RevenantCaves.pay(bot))

        assertEquals(40_000, bot.inventory.computeAmountForId(COINS))
        assertFalse(bot.revenantFeePaid)
        assertFalse(RevenantCaves.canEnter(bot))
    }

    @Test
    fun theLedgerCountsTheFeeAndTheFeeThatAKillerWins() {
        CoinLedger.live.drain(emptyMap()) { true }
        val victim = InventoryProductionFixtures.bot()
        `when`(victim.username).thenReturn("victim")
        InventoryProductionFixtures.bank(victim, Item(COINS, 100_000))
        assertTrue(RevenantCaves.pay(victim))
        val killer = InventoryProductionFixtures.bot()
        `when`(killer.username).thenReturn("killer")
        `when`(victim.position).thenReturn(Position(3200, 10100))
        RevenantCaves.died(victim, killer)
        val fees = CoinLedger.live.drain(emptyMap()) { true }.bots.getValue(CoinSource.FEES)
        assertEquals(RevenantCaves.FEE.toLong(), fees.removed)
        assertEquals(RevenantCaves.FEE.toLong(), fees.made)
    }

    @Test
    fun onlyADeathInsideEndsTheRightToEnter() {
        val bot = InventoryProductionFixtures.bot()
        bot.revenantFeePaid = true

        `when`(bot.position).thenReturn(Position(3100, 3650))
        RevenantCaves.died(bot, null)
        assertTrue(bot.revenantFeePaid)

        `when`(bot.position).thenReturn(Position(3200, 10100))
        RevenantCaves.died(bot, null)
        assertFalse(bot.revenantFeePaid)
    }
}
