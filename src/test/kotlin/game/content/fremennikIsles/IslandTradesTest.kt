package game.content.fremennikIsles

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks that nobody loses coins, hides or helms when Mawnis Burowgar sells helms and Thakkrad Sigmundson cures hides.
 *
 * @author cbartram
 */
class IslandTradesTest {

    companion object {

        private const val COINS = 995
        private const val SPADE = 952

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
    private lateinit var inventory: Inventory

    @BeforeEach
    fun setUp() {
        inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
    }

    private fun carry(coins: Int, spades: Int = 0, hides: Int = 0) {
        if (coins > 0) inventory.add(Item(COINS, coins))
        repeat(spades) { inventory.add(Item(SPADE)) }
        repeat(hides) { inventory.add(Item(FremennikIsles.YAK_HIDE)) }
    }

    private fun amount(id: Int) = inventory.computeAmountForId(id)

    @Test
    fun aHelmCostsFiftyThousandCoins() {
        carry(coins = 50_001)
        assertEquals(1, FremennikIsles.sellHelms(player, 1))
        assertEquals(1, amount(FremennikIsles.HELM))
        assertEquals(1, amount(COINS))
    }

    @Test
    fun nobodyBuysMoreHelmsThanTheyCanPay() {
        carry(coins = 149_999)
        assertEquals(2, FremennikIsles.sellHelms(player, Int.MAX_VALUE))
        assertEquals(2, amount(FremennikIsles.HELM))
        assertEquals(49_999, amount(COINS))
    }

    @Test
    fun aPoorPlayerKeepsTheirCoins() {
        carry(coins = 49_999)
        assertEquals(0, FremennikIsles.sellHelms(player, 1))
        assertEquals(49_999, amount(COINS))
    }

    @Test
    fun aFullPackHoldsTheSaleUp() {
        carry(coins = 60_000, spades = 27)
        assertEquals(0, FremennikIsles.sellHelms(player, 1))
        assertEquals(60_000, amount(COINS))
    }

    @Test
    fun theLastCoinsMakeRoomForAHelm() {
        carry(coins = 100_000, spades = 26)
        assertEquals(2, FremennikIsles.sellHelms(player, 5))
        assertEquals(2, amount(FremennikIsles.HELM))
        assertEquals(0, amount(COINS))
    }

    @Test
    fun aFullPackTakesOnlyWhatFits() {
        carry(coins = 500_000, spades = 26)
        assertEquals(1, FremennikIsles.sellHelms(player, 5))
        assertEquals(450_000, amount(COINS))
    }

    @Test
    fun curingTakesFiveCoinsForEachHide() {
        carry(coins = 100, hides = 3)
        assertEquals(3, FremennikIsles.cure(player, Int.MAX_VALUE))
        assertEquals(85, amount(COINS))
        assertEquals(0, amount(FremennikIsles.YAK_HIDE))
        assertEquals(3, amount(FremennikIsles.CURED_YAK_HIDE))
    }

    @Test
    fun curingStopsWhenTheCoinsRunOut() {
        carry(coins = 11, hides = 5)
        assertEquals(2, FremennikIsles.cure(player, Int.MAX_VALUE))
        assertEquals(1, amount(COINS))
        assertEquals(3, amount(FremennikIsles.YAK_HIDE))
        assertEquals(2, amount(FremennikIsles.CURED_YAK_HIDE))
    }

    @Test
    fun nobodyPaysWithoutHides() {
        carry(coins = 100)
        assertEquals(0, FremennikIsles.cure(player, 1))
        assertEquals(100, amount(COINS))
    }
}
