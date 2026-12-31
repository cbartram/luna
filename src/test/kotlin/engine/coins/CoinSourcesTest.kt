package engine.coins

import api.bot.script.InventoryProductionFixtures
import api.predef.ctx
import api.predef.world
import engine.trade.OfferTradeInterface
import game.content.duelArena.DuelArena
import game.player.login.starterPackage.StarterKit
import game.skill.magic.lowHighAlch.AlchemyAction
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.any
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import api.predef.ext.*

/**
 * Tests that the places of the game that make, remove and move coins are counted as such.
 *
 * @author cbartram
 */
class CoinSourcesTest {

    private companion object {
        const val COINS = 995
        const val SCIMITAR = 1333

        @BeforeAll
        @JvmStatic
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            if (VarpDefinition.ALL.get(286).isEmpty) VarpDefinition.ALL.storeDefinition(VarpDefinition(286, 0))
            // The character screen and the windows of a trade and of a duel stake.
            for (id in listOf(3559, 3323, 3321, 6575, 6573)) {
                if (WidgetDefinition.ALL.get(id).isEmpty) {
                    val window = mock(WidgetDefinition::class.java)
                    `when`(window.id()).thenReturn(id)
                    WidgetDefinition.ALL.storeDefinition(window)
                }
            }
        }
    }

    private val ledger = CoinLedger.live

    private lateinit var bot: Bot

    @BeforeEach
    fun setUp() {
        bot = bot("counted")
        ledger.startingWith(emptyMap())
        ledger.drain(emptyMap()) { true }
    }

    private fun bot(name: String): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.username).thenReturn(name)
        // Without a script, a real bot neither casts nor trades, so the fixture counts as a person there.
        `when`(bot.isViewableFrom(any())).thenReturn(true)
        `when`(bot.rights).thenReturn(PlayerRights.PLAYER)
        `when`(bot.position).thenReturn(Position(3200, 3200))
        for (container in listOf(bot.inventory, bot.bank)) container.addListener(CoinListener(bot))
        return bot
    }

    /**
     * What has been counted for bots, as `source to (made, removed)`.
     */
    private fun counted() = ledger.drain(emptyMap()) { true }.bots.mapValues { it.value.made to it.value.removed }

    /**
     * Gives coins that were there before, which counts for nothing.
     */
    private fun owns(amount: Int, owner: Bot = bot) {
        owner.inventory.add(Item(COINS, amount))
        ledger.moved(owner, amount.toLong())
    }

    private fun <T> withValue(id: Int, value: Int, block: () -> T): T {
        val field = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        val definition = ItemDefinition.ALL.retrieve(id)
        val original = field.getInt(definition)
        field.setInt(definition, value)
        try {
            return block()
        } finally {
            field.setInt(definition, original)
        }
    }

    private fun onTheGround(item: GroundItem): Pair<GroundItemList, () -> Unit> {
        val list = GroundItemList(world)
        val task = ArgumentCaptor.forClass(Task::class.java)
        list.startExpirationTask()
        verify(world, atLeastOnce()).schedule(task.capture())
        val execute = task.value.javaClass.getDeclaredMethod("execute").apply { isAccessible = true }
        assertTrue(list.register(item))
        return list to { repeat(1_000) { execute.invoke(task.value) } }
    }

    private fun drop(amount: Int, owner: Bot = bot) =
        GroundItem(ctx, Item(COINS, amount), Position(3200, 3200), ChunkUpdatableView.localView(owner))

    private fun monsterDrop(amount: Int) = DeathGroundItem(ctx, COINS, amount, Position(3200, 3200),
        ChunkUpdatableView.localView(bot), mock(Npc::class.java))

    @Test
    fun `coins that nobody explains are made or removed by the rest`() {
        bot.inventory.add(Item(COINS, 500))
        assertEquals(mapOf(CoinSource.OTHER to (500L to 0L)), counted())

        bot.inventory.remove(Item(COINS, 200))
        assertEquals(mapOf(CoinSource.OTHER to (0L to 200L)), counted())
    }

    @Test
    fun `the bank changes nothing`() {
        owns(1_000)
        bot.inventory.remove(Item(COINS, 1_000))
        bot.bank.add(Item(COINS, 1_000))
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `alchemy makes coins`() {
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(bot.skill(6).level).thenReturn(99)
        listOf(Item(SCIMITAR), Item(561, 10), Item(554, 50)).forEach { bot.inventory.add(it) }
        withValue(SCIMITAR, 25_600) { AlchemyAction(bot, AlchemyType.HIGH, 0, bot.inventory[0]!!).execute() }
        val coins = bot.inventory.computeAmountForId(COINS).toLong()

        assertTrue(coins > 0)
        assertEquals(mapOf(CoinSource.ALCHEMY to (coins to 0L)), counted())
    }

    @Test
    fun `a shop makes coins for what it buys and removes them for what it sells`() {
        val shop = Shop(world, "Swords", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        bot.inventory.add(Item(SCIMITAR))
        withValue(SCIMITAR, 25_600) {
            assertTrue(shop.sell(bot, 0, 1))
            val paid = bot.inventory.computeAmountForId(COINS).toLong()
            assertEquals(mapOf(CoinSource.SHOP_SALES to (paid to 0L)), counted())

            owns(100_000)
            val before = bot.inventory.computeAmountForId(COINS).toLong()
            assertTrue(shop.buy(bot, 0, 1))
            val cost = before - bot.inventory.computeAmountForId(COINS)
            assertTrue(cost > 0)
            assertEquals(mapOf(CoinSource.SHOP_PURCHASES to (0L to cost)), counted())
        }
    }

    @Test
    fun `the coins of a monster count when they are picked up, and only then`() {
        val (list, _) = onTheGround(monsterDrop(70))
        assertTrue(counted().isEmpty())

        val item = list.iterator().next()
        assertTrue(list.pickUp(item, bot))
        bot.inventory.add(Item(COINS, 70))
        assertEquals(mapOf(CoinSource.DROPS to (70L to 0L)), counted())
    }

    @Test
    fun `coins of a monster that nobody takes never count`() {
        val (list, expire) = onTheGround(monsterDrop(70))
        expire()
        assertEquals(0, list.size())
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `dropped coins are removed only when they vanish`() {
        owns(300)
        bot.inventory.remove(Item(COINS, 300))
        val (list, expire) = onTheGround(drop(300))
        assertTrue(counted().isEmpty())

        expire()
        assertEquals(0, list.size())
        assertEquals(mapOf(CoinSource.GROUND to (0L to 300L)), counted())
    }

    @Test
    fun `dropped coins that somebody takes are neither made nor removed`() {
        val other = bot("other")
        owns(300)
        bot.inventory.remove(Item(COINS, 300))
        val (list, _) = onTheGround(DeathGroundItem(ctx, COINS, 300, Position(3200, 3200),
            ChunkUpdatableView.localView(other), bot))
        assertTrue(list.pickUp(list.iterator().next(), other))
        other.inventory.add(Item(COINS, 300))
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `a stake is not a loss`() {
        val other = bot("opponent")
        for (player in listOf(bot, other)) {
            `when`(player.position).thenReturn(Position(3367, 3275))
            `when`(player.isAlive).thenReturn(true)
            `when`(player.overlays.player.overlays.getOverlay(DuelArena.DuelInterface::class.java)).thenReturn(null)
        }
        owns(400)
        assertTrue(DuelArena.Duel(bot, other).stake(bot, 0, COINS, 400))
        assertEquals(0, bot.inventory.size())
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `coins in an open trade offer are not a loss`() {
        val other = bot("partner")
        owns(400)
        val offer = OfferTradeInterface(other)
        `when`(other.overlays.player.overlays.getOverlay(OfferTradeInterface::class.java))
            .thenReturn(OfferTradeInterface(bot))
        offer.items.setListeners(CoinListener(bot))
        offer.add(bot, 0, 400)
        assertEquals(0, bot.inventory.size())
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `a starter kit makes coins`() {
        `when`(bot.isBot).thenReturn(true)
        StarterKit.firstLogin(bot)
        assertEquals(mapOf(CoinSource.STARTER to (10_000L to 0L)), counted())
    }

    @Test
    fun `a thief makes the coins of the loot`() {
        val loot = listOf(Item(COINS, 30), Item(SCIMITAR))
        loot.forEach { bot.inventory.add(it) }
        ledger.stolen(bot, loot)
        assertEquals(mapOf(CoinSource.THIEVING to (30L to 0L)), counted())
    }

    @Test
    fun `a trade between two players makes nothing`() {
        val other = bot("buyer")
        owns(50, other)
        other.inventory.remove(Item(COINS, 50))
        bot.inventory.add(Item(COINS, 50))
        ledger.traded(bot, other, listOf(Item(SCIMITAR)), listOf(Item(COINS, 50)))
        assertTrue(counted().isEmpty())
    }

    @Test
    fun `a temporary bot is left out`() {
        `when`(bot.isTemporary).thenReturn(true)
        bot.inventory.add(Item(COINS, 500))
        assertTrue(counted().isEmpty())
    }
}
