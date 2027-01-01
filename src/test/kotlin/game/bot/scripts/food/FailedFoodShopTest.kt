package game.bot.scripts.food

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.OptionalInt
import kotlin.time.Duration.Companion.minutes

/**
 * Checks which food shops a bot leaves alone after a trip to one failed.
 *
 * @author cbartram
 */
class FailedFoodShopTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private val home = Position(3093, 3244)
    private val seller = Position(2648, 2663)

    private fun at(bot: Bot, position: Position) = bot.also { `when`(it.position).thenReturn(position) }

    @Test
    fun aBotThatSkipsEveryShopHasNoShopToTry() {
        val bot = at(InventoryProductionFixtures.bot(), home)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.isAlive).thenReturn(true)
        InventoryProductionFixtures.bank(bot, Item(995, 100_000))
        val shop = mock(Shop::class.java, RETURNS_DEEP_STUBS)
        val area = mock(SimpleBoxArea::class.java)
        `when`(area.centerPosition).thenReturn(Position(3100, 3250))
        val stock = listOf(Item(379, 100))
        `when`(shop.name).thenReturn("Fish Shop")
        `when`(shop.currency).thenReturn(Currency.COINS)
        `when`(shop.npcSellers).thenReturn(listOf(Shop.NpcSeller(1, 1, null, area)))
        `when`(shop.items.iterator()).thenAnswer { stock.toMutableList().iterator() }
        `when`(shop.computeBuyValue(379, 1)).thenReturn(OptionalInt.of(150))
        val world = mock(World::class.java, RETURNS_DEEP_STUBS)
        `when`(world.shops.values()).thenReturn(listOf(shop))
        `when`(bot.world).thenReturn(world)
        assertTrue(BuyFoodNearbyScript.mayTry(bot))
        BuyFoodNearbyScript.failed(bot, "Fish Shop", home, Position(3100, 3250))
        assertFalse(BuyFoodNearbyScript.mayTry(bot))
    }

    @Test
    fun aShopThatFailedIsLeftAloneForAWhileNearWhereItFailed() {
        val bot = at(InventoryProductionFixtures.bot(), home)
        assertFalse(BuyFoodNearbyScript.skips(bot, "Void Knight General Store", 0))
        BuyFoodNearbyScript.failed(bot, "Void Knight General Store", home, seller, 0)
        assertTrue(BuyFoodNearbyScript.skips(bot, "Void Knight General Store", 1))
        assertFalse(BuyFoodNearbyScript.skips(bot, "Another shop", 1))
        assertTrue(BuyFoodNearbyScript.skips(at(bot, seller), "Void Knight General Store", 1))
        assertFalse(BuyFoodNearbyScript.skips(bot, "Void Knight General Store", 20.minutes.inWholeMilliseconds))
        assertFalse(BuyFoodNearbyScript.skips(at(bot, Position(3222, 3700)), "Void Knight General Store", 1))
    }
}
