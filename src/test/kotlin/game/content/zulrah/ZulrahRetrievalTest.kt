package game.content.zulrah

import api.attr.Attr
import io.luna.game.model.mob.attr.AttributeMap
import api.bot.script.InventoryProductionFixtures
import api.killcount.CountedBoss
import api.killcount.KillCounts
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.persistence.PlayerData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks what Priestess Zul-Gwenwynig keeps, what she wants for it, and that it survives a save.
 *
 * @author cbartram
 */
class ZulrahRetrievalTest {

    private companion object {
        const val WHIP = 4151
        const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private fun player(attributes: AttributeMap = AttributeMap()): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.attributes()).thenReturn(attributes)
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        `when`(player.bank.computeAmountForId(COINS)).thenReturn(0)
        return player
    }

    private fun ids(items: Iterable<Item?>) = items.filterNotNull().groupBy { it.id }.mapValues { (_, all) -> all.sumOf { it.amount } }

    @Test
    fun `she gives everything back for free at first`() {
        val player = player()
        ZulrahRetrieval.take(player, listOf(Item(WHIP), Item(COINS, 700)))
        assertEquals(mapOf(WHIP to 1, COINS to 700), ids(ZulrahRetrieval.items(player)))
        assertEquals(0, ZulrahRetrieval.fee(player))
        ZulrahRetrieval.giveBack(player)
        assertEquals(mapOf(WHIP to 1, COINS to 700), ids(player.inventory))
        assertTrue(ZulrahRetrieval.items(player).isEmpty())
    }

    @Test
    fun `from fifty kills on she wants a fee, and only once for the same items`() {
        val player = player()
        repeat(49) { KillCounts.record(player, CountedBoss.ZULRAH) }
        ZulrahRetrieval.take(player, List(30) { Item(WHIP) })
        assertEquals(0, ZulrahRetrieval.fee(player))
        KillCounts.record(player, CountedBoss.ZULRAH)
        assertEquals(100_000, ZulrahRetrieval.fee(player))

        ZulrahRetrieval.giveBack(player)
        assertEquals(30, ZulrahRetrieval.items(player).size, "nothing comes back without the coins")

        player.inventory.add(Item(COINS, 100_000))
        ZulrahRetrieval.giveBack(player)
        assertEquals(mapOf(WHIP to 28), ids(player.inventory))
        assertEquals(2, ZulrahRetrieval.items(player).size)
        assertEquals(0, ZulrahRetrieval.fee(player))

        player.inventory.clear()
        ZulrahRetrieval.giveBack(player)
        assertEquals(mapOf(WHIP to 2), ids(player.inventory))
    }

    @Test
    fun `another death loses them, and a new one at the shrine replaces them`() {
        val player = player()
        ZulrahRetrieval.take(player, listOf(Item(WHIP)))
        ZulrahRetrieval.died(player)
        assertTrue(ZulrahRetrieval.items(player).isEmpty())
        ZulrahRetrieval.take(player, listOf(Item(COINS, 5)))
        assertEquals(mapOf(COINS to 5), ids(ZulrahRetrieval.items(player)))
    }

    @Test
    fun `a save keeps what she holds`() {
        val player = player()
        ZulrahRetrieval.take(player, listOf(Item(WHIP), Item(COINS, 12)))
        val data = PlayerData("somebody")
        data.attributes = player.attributes().save()
        val json = Attr.gson().toJson(data)
        val loaded = AttributeMap().also { it.load(Attr.gson().fromJson(json, PlayerData::class.java).attributes) }
        assertEquals(mapOf(WHIP to 1, COINS to 12), ids(ZulrahRetrieval.items(player(loaded))))
    }
}
