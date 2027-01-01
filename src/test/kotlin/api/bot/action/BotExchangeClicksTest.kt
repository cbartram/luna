package api.bot.action

import org.mockito.ArgumentMatchers.anyLong
import io.luna.game.model.mob.Spellbook
import engine.bot.gear.BotGearSet
import io.luna.game.model.EntityState
import engine.bot.coordinator.MerchantWork
import game.bot.scripts.skills.PickpocketBotScript
import game.bot.scripts.CollectGroundItemBotScript
import org.junit.jupiter.api.Assertions.assertNotNull
import com.google.common.collect.ImmutableSet
import io.luna.game.model.def.WantedItemDefinition
import game.skill.fishing.catchFish.Tool
import game.bot.scripts.trading.TradeBotScript
import game.bot.scripts.skills.FishBotScript
import engine.bot.coordinator.GoldAcquisitionCoordinator
import api.bot.boss.BossOutings
import api.bot.boss.BossCalls
import api.bot.script.ProfitGatheringGoal
import api.bot.action.trading.BotTradeItem
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotExchangeOrders
import io.luna.game.model.mob.bot.io.BotClient
import engine.bot.coordinator.skill.ProductionCatalogue
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import api.bot.action.BotPotionActionHandler
import io.luna.game.model.item.economy.ItemPriceData
import api.predef.runecrafting
import api.predef.woodcutting
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.anyBoolean
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.spy
import java.util.concurrent.Executor
import java.util.OptionalInt
import java.util.Optional
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.Skill
import io.luna.game.model.item.shop.ShopManager
import io.luna.game.model.item.shop.Shop
import game.skill.runecrafting.craftRune.CraftableRune
import game.bot.scripts.trading.NativeShopProfitScript
import game.bot.scripts.trading.GeneralStoreShoppingScript
import game.bot.scripts.skills.CutTreeBotScript
import io.luna.game.model.item.shop.ShopInterface
import engine.bot.coordinator.skill.WoodcuttingScriptFactory
import engine.bot.coordinator.skill.BotProductionPlanner
import engine.bot.coordinator.EquipmentDropSources
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.bot.scripts.combat.npc.CampRules
import game.bot.scripts.combat.npc.SlayerKit
import api.bot.script.BotScript.ActionSafety
import java.util.EnumSet
import api.predef.SKILL_MAGIC
import api.predef.SKILL_RANGED
import api.predef.SKILL_PRAYER
import api.predef.SKILL_HITPOINTS
import api.predef.SKILL_DEFENCE
import api.predef.SKILL_STRENGTH
import api.predef.SKILL_ATTACK
import io.luna.util.parser.impl.NpcCombatDefinitionFileParser
import io.luna.util.parser.AreaFiles
import io.luna.game.model.def.NpcCombatDefinition
import game.bot.scripts.BarrowsBotScript
import engine.bot.coordinator.HuntValue
import game.bot.scripts.NpcCombatScript
import api.drops.SimpleDropTable
import api.drops.DropTableItem
import api.drops.DropTableHandler
import api.drops.DropTable
import api.bot.combat.KillValue
import engine.bot.coordinator.CampChoice
import engine.bot.coordinator.BarrowsOrders
import engine.bot.coordinator.EquipmentDropJobs
import api.predef.itemDef
import api.predef.gameService
import api.bot.action.BotShopActionHandler
import api.bot.action.trading.NativeShopOpportunities
import api.bot.action.trading.BotExchangePurchase
import api.bot.action.trading.BotExchangeKeep
import api.bot.script.InventoryBotScript
import api.bot.script.BotScript
import api.bot.script.BotAim
import kotlin.time.Duration.Companion.minutes
import io.luna.game.model.mob.bot.script.BotScriptManager
import com.google.common.collect.ImmutableSetMultimap
import game.bot.scripts.NpcDropGatheringScript
import api.bot.script.EquipmentDropPlan
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.clearInvocations
import com.google.gson.JsonObject
import game.bot.scripts.trading.NativeProductionSaleScript
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.InventoryProductionFixtures
import api.bot.action.trading.BotExchangeBuying
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotExchangeSelling.Lot
import engine.exchange.Items.FEATHER
import engine.exchange.Items.WHIP
import game.bot.scripts.ExchangeReturnBotScript
import game.bot.scripts.ExchangeReturnReflexScript
import game.bot.scripts.ExchangeVisitBotScript
import org.junit.jupiter.api.Assertions.assertFalse
import org.mockito.ArgumentMatchers.contains
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.times
import io.luna.LunaContext
import io.luna.game.model.mob.bot.script.BotScriptStack
import io.luna.game.model.mob.bot.brain.BotPersonality
import io.luna.game.model.mob.bot.brain.BotPreference
import io.luna.game.model.mob.attr.Attribute
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlinx.coroutines.runBlocking
import api.bot.action.trading.BotMerchantCapital
import engine.bot.coordinator.skill.NativeProductionOpportunities
import api.bot.zone.SubZone
import api.predef.world
import com.google.common.collect.ImmutableList
import com.google.common.collect.Multimap
import engine.bank.Banking
import engine.exchange.CollectionBoxInterface
import engine.exchange.ExchangeDesk
import engine.exchange.ExchangeOffer
import engine.exchange.ExchangeOfferDetail
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeRefusal
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.event.Event
import io.luna.game.event.EventListener
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.event.impl.WidgetItemClickEvent.WidgetItemFirstClickEvent
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.`object`.GameObject
import io.luna.game.task.Task
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.util.parser.impl.ImportedWidgets
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertNull
import api.bot.action.trading.BotExchangePricing
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Path
import java.util.function.Predicate
import api.predef.scriptListeners
import api.predef.scriptMatchers
import api.event.Matcher

/**
 * The moves of a bot on the Grand Exchange, clicked through the screens of a client, with the sum of all items and coins
 * after each of them.
 *
 * @author cbartram
 */
internal class BotExchangeClicksTest {

    companion object {
        const val GOLD_BAR = 2357
        const val SAPPHIRE = 1607
        const val BALL_OF_WOOL = 1759
        const val COSMIC_RUNE = 564
        const val WATER_RUNE = 555
        const val AMULET_MOULD = 1595
        const val SAPPHIRE_AMULET = 1694
        const val AMULET_OF_MAGIC = 1727
        const val SHAFT = 52
        const val SWORDFISH = 371
        const val TUNA = 359
        const val VIAL = 229
        const val LOBSTER = 379
        const val KNIFE = 946
        const val BRONZE_AXE = 1351
        const val FIRE_TALISMAN = 1442
        const val FIRE_RUNE = 554
        const val PURE_ESSENCE = 7936

        /** An item that the exchange does not list, a member's card of a quest. */
        private const val UNLISTED = 1

        /** Something that does not stack, to take up slots. */
        private const val FILLER = 1205


        private val BUTTONS = listOf("history", "repeat", "collect_options.1", "collect_options.2") +
            (1..8).flatMap { listOf("slot$it.buy", "slot$it.sell", "slot$it.options.1", "slot$it.options.2") } +
            listOf("detail.setup.quantity_type", "detail.setup.price_type", "detail.confirm.confirm",
                "detail.warning.yes")

        @JvmStatic
        @BeforeAll
        fun items() {
            // What a bot keeps for itself includes its equipment.
            InventoryProductionFixtures.initializeCombat()
            Items.initialize()
            if (VarpDefinition.ALL.get(ExchangeOfferDetail.ITEM_SEARCH_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(ExchangeOfferDetail.ITEM_SEARCH_VARP, 0))
            }
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld
    private lateinit var alice: Bot
    private lateinit var handler: BotActionHandler
    private lateinit var exchange: BotExchangeActionHandler
    private lateinit var clicks: Set<EventMatcherListener<*>>
    private lateinit var listeners: List<EventListener<*>>

    /** The names of the buttons that were clicked. */
    private val clicked = ArrayList<String>()

    /** Runs before and after a click on a button, by its name. */
    private var beforeClick: (String) -> Unit = {}
    private var afterClick: (String) -> Unit = {}

    private var inCombat = false

    /** If nothing that a waiting bot looks for happens any more. */
    private var frozen = false

    /** What a click on a clerk or a bank does, how often one was made, and where the bot was walked to. */
    private var onInteract: () -> Boolean = { false }
    private var interacted = 0
    private var stands = emptyList<Position>()
    private val walks = ArrayList<List<Any?>>()

    /** If a walk and the way to a bank work, and what happens after something was taken out of the bank. */
    private var walkWorks = false
    private var bankWorks = true
    private var afterWithdraw: () -> Unit = {}
    private lateinit var banking: BotBankingActionHandler

    private fun offerId(name: String) = ImportedWidgets.id("exchange_offers.$name").let { id ->
        if (name.endsWith(".1") || name.endsWith(".2")) {
            api.widget.OptionButton("exchange_offers.${name.dropLast(2)}").id(name.takeLast(1).toInt())
        } else id
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(matcher: Matcher<*, *>) =
        Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            .get(matcher) as Multimap<Any, EventMatcherListener<Event>>

    private fun press(id: Int) {
        actions(Matcher.ALL.getValue(ButtonClickEvent::class))[id].single { it in clicks }
            .apply(ButtonClickEvent(alice, id))
    }

    /** The windows that this test added definitions for. */
    private val added = ArrayList<Int>()

    /**
     * Opening a window looks its definition up, and the published cache has none of these screens. [removeWindows] takes
     * them out again, since other tests define these screens with their widgets in them.
     */
    private fun window(name: String) {
        val id = ImportedWidgets.id(name)
        if (WidgetDefinition.ALL.lookupAll { it.id() == id }.isEmpty()) {
            WidgetDefinition.ALL.storeDefinition(WidgetDefinition(id, -1, WidgetDefinition.WidgetType.CONTAINER,
                emptyArray(), emptyArray(), false, emptyArray(), "", "", -1, -1, 0, 0))
            added += id
        }
    }

    private fun removeWindows() {
        val field = WidgetDefinition.ALL.javaClass.getDeclaredField("definitions")
        field.isAccessible = true
        val definitions = field.get(WidgetDefinition.ALL) as Array<*>
        added.forEach { java.lang.reflect.Array.set(definitions, it, null) }
        added.clear()
    }

    /**
     * Clicks on the screens go to the output of the bot without the check that the widget is on the open screen, which
     * needs the cache with the screens.
     */
    private fun widgets(): BotWidgetActionHandler {
        val widgets = mock(BotWidgetActionHandler::class.java)
        `when`(widgets.clickButton(anyInt(), anyInt())).thenAnswer { alice.output.clickButton(it.getArgument(1)) }
        `when`(widgets.clickContainerAction(anyInt(), anyInt(), anyInt(), anyInt(), anyInt())).thenAnswer {
            alice.output.sendItemWidgetClick(it.getArgument(2), it.getArgument(3), it.getArgument(1),
                it.getArgument(4))
        }
        `when`(widgets.enterAmount(anyInt())).thenAnswer { alice.output.enterAmount(it.getArgument(0)) }
        return widgets
    }

    /** Runs [check] on a world with the screens, their scripts and a bot that stands at the desks. */
    private fun withDesk(check: suspend TestScope.() -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            for (screen in listOf("exchange_offers", "exchange_items", "collection_box")) {
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(screen) }.thenReturn(true)
            }
            val firstMatcher = scriptMatchers.size
            val firstListener = scriptListeners.size
            val economy = world.economy
            try {
                Class.forName("engine.exchange.ExchangeScreens").getConstructor(Array<String>::class.java)
                    .newInstance(emptyArray<String>() as Any)
                clicks = scriptMatchers.drop(firstMatcher).toSet()
                listeners = scriptListeners.drop(firstListener)
                prepare()
                runTest { check() }
            } finally {
                val added = scriptMatchers.drop(firstMatcher).toSet()
                Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
                scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
                scriptListeners.subList(firstListener, scriptListeners.size).clear()
                doNothing().`when`(world).schedule(any(Task::class.java))
                // The world is shared with other test classes, in which this clerk would be a threat to a bot.
                val locator = world.locator
                doReturn(emptySet<Npc>()).`when`(locator).findViewableNpcs(any(), any<Predicate<Npc>>())
                removeWindows()
                `when`(world.economy).thenReturn(economy)
            }
        }
    }

    private fun prepare() {
        val names = BUTTONS.associateBy { offerId(it) }
        val box = ImportedWidgets.id("collection_box.bank")
        listOf("exchange_offers", "exchange_items", "collection_box").forEach(::window)

        // The tasks of a waiting bot run at once. The click that they wait for has been answered by then.
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        doAnswer { invocation ->
            val task = invocation.getArgument<Task>(0)
            if (frozen) return@doAnswer null
            repeat(80) {
                server.settle()
                run.invoke(task)
            }
            null
        }.`when`(world).schedule(any(Task::class.java))

        alice = player("alice", listOf(Item(LOGS_NOTE, 50), Item(COINS, 10_000)))
        `when`(server.world.economy.peekPrice(LOGS)).thenReturn(20L)

        `when`(alice.output.clickButton(anyInt())).thenAnswer {
            val id = it.getArgument<Int>(0)
            val name = names[id] ?: if (id == box) "box.bank" else "$id"
            clicked += name
            beforeClick(name)
            press(id)
            server.settle()
            afterClick(name)
            true
        }
        `when`(alice.output.sendItemWidgetClick(anyInt(), anyInt(), anyInt(), anyInt())).thenAnswer {
            val event = WidgetItemFirstClickEvent(alice, it.getArgument(1), it.getArgument(2), it.getArgument(3))
            @Suppress("UNCHECKED_CAST")
            listeners.filter { listener -> listener.eventType == WidgetItemFirstClickEvent::class.java }
                .forEach { listener -> (listener as EventListener<Event>).apply(event) }
            true
        }
        `when`(alice.output.enterAmount(anyInt())).thenAnswer {
            val prompt = alice.overlays.getOverlay(NumberInput::class.java)!!
            alice.overlays.overlayMap.values.remove(prompt)
            prompt.input(alice, it.getArgument(0))
            true
        }

        // Answers by name, since the suspending functions take no matchers.
        val widgets = widgets()
        val interactions = mock(BotInteractionActionHandler::class.java) { invocation ->
            // A function that is internal has the name of its module behind it.
            when (invocation.method.name.substringBefore('$')) {
                "interact" -> {
                    interacted++
                    onInteract()
                }

                "interactionStands" -> stands
                else -> RETURNS_DEFAULTS.answer(invocation)
            }
        }
        banking = mock(BotBankingActionHandler::class.java)
        handler = mock(BotActionHandler::class.java) { invocation ->
            when (invocation.method.name) {
                "getWidgets" -> widgets
                "getInteractions" -> interactions
                "getBanking" -> this.banking
                "getExchange" -> exchange
                "getPotions" -> mock(BotPotionActionHandler::class.java) { false }
                "webWalkTo" -> {
                    walks.add(invocation.arguments.take(2))
                    walkWorks
                }

                else -> RETURNS_DEFAULTS.answer(invocation)
            }
        }
        exchange = BotExchangeActionHandler(alice, handler)
    }

    private fun player(name: String, inventory: List<Item> = emptyList(), bank: List<Item> = emptyList()): Bot {
        val bot = server.create(name, inventory, bank)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.combat.inCombat()).thenAnswer { bot.username == "alice" && inCombat }
        val overlays = AbstractOverlaySet(bot)
        `when`(bot.overlays).thenReturn(overlays)
        doNothing().`when`(bot).queue(any())
        return bot
    }

    /** The clerks that alice can see, and the tile beside one of them that is hers. */
    private fun clerks(present: Boolean) {
        val clerk = mock(Npc::class.java)
        `when`(clerk.id).thenReturn(ImportedNpcs.npc(2148))
        val seen = if (present) setOf(clerk) else emptySet()
        val locator = world.locator
        doReturn(seen).`when`(locator).findViewableNpcs(any(), any<Predicate<Npc>>())
        stands = listOf(alice.position)
        `when`(alice.walking.isEmpty).thenReturn(true)
    }

    /** "Exchange" on a clerk opens the screen, after whatever [walking] takes. */
    private fun desk(walking: () -> Unit = {}) {
        clerks(present = true)
        onInteract = {
            walking()
            ExchangeDesk.open(alice)
        }
    }

    /** Another account, which trades with alice. */
    private fun trade(type: OfferType, quantity: Int, price: Int) {
        val bob = server.online["bob"] ?: player("bob", listOf(Item(LOGS_NOTE, 100), Item(COINS, 100_000)))
        val session = server.service.open(bob)
        session.setUp(type)
        session.itemId = LOGS
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    private fun offers(): List<ExchangeOffer> = server.service.offersOf("alice")

    /** Runs [action], which changes where items and coins are and never how many there are. */
    private suspend fun <T> conserved(action: suspend () -> T): T {
        server.settle()
        val before = server.totals()
        val result = action()
        server.settle()
        assertEquals(before, server.totals())
        return result
    }

    private fun failed(reason: BotExchangeFailure, refusal: ExchangeRefusal? = null) =
        BotExchangeResult.Failed(reason, refusal)

    @Test
    fun buyingTypesTheItemTheQuantityAndThePrice() = withDesk {
        desk()
        val result = conserved { exchange.buy(LOGS, 40, 15) }

        val offer = (result as BotExchangeResult.Placed).offer
        assertEquals(listOf(OfferType.BUY, LOGS, 40, 15), listOf(offer.type, offer.itemId, offer.quantity, offer.price))
        assertEquals(10_000L - 600, server.held(alice.inventory, COINS))
        assertTrue(alice.overlays.getOverlay(ExchangeOffersInterface::class.java) == null)
    }

    @Test
    fun sellingOffersTheItemOfTheInventory() = withDesk {
        desk()
        val result = conserved { exchange.sell(LOGS, 30, 25) }

        assertEquals(30, (result as BotExchangeResult.Placed).offer.heldItems)
        assertEquals(20, server.held(alice.inventory, LOGS_NOTE))
    }

    @Test
    fun whatTheInventoryLacksIsFetchedAsNotes() = withDesk {
        desk()
        alice.inventory.clear()
        check(alice.bank.add(Item(LOGS, 80)))
        val bank = spy(alice.bank)
        `when`(alice.bank).thenReturn(bank)
        var open = false
        doAnswer { open }.`when`(bank).isOpen
        `when`(handler.banking.travelToBankOpen()).thenAnswer {
            open = true
            true
        }
        `when`(handler.banking.withdraw(Item(LOGS, 30))).thenAnswer {
            check(bank.remove(Item(LOGS, 30)))
            alice.inventory.add(Item(LOGS_NOTE, 30))
        }

        val result = conserved { exchange.sell(LOGS, 30, 25) }

        assertTrue(result is BotExchangeResult.Placed, "$result")
        verify(handler.banking).clickBankingMode(true)
    }

    @Test
    fun nothingIsFetchedWithoutRoomForAllOfIt() = withDesk {
        desk()
        alice.inventory.clear()
        val pickaxe = 1265
        repeat(20) { check(alice.inventory.add(Item(FILLER))) }
        check(alice.bank.add(Item(pickaxe, 10)))
        val bank = spy(alice.bank)
        `when`(alice.bank).thenReturn(bank)
        doReturn(true).`when`(bank).isOpen
        `when`(handler.banking.travelToBankOpen()).thenReturn(true)
        // Nothing can be deposited.
        `when`(handler.banking.depositInventory(setOf(pickaxe, COINS))).thenReturn(true)

        val result = exchange.sell(pickaxe, 10, 25)

        assertEquals(failed(BotExchangeFailure.REFUSED, ExchangeRefusal.INVENTORY_FULL), result)
        verify(handler.banking, never()).withdraw(Item(pickaxe, 10))
    }

    @Test
    fun aSaleFarBelowTheGuidePriceIsConfirmedTwice() = withDesk {
        desk()
        val result = conserved { exchange.sell(LOGS, 30, 1) }

        assertTrue(result is BotExchangeResult.Placed, "$result")
        assertTrue("detail.warning.yes" in clicked)
    }

    /** The disk fails just before the clicks on [button], for [times] of them. */
    private fun failingAt(button: String, times: Int) {
        var left = times
        // Another account with an offer, whose logging out is a change that the broken disk cannot take.
        player("zed", listOf(Item(COINS, 100)))
        val session = server.service.open(server.online.getValue("zed"))
        session.setUp(OfferType.BUY)
        session.itemId = LOGS
        session.quantity = 1
        session.price = 1
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
        beforeClick = { name ->
            if (name == button && left > 0) {
                left--
                server.disk.broken = true
                server.service.loggedOut("zed")
                server.service.loggedIn("zed")
                server.settle()
            }
        }
        afterClick = { name ->
            if (name == button && server.disk.broken) {
                server.disk.broken = false
                server.settle()
            }
        }
    }

    @Test
    fun anExchangeThatIsBusyOnceIsAskedAgain() = withDesk {
        desk()
        failingAt("detail.confirm.confirm", 1)

        val result = conserved { exchange.buy(LOGS, 40, 15) }

        assertTrue(result is BotExchangeResult.Placed, "$result")
        assertEquals(2, clicked.count { it == "detail.confirm.confirm" })
        assertEquals(1, offers().size)
    }

    @Test
    fun aLowPriceIsAskedAboutAgainAfterABusyExchange() = withDesk {
        desk()
        failingAt("detail.warning.yes", 1)

        val result = conserved { exchange.sell(LOGS, 30, 1) }

        assertTrue(result is BotExchangeResult.Placed, "$result")
        assertEquals(2, clicked.count { it == "detail.warning.yes" })
        assertEquals(1, offers().size)
    }

    @Test
    fun anExchangeThatStaysBusyIsGivenUpOn() = withDesk {
        desk()
        failingAt("detail.confirm.confirm", 100)

        val result = conserved { exchange.buy(LOGS, 40, 15) }

        assertEquals(failed(BotExchangeFailure.UNAVAILABLE), result)
        assertTrue(offers().isEmpty())
        assertTrue(alice.overlays.getOverlay(ExchangeOffersInterface::class.java) == null)
    }

    @Test
    fun anAttackBeforeConfirmLeavesNothing() = withDesk {
        desk()
        afterClick = { if (it == "detail.setup.price_type") inCombat = true }

        val result = conserved { exchange.sell(LOGS, 30, 25) }

        assertEquals(failed(BotExchangeFailure.INTERRUPTED), result)
        assertTrue(offers().isEmpty())
        assertEquals(50, server.held(alice.inventory, LOGS_NOTE))
    }

    /**
     * Runs [order] and cuts it off at its "Confirm", before it has the answer, as a pause or a logout does.
     */
    private suspend fun TestScope.cutOff(order: suspend () -> BotExchangeResult) {
        lateinit var job: Job
        val former = afterClick
        afterClick = {
            former(it)
            if (it == "detail.confirm.confirm") {
                frozen = true
                job.cancel()
            }
        }
        var answer: BotExchangeResult? = null
        job = launch(start = CoroutineStart.LAZY) { answer = order() }
        job.start()
        job.join()
        assertEquals(null, answer)
        afterClick = {}
        frozen = false
    }

    private fun placed(result: BotExchangeResult) = (result as BotExchangeResult.Placed).offer

    @Test
    fun anOrderThatWasCutOffAfterConfirmIsNotPlacedTwice() = withDesk {
        desk()
        conserved { cutOff { exchange.sell(LOGS, 20, 25) } }
        val offer = offers().single()

        assertEquals(offer, placed(conserved { exchange.sell(LOGS, 20, 25) }))
        assertEquals(1, offers().size)
        // It has had its answer, so the next one is a new order.
        assertTrue(placed(conserved { exchange.sell(LOGS, 20, 25) }).id != offer.id)
        assertEquals(2, offers().size)
    }

    @Test
    fun anOrderThatFinishedAndWasCollectedIsStillFound() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        cutOff { exchange.sell(LOGS, 20, 25) }
        val id = offers().single().id
        trade(OfferType.BUY, 20, 25)
        val session = server.service.open(alice)
        session.collectAll(toBank = true)
        session.close()
        server.settle()
        assertTrue(offers().isEmpty())

        assertEquals(id, placed(conserved { exchange.sell(LOGS, 20, 25) }).id)
        assertTrue(offers().isEmpty())
    }

    @Test
    fun anOfferThatWasCollectedAndIsNotOnTheDiskYetIsStillFound() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        cutOff { exchange.sell(LOGS, 20, 25) }
        val id = offers().single().id
        trade(OfferType.BUY, 20, 25)
        val session = server.service.open(alice)
        session.collectAll(toBank = true)
        session.close()
        assertTrue(offers().isEmpty())
        assertTrue(server.service.history("alice").none { it.offer.id == id })

        assertEquals(id, placed(exchange.sell(LOGS, 20, 25)).id)
        assertTrue(offers().isEmpty())
    }

    /** Writes alice to her save, and gives her the attributes that are read back from it. */
    private fun reload(change: (MutableMap<String, Any>) -> Unit = {}) {
        val data = server.snapshot("alice", alice)
        data.attributes = alice.attributes().save().also(change)
        server.saves.savePlayer(server.world, "alice", data)
        val attributes = AttributeMap()
        attributes.load(server.saves.loadPlayer(server.world, "alice")!!.attributes)
        `when`(alice.attributes()).thenReturn(attributes)
    }

    @Test
    fun aCutOffOrderIsFoundByABotThatWasLoadedFromItsSave() = withDesk {
        desk()
        cutOff { exchange.sell(LOGS, 20, 25) }
        val offer = offers().single()
        reload()

        assertEquals(offer, placed(conserved { exchange.sell(LOGS, 20, 25) }))
        assertEquals(1, offers().size)
    }

    @Test
    fun aSaveWithoutTheOrderHasANewOne() = withDesk {
        desk()
        cutOff { exchange.sell(LOGS, 20, 25) }
        val offer = offers().single()
        reload { save -> assertTrue(save.keys.removeIf { it.startsWith("bot_exchange_order@") }) }

        assertTrue(placed(conserved { exchange.sell(LOGS, 20, 25) }).id != offer.id)
        assertEquals(2, offers().size)
    }

    @Test
    fun aSavedOrderEndsAfterAnHour() = withDesk {
        desk()
        cutOff { exchange.sell(LOGS, 20, 25) }
        val offer = offers().single()

        server.now += 60 * 60_000L - 1
        assertEquals(offer, placed(exchange.sell(LOGS, 20, 25)))
        cutOff { exchange.sell(LOGS, 10, 25) }
        val second = offers().last()
        server.now += 60 * 60_000L

        assertTrue(placed(conserved { exchange.sell(LOGS, 10, 25) }).id != second.id)
        assertEquals(3, offers().size)
    }

    @Test
    fun anOldFinishedOfferDoesNotAnswerANewOrder() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 20, 25)
        trade(OfferType.BUY, 20, 25)
        val old = offers().single()
        assertEquals(OfferState.FINISHED, old.state)

        val new = placed(conserved { exchange.sell(LOGS, 20, 25) })

        assertTrue(new.id != old.id && new.state == OfferState.OPEN, "$new")
        // Also after a later order was cut off, the old one is not taken for it.
        conserved { cutOff { exchange.sell(LOGS, 10, 25) } }
        assertEquals(3, offers().size)
    }

    @Test
    fun anOrderThatWasNeverPlacedIsPlacedWhenItIsAskedAgain() = withDesk {
        desk()
        failingAt("detail.confirm.confirm", 1)
        cutOff { exchange.sell(LOGS, 20, 25) }
        assertTrue(offers().isEmpty())
        beforeClick = {}
        server.settle()

        assertEquals(OfferState.OPEN, placed(conserved { exchange.sell(LOGS, 20, 25) }).state)
        assertEquals(1, offers().size)
    }

    @Test
    fun anotherOrderAfterACutOffOneIsPlaced() = withDesk {
        desk()
        cutOff { exchange.sell(LOGS, 20, 25) }

        assertEquals(10, placed(conserved { exchange.sell(LOGS, 10, 25) }).quantity)
        assertEquals(2, offers().size)
    }

    @Test
    fun theSavedOrderComparesTheItemWithoutItsNote() = withDesk {
        desk()
        check(alice.inventory.add(Item(Items.WHIP)))
        cutOff { exchange.sell(LOGS, 1, 25) }
        val offer = offers().single()

        assertEquals(Items.WHIP, placed(exchange.sell(Items.WHIP, 1, 25)).itemId)
        cutOff { exchange.sell(LOGS, 1, 30) }
        val second = offers().last()
        assertEquals(second, placed(exchange.sell(LOGS_NOTE, 1, 30)))
        assertTrue(second.id != offer.id)
        assertEquals(3, offers().size)
    }

    @Test
    fun abortLeavesAnotherOfferThatTookTheSlot() = withDesk {
        desk()
        exchange.sell(LOGS, 20, 25)
        desk {
            val session = server.service.open(alice)
            session.abort(0)
            server.settle()
            session.collect(0, toBank = true)
            session.close()
            server.settle()
            trade(OfferType.SELL, 1, 90)
            val next = server.service.open(alice)
            next.setUp(OfferType.SELL, 0)
            next.itemId = LOGS
            next.quantity = 5
            next.price = 25
            assertTrue(next.confirm() is ExchangeResult.Placed)
            next.close()
            server.settle()
        }

        assertEquals(failed(BotExchangeFailure.NOTHING_TO_DO), exchange.abort(0))
        assertEquals(OfferState.OPEN, offers().single().state)
        assertEquals(5, offers().single().quantity)
    }

    @Test
    fun abortingEndsTheOfferOnce() = withDesk {
        desk()
        exchange.sell(LOGS, 30, 25)

        val result = conserved { exchange.abort(0) }
        val again = conserved { exchange.abort(0) }

        assertEquals(OfferState.ABORTED, (result as BotExchangeResult.Aborted).offer.state)
        assertEquals(result, again)
    }

    @Test
    fun anOfferThatFillsDuringTheWalkHasFinished() = withDesk {
        desk()
        exchange.sell(LOGS, 30, 25)
        desk { trade(OfferType.BUY, 30, 25) }
        player("bob", listOf(Item(COINS, 100_000)))

        val result = conserved { exchange.abort(0) }

        assertEquals(OfferState.FINISHED, (result as BotExchangeResult.Finished).offer.state)
        assertTrue("slot1.options.2" !in clicked)
    }

    @Test
    fun collectingAtTheDeskFillsTheBank() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 30, 25)
        trade(OfferType.BUY, 30, 25)

        val result = conserved { exchange.collect() }

        assertEquals(BotExchangeResult.Collected(mapOf(COINS to 750L)), result)
        assertTrue(offers().isEmpty())
    }

    private fun booth(): GameObject {
        val booth = mock(GameObject::class.java, RETURNS_DEEP_STUBS)
        `when`(booth.def().actions).thenReturn(ImmutableList.of("Use", "Use-quickly", "Collect"))
        return booth
    }

    @Test
    fun aBankVisitCollectsThroughTheBox() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 30, 25)
        trade(OfferType.BUY, 30, 25)
        val booth = booth()
        onInteract = {
            ExchangeDesk.collect(alice)
            true
        }

        val result = conserved { exchange.collectAtBank(booth) }

        assertEquals(BotExchangeResult.Collected(mapOf(COINS to 750L)), result)
        assertEquals(750, server.held(alice.bank, COINS))
        assertTrue(alice.overlays.getOverlay(CollectionBoxInterface::class.java) == null)
    }

    @Test
    fun aBoxThatDoesNotOpenIsLeftAloneForAWhile() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 30, 25)
        trade(OfferType.BUY, 30, 25)
        val booth = booth()
        interacted = 0
        onInteract = { false }

        val first = conserved { exchange.collectAtBank(booth) }
        val second = conserved { exchange.collectAtBank(booth) }

        assertEquals(failed(BotExchangeFailure.INTERRUPTED), first)
        assertEquals(failed(BotExchangeFailure.NOTHING_TO_DO), second)
        assertEquals(1, interacted)
    }

    @Test
    fun aFightThatStopsTheClickDoesNotStopCollecting() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 30, 25)
        trade(OfferType.BUY, 30, 25)
        val booth = booth()
        onInteract = {
            inCombat = true
            false
        }
        assertEquals(failed(BotExchangeFailure.INTERRUPTED), exchange.collectAtBank(booth))

        inCombat = false
        onInteract = {
            ExchangeDesk.collect(alice)
            true
        }
        assertEquals(BotExchangeResult.Collected(mapOf(COINS to 750L)), conserved { exchange.collectAtBank(booth) })
    }

    @Test
    fun aFullBankStopsCollectingForAWhile() = withDesk {
        desk()
        player("bob", listOf(Item(COINS, 100_000)))
        exchange.sell(LOGS, 30, 25)
        trade(OfferType.BUY, 30, 25)
        var id = 0
        while (alice.bank.computeRemainingSize() > 0) {
            id++
            if (id != COINS && ItemDefinition.ALL.get(id).isPresent) alice.bank.add(Item(id))
        }
        val booth = booth()
        interacted = 0
        onInteract = {
            ExchangeDesk.collect(alice)
            true
        }

        conserved { exchange.collectAtBank(booth) }

        assertEquals(failed(BotExchangeFailure.NOTHING_TO_DO), exchange.collectAtBank(booth))
        assertEquals(1, interacted)
    }

    @Test
    fun aBotThatSeesNoClerkWalksToTheDesksFirst() = withDesk {
        clerks(present = false)
        // Inside the walls of the Grand Exchange, and too far to see a clerk.
        `when`(alice.position).thenReturn(Position(3145, 3470))

        val result = exchange.open()

        assertEquals(failed(BotExchangeFailure.NO_PATH), result)
        assertEquals(listOf(listOf<Any?>(SubZone.GRAND_EXCHANGE, 3)), walks)
    }

    /** A bank that moves what a visit takes out and puts back. */
    private fun movingBank(): BotBankingActionHandler {
        var noted = false
        return mock(BotBankingActionHandler::class.java) { invocation ->
            when (invocation.method.name.substringBefore('$')) {
                "travelToBankOpen" -> bankWorks.also { if (it) alice.bank.open() }
                "clickBankingMode" -> {
                    noted = invocation.getArgument(0)
                    null
                }

                "withdraw" -> {
                    val item = invocation.getArgument<Item>(0)
                    val id = if (noted) ItemDefinition.ALL.retrieve(item.id).notedId.orElse(item.id) else item.id
                    check(alice.bank.remove(Item(item.id, item.amount)))
                    check(alice.inventory.add(Item(id, item.amount)))
                    afterWithdraw()
                    true
                }

                "depositAll" -> {
                    val id = invocation.getArgument<Int>(0)
                    val amount = alice.inventory.computeAmountForId(id)
                    check(alice.inventory.remove(Item(id, amount)))
                    check(alice.bank.add(Item(ItemDefinition.ALL.retrieve(id).unnotedId.orElse(id), amount)))
                    true
                }

                "depositInventory", "depositEquipment", "depositAllExcept" -> true

                else -> RETURNS_DEFAULTS.answer(invocation)
            }
        }
    }

    /** Alice with her goods in the bank, as a visit finds her. */
    private fun stocked() {
        alice.inventory.clear()
        check(alice.bank.add(Item(LOGS, 200)))
        check(alice.bank.add(Item(FEATHER, 1_000)))
        `when`(alice.actionHandler).thenReturn(handler)
        banking = movingBank()
        val economy = server.world.economy
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy.getPrice(anyInt())).thenReturn(20L)
        `when`(server.world.economy.getRealPrice(anyInt())).thenReturn(20.0)
        `when`(server.world.economy.peekPrice(anyInt())).thenReturn(20L)
        walkWorks = true
    }

    private val twoLots = listOf(Lot(LOGS, 100, 20, 20, 200), Lot(FEATHER, 500, 3, 3, 1_000))

    private suspend fun ExchangeVisitBotScript.play(resumed: Boolean = false) {
        init(resumed)
        run()
    }

    /** Runs a visit until [stop] is called, and ends it there as a pause or a stop does. */
    private suspend fun TestScope.cut(script: ExchangeVisitBotScript, prepare: (stop: () -> Unit) -> Unit) {
        lateinit var job: Job
        prepare {
            frozen = true
            job.cancel()
        }
        job = launch(start = CoroutineStart.LAZY) { script.play() }
        job.start()
        job.join()
        script.finish()
        frozen = false
        afterWithdraw = {}
        onInteract = { ExchangeDesk.open(alice) }
    }

    private fun inBank(id: Int) = alice.bank.computeAmountForId(id)

    /** What the inventory has of the goods, notes included. */
    private fun carriedGoods() = listOf(LOGS, LOGS_NOTE, FEATHER).sumOf { alice.inventory.computeAmountForId(it) }

    private fun assertGoods(logs: Int, feathers: Int) {
        assertEquals(0, carriedGoods(), "carried")
        assertEquals(logs, inBank(LOGS))
        assertEquals(feathers, inBank(FEATHER))
        assertTrue(BotExchangeGoods.ids(alice).isEmpty())
    }

    private fun logged(part: String) = verify(alice, atLeastOnce()).log(contains(part))

    /** Takes [count] slots with offers that alice places herself. */
    private fun occupy(count: Int) {
        if (alice.inventory.computeAmountForId(COINS) == 0) check(alice.inventory.add(Item(COINS, 1_000)))
        repeat(count) {
            val session = server.service.open(alice)
            session.setUp(OfferType.BUY)
            // Something that no visit sells, as an open purchase of an item holds its sale back.
            session.itemId = WHIP
            session.quantity = 1
            session.price = 1
            assertTrue(session.confirm() is ExchangeResult.Placed)
            session.close()
            server.settle()
        }
    }

    private fun sales() = offers().filter { it.type == OfferType.SELL }.associate { it.itemId to it.quantity }

    /** An offer for logs as a visit plans it, for a saved target of 1,000. */
    private fun wantsLogs(quantity: Int = 50, price: Int = 20): BotExchangeBuying.Bid {
        `when`(alice.preferences.explicitWantedItemTargets).thenReturn(mapOf(LOGS to 1_000))
        return BotExchangeBuying.Bid(LOGS, quantity, price, BotExchangeBuying.Want.SAVED, "item$LOGS", 1_000, 200, 20,
            null, null)
    }

    /** Alice with goods and 10,000 coins in the bank. */
    private fun funded() {
        stocked()
        check(alice.bank.add(Item(COINS, 10_000)))
    }

    private fun buyer(vararg bids: BotExchangeBuying.Bid, endings: List<BotExchangeBuying.Ending> = emptyList()) =
        ExchangeVisitBotScript(alice, emptyList(), buys = bids.toList(), endings = endings)

    private fun buys() = offers().filter { it.type == OfferType.BUY && it.itemId == LOGS }

    private fun coins() = alice.inventory.computeAmountForId(COINS) + alice.bank.computeAmountForId(COINS)

    @Test
    fun aVisitOffersToBuyAndSaysWhatForAndWhy() = withDesk {
        desk()
        funded()
        val bid = wantsLogs()

        conserved { buyer(bid).play() }

        assertEquals(50, buys().single().quantity)
        assertEquals(9_000, coins())
        logged("for a saved target (has 200, wants 1000). On the exchange, since no shop it can reach sells it.")
        logged("placed 1 of 1 offer(s): all done")
    }

    @Test
    fun aVisitOffersOnlyWhatTheBotCanStillPayAndNothingForAWantThatIsMet() = withDesk {
        desk()
        funded()
        val bid = wantsLogs(quantity = 100, price = 100)

        conserved { buyer(bid).play() }
        assertEquals(25, buys().single().quantity, "a quarter of 10,000 coins")

        check(alice.bank.add(Item(FEATHER, 1)))
        conserved { buyer(wantsLogs()).play() }
        assertEquals(1, buys().size, "it has an offer for this want")
    }

    @Test
    fun aRefusedBuyLeavesTheCoins() = withDesk {
        desk()
        funded()
        val bid = wantsLogs().copy(itemId = UNLISTED, key = "item$UNLISTED")
        `when`(alice.preferences.explicitWantedItemTargets).thenReturn(mapOf(UNLISTED to 100))

        conserved { buyer(bid).play() }

        assertTrue(offers().isEmpty())
        assertEquals(10_000, coins())
        logged("NOT_LISTED")
    }

    @Test
    fun aBuyWithoutAFreeSlotLeavesTheCoins() = withDesk {
        funded()
        var occupied = false
        desk {
            if (!occupied) occupy(8)
            occupied = true
        }
        val bid = wantsLogs()
        // What the eight offers on the way take.
        check(alice.inventory.add(Item(COINS, 8)))

        conserved { buyer(bid).play() }

        assertTrue(buys().isEmpty())
        assertEquals(10_000, coins())
        logged("NO_FREE_SLOT")
    }

    @Test
    fun aBuyThatIsStoppedBeforeConfirmIsPlacedOnceWhenTheVisitGoesOn() = withDesk {
        desk()
        funded()
        val script = buyer(wantsLogs())
        lateinit var job: Job
        afterClick = {
            if (it == "detail.setup.quantity_type") {
                afterClick = {}
                frozen = true
                job.cancel()
            }
        }
        job = launch(start = CoroutineStart.LAZY) { script.play() }
        job.start()
        job.join()
        frozen = false
        assertTrue(buys().isEmpty())
        assertEquals(10_000, coins())

        conserved { script.play(resumed = true) }

        assertEquals(1, buys().size)
        assertEquals(9_000, coins())
    }

    @Test
    fun aBuyThatIsStoppedAfterConfirmIsNotPlacedTwice() = withDesk {
        desk()
        funded()
        val script = buyer(wantsLogs())
        lateinit var job: Job
        afterClick = {
            if (it == "detail.confirm.confirm") {
                afterClick = {}
                frozen = true
                job.cancel()
            }
        }
        job = launch(start = CoroutineStart.LAZY) { script.play() }
        job.start()
        job.join()
        frozen = false
        assertEquals(1, buys().size)

        conserved { script.play(resumed = true) }

        assertEquals(1, buys().size)
        assertEquals(9_000, coins())
    }

    /** Bob offers to buy logs. */
    private fun order(quantity: Int, price: Int) {
        val bob = player("bob", inventory = listOf(Item(COINS, quantity * price)))
        val session = server.service.open(bob)
        session.setUp(OfferType.BUY)
        session.itemId = LOGS
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    /** The sale of [made] logs for a buy offer of bob, by a bot that owned [owned] of them before. */
    private fun orderSale(made: Int, owned: Int, ordered: Int = 12): NativeProductionSaleScript {
        desk()
        stocked()
        `when`(alice.preferences.isMerchant).thenReturn(true)
        alice.bank.clear()
        check(alice.bank.add(Item(LOGS, owned + made)))
        order(ordered, 30)
        return NativeProductionSaleScript.createForOutput(alice, java.util.UUID.randomUUID().toString(), LOGS, made, 10,
            System.currentTimeMillis() + 600_000L) as NativeProductionSaleScript
    }

    private fun abortOrder() {
        val session = server.service.open(checkNotNull(server.online["bob"]))
        assertTrue(session.abort(0) is ExchangeResult.Aborted)
        session.close()
        server.settle()
    }

    /** Runs the script, makes the visit that it queues, and returns that visit or `null`. */
    private suspend fun NativeProductionSaleScript.go(onTheWay: () -> Unit = {}): ExchangeVisitBotScript? {
        val stack = alice.scriptStack
        clearInvocations(stack)
        run()
        val visit = mockingDetails(stack).invocations.filter { it.method.name == "pushHead" }
            .map { it.arguments[0] }.filterIsInstance<ExchangeVisitBotScript>().singleOrNull() ?: return null
        onTheWay()
        visit.play()
        run()
        return visit
    }

    private fun sold() = coins() / 30

    @Test
    fun aSaleForAnOrderSellsNoMoreThanWasMade() = withDesk {
        val script = orderSale(made = 10, owned = 5)

        conserved { script.go() }

        assertEquals(10, sold())
        assertEquals(5, inBank(LOGS))
        assertEquals(0, script.snapshot().remaining)
        logged("Exchange order: sold 10 of 10 x Logs to it at 30 coins.")
    }

    @Test
    fun aSaleForAnOrderSellsWhatTheOrderTakes() = withDesk {
        val script = orderSale(made = 10, owned = 5, ordered = 4)

        conserved { script.go() }

        assertEquals(4, sold())
        assertEquals(11, inBank(LOGS))
        assertEquals(6, script.snapshot().remaining)
    }

    @Test
    fun aResumedSaleSellsNoMoreEither() = withDesk {
        val saved = JsonObject()
        orderSale(made = 10, owned = 5, ordered = 100).snapshot().save(saved)
        val data = NativeProductionSaleScript.SaleData().also { it.load(saved) }
        check(alice.bank.add(Item(LOGS, 40)))

        conserved { NativeProductionSaleScript(alice, data).go() }

        assertEquals(10, sold())
        assertEquals(45, inBank(LOGS))
    }

    @Test
    fun anOrderThatIsGoneIsGivenUp() = withDesk {
        val script = orderSale(made = 10, owned = 5)
        abortOrder()

        assertNull(script.go())

        assertEquals(15, inBank(LOGS))
        logged("Exchange order: gave up on 10 x Logs at 30 coins, the order is gone.")
    }

    @Test
    fun anOrderThatPaysLessIsGivenUp() = withDesk {
        val script = orderSale(made = 10, owned = 5)
        abortOrder()
        val carol = player("carol", inventory = listOf(Item(COINS, 60)))
        val session = server.service.open(carol)
        session.setUp(OfferType.BUY)
        session.itemId = LOGS
        session.quantity = 12
        session.price = 5
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()

        assertNull(script.go())

        assertEquals(0, sold())
        logged("it pays less now.")
    }

    @Test
    fun anOrderWithoutAFreeSlotIsGivenUp() = withDesk {
        val script = orderSale(made = 10, owned = 5)
        occupy(8)

        assertNull(script.go())

        assertEquals(15, inBank(LOGS))
        logged("no free slot.")
    }

    @Test
    fun anOrderThatIsGoneOnArrivalKeepsTheGoods() = withDesk {
        val script = orderSale(made = 10, owned = 5)

        conserved { script.go { abortOrder() } }

        assertEquals(0, sold())
        assertEquals(15, inBank(LOGS))
        logged("the order is gone.")
    }

    @Test
    fun anExchangeThatClosesOnTheWayKeepsTheGoods() = withDesk {
        val script = orderSale(made = 10, owned = 5)

        conserved { script.go { server.service.isEnabled = false } }

        assertEquals(0, sold())
        assertEquals(15, inBank(LOGS))
        assertTrue(BotExchangeGoods.ids(alice).isEmpty())
    }

    @Test
    fun aClosedExchangeHasNoVisitForASale() = withDesk {
        val script = orderSale(made = 10, owned = 5)
        server.service.isEnabled = false

        assertNull(script.go())
        assertEquals(15, inBank(LOGS))
    }

    /** The sale, as it is after the bot was logged out in the middle of it: the whole stack saved and loaded. */
    private fun relog(sale: NativeProductionSaleScript): NativeProductionSaleScript {
        val manager = BotScriptManager()
        manager.addScript<NativeProductionSaleScript.SaleData>(NativeProductionSaleScript::class) { bot, data ->
            NativeProductionSaleScript(bot, data)
        }
        val stack = BotScriptStack(alice, manager)
        stack.pushHead(sale)
        stack.pushHead(ExchangeVisitBotScript(alice, listOf(Lot(LOGS, 10, 30, 20, 10))))
        val saved = stack.save()
        val loaded = BotScriptStack(alice, manager)
        loaded.load(saved)
        return loaded.scripts.single() as NativeProductionSaleScript
    }

    /** Alice places a sale herself, as a visit does that is cut off before the script hears of it. */
    private fun placeSale(quantity: Int) {
        server.now = System.currentTimeMillis() + 1_000
        check(alice.inventory.add(Item(LOGS_NOTE, quantity)))
        check(alice.bank.remove(Item(LOGS, quantity)))
        val session = server.service.open(alice)
        session.setUp(OfferType.SELL)
        session.itemId = LOGS
        session.quantity = quantity
        session.price = 30
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    @Test
    fun aSaleThatWasNotToldIsSettledFromTheOffers() = withDesk {
        val script = orderSale(made = 10, owned = 5)
        placeSale(10)

        assertNull(script.go())

        assertEquals(0, script.snapshot().remaining)
        assertEquals(5, inBank(LOGS))
        logged("Exchange order: sold 10 of 10 x Logs")
    }

    @Test
    fun aSaleThatWasCutOffInTheMiddleIsNotOfferedAgainAfterARelog() = withDesk {
        val script = orderSale(made = 10, owned = 5, ordered = 100)
        placeSale(4)
        check(alice.bank.add(Item(LOGS, 40)))

        val loaded = relog(script)
        conserved { loaded.go() }

        // What the offers show as sold to the order is not offered again, however many the bot has got since.
        assertEquals(6, loaded.snapshot().remaining)
        assertEquals(51, inBank(LOGS))
        logged("Exchange order: sold 4 of 10 x Logs")
    }

    /*
     * The whole way of each kind of work for a buy offer, from the choice of the work to the sale. The scripts run
     * through their real lifecycle. Only what moves the bot and clicks for it is faked.
     */

    private val queued = java.util.ArrayDeque<Runnable>()

    /** Runs [check] with a game executor that runs the work of a script when the test asks for it. */
    private fun live(check: suspend TestScope.() -> Unit) = withDesk {
        `when`(gameService.gameExecutor).thenReturn(Executor { queued.addLast(it) })
        doAnswer { queued.addLast(it.getArgument<Runnable>(0)); null }
            .`when`(gameService).yield(any(Runnable::class.java))
        try {
            check()
        } finally {
            queued.clear()
            doNothing().`when`(gameService).yield(any(Runnable::class.java))
        }
    }

    private fun drain() {
        var executed = 0
        while (queued.isNotEmpty()) {
            assertTrue(executed++ < 50, "The script does not end.")
            queued.removeFirst().run()
        }
    }

    /** Alice at the desks, who works for offers, with [bank] and nothing else. */
    private fun worker(vararg bank: Item) {
        desk()
        stocked()
        `when`(alice.preferences.isMerchant).thenReturn(true)
        `when`(alice.health).thenReturn(99)
        val client = mock(BotClient::class.java, RETURNS_DEEP_STUBS)
        `when`(alice.client).thenReturn(client)
        `when`(alice.rights).thenReturn(PlayerRights.PLAYER)
        alice.bank.clear()
        bank.forEach { check(alice.bank.add(it)) }
    }

    /** Bob offers to buy [quantity] of an item. */
    private fun wants(id: Int, quantity: Int, price: Int) {
        val bob = player("bob", inventory = listOf(Item(COINS, quantity * price)))
        val session = server.service.open(bob)
        session.setUp(OfferType.BUY)
        session.itemId = id
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    /**
     * Starts a script as the game does, with [work] as its movement and clicks, and returns it once it has ended. `true`
     * of [work] ends it.
     */
    private suspend fun <T : BotScript> run(script: T, work: (T, Int) -> Boolean): T {
        val spied = spy(script)
        var pass = 0
        doReturn(false).`when`(spied).init(anyBoolean())
        doAnswer { work(spied, pass++) }.`when`(spied).run()
        `when`(alice.scriptStack.current()).thenReturn(spied)
        clearInvocations(alice.scriptStack)
        assertTrue(spied.start())
        drain()
        return spied
    }

    /** The sale that the work has queued. */
    private fun queuedSale(): NativeProductionSaleScript? = mockingDetails(alice.scriptStack).invocations
        .filter { it.method.name == "softPushHead" || it.method.name == "pushHead" }
        .map { it.arguments[0] }.filterIsInstance<NativeProductionSaleScript>().singleOrNull()

    private fun lines(start: String) = mockingDetails(alice).invocations.filter { it.method.name == "log" }
        .map { it.arguments[0].toString() }.filter { it.startsWith(start) }

    /** Makes the queued sale, and checks that the offer of bob is filled by it and that nothing is left open. */
    private suspend fun sellAndCheck(id: Int, quantity: Int, price: Int) {
        val coins = coins()
        val sale = checkNotNull(queuedSale()) { lines("") }
        `when`(alice.scriptStack.current()).thenReturn(sale)
        sale.go()
        sale.finish()
        server.settle()
        val bought = server.service.offersOf("bob").single()
        assertEquals(quantity, bought.filled, lines("Exchange order").toString())
        assertEquals(coins + quantity * price, coins())
        assertEquals(0L, NativeOutputDemand.promised(server.world, id, System.currentTimeMillis()))
        assertEquals(0L, NativeOutputDemand.deskPromised(server.world, id, System.currentTimeMillis()))
        assertEquals(1, lines("Exchange order: starting work").size, lines("Exchange order").toString())
        assertEquals(listOf("Exchange order: sold $quantity of $quantity x ${itemDef(id).name} to it at $price coins."),
            lines("Exchange order: sold") + lines("Exchange order: gave up"))
    }

    private fun fletching() {
        `when`(alice.skill(Skill.FLETCHING).staticLevel).thenReturn(1)
        `when`(alice.skill(Skill.FLETCHING).level).thenReturn(1)
    }

    private fun chooseShafts(): InventoryBotScript = checkNotNull(BotProductionPlanner.select(alice, Skill.FLETCHING,
        1, false, 30.minutes, merchantOutput = SHAFT, maximumCoinsLimit = 50_000))

    /** What fletching does with all logs that the plan is for. */
    private fun fletch(script: InventoryBotScript): Boolean {
        val plan = checkNotNull(script.productionPlan)
        val logs = plan.operations
        check(alice.bank.remove(Item(LOGS, logs)))
        check(alice.bank.add(Item(SHAFT, logs * 15)))
        plan.recordProduction(logs, logs * 15)
        return true
    }

    @Test
    fun productionWithOwnMaterialsGoesTheWholeWay() = live {
        worker(Item(KNIFE), Item(LOGS, 2))
        fletching()
        wants(SHAFT, 30, 30)

        run(chooseShafts()) { script, _ -> fletch(script) }

        sellAndCheck(SHAFT, 30, 30)
    }

    @Test
    fun productionForAnOfferGoesOnForABotWithMuchStockAndNoCoins() = live {
        worker(Item(KNIFE), Item(LOGS, 2), Item(LOBSTER, 100_000))
        fletching()
        wants(SHAFT, 30, 30)
        val capital = BotMerchantCapital.snapshot(alice)
        assertTrue(capital.stockHeavy && capital.cashRecovery)

        assertNull(NativeProductionOpportunities.merchantScript(alice, 30.minutes), "Not for hand buyers.")
        val script = checkNotNull(NativeProductionOpportunities.merchantScript(alice, 30.minutes, ordersOnly = true))
        run(script) { it, _ -> fletch(it) }

        sellAndCheck(SHAFT, 30, 30)
    }

    @Test
    fun productionWithMaterialsOfTheDesksGoesTheWholeWay() = live {
        worker(Item(KNIFE), Item(COINS, 10_000))
        fletching()
        wants(SHAFT, 30, 30)
        val carol = player("carol", inventory = listOf(Item(LOGS_NOTE, 2)))
        val session = server.service.open(carol)
        session.setUp(OfferType.SELL)
        session.itemId = LOGS
        session.quantity = 2
        session.price = 20
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()

        val script = chooseShafts()
        BotExchangePurchase(alice, handler).buy(LOGS, 2, 20, 1_000)
        assertEquals(2, inBank(LOGS))
        run(script) { it, _ -> fletch(it) }

        sellAndCheck(SHAFT, 30, 30)
    }

    /** The work for a buy offer that alice chooses at the start of one of her outings. */
    private fun chosenOrderWork(): BotScript = checkNotNull((1..60).firstNotNullOfOrNull { step ->
        `when`(server.world.currentTick).thenReturn(step.toLong())
        MerchantWork.orderScript(alice, System.currentTimeMillis() + step * 60_000L)
    }) { lines("") }

    private fun outingWorker(vararg bank: Item) {
        worker(*bank)
        `when`(alice.position).thenReturn(Position(3100, 3480))
        `when`(alice.state).thenReturn(EntityState.ACTIVE)
        `when`(alice.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
    }

    @Test
    fun pickingUpFromTheGroundGoesTheWholeWay() = live {
        outingWorker()
        wants(542, 5, 40)

        val script = chosenOrderWork()
        assertTrue(script is CollectGroundItemBotScript, script.javaClass.name)
        run(script) { _, _ -> alice.inventory.add(Item(542, 5)) }

        sellAndCheck(542, 5, 40)
    }

    @Test
    fun aBotThatWearsTheRobesSellsTheOnesThatItPicksUp() = live {
        outingWorker(Item(542))
        `when`(alice.preferences.gear).thenReturn(setOf(BotGearSet.MONK_ROBES))
        wants(542, 5, 40)

        val script = chosenOrderWork()
        run(script) { _, _ -> alice.inventory.add(Item(542, 5)) }

        sellAndCheck(542, 5, 40)
        assertEquals(1, alice.bank.computeAmountForId(542), "It keeps its own.")
    }

    @Test
    fun pickpocketingForSeedsGoesTheWholeWay() = live {
        outingWorker(Item(LOBSTER, 10))
        `when`(alice.skill(Skill.THIEVING).level).thenReturn(70)
        `when`(alice.skill(Skill.THIEVING).staticLevel).thenReturn(70)
        `when`(alice.preferences.canChooseActivity(BotActivity.PROFIT_SKILLS)).thenReturn(true)
        `when`(alice.preferences.activities).thenReturn(mapOf(BotActivity.PROFIT_SKILLS to 1.0))
        wants(5295, 1, 500)

        val script = chosenOrderWork()
        assertTrue(script is PickpocketBotScript, script.javaClass.name)
        run(script) { _, _ -> alice.inventory.add(Item(5295, 1)) }

        sellAndCheck(5295, 1, 500)
    }

    /** What one stage of a production plan does with all of its materials, which lie in the bank. */
    private fun produce(script: InventoryBotScript) {
        val plan = checkNotNull(script.productionPlan)
        val operations = plan.remainingOperations
        for ((id, amount) in plan.recipe.materials) check(alice.bank.remove(Item(id, amount * operations)))
        val (output, amount) = plan.recipe.products.entries.single()
        check(alice.bank.add(Item(output, amount * operations)))
        plan.recordProduction(operations, amount * operations)
    }

    /** Smiths, strings and enchants, one script after the other, as the game does. */
    @Test
    fun enchantingJewelleryThatIsNotOwnedGoesTheWholeWay() = live {
        // It has an amulet of its own, as a bot that has none keeps the first one.
        outingWorker(Item(GOLD_BAR), Item(SAPPHIRE), Item(BALL_OF_WOOL), Item(COSMIC_RUNE), Item(WATER_RUNE),
            Item(AMULET_MOULD), Item(AMULET_OF_MAGIC))
        for ((skill, level) in listOf(Skill.CRAFTING to 24, Skill.MAGIC to 7)) {
            `when`(alice.skill(skill).level).thenReturn(level)
            `when`(alice.skill(skill).staticLevel).thenReturn(level)
        }
        `when`(alice.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(alice.preferences.canChooseActivity(BotActivity.PROFIT_SKILLS)).thenReturn(true)
        `when`(alice.preferences.activities).thenReturn(mapOf(BotActivity.PROFIT_SKILLS to 1.0))
        // A plain sapphire amulet costs more than the enchanted one fetches.
        `when`(server.world.economy.getPrice(SAPPHIRE_AMULET)).thenReturn(1_000L)
        wants(AMULET_OF_MAGIC, 1, 900)

        var script = chosenOrderWork() as InventoryBotScript
        val stages = ArrayList<String>()
        while (true) {
            stages += checkNotNull(script.productionPlan).recipe.key.substringBefore(':')
            val last = !checkNotNull(script.productionPlan).hasNextStage()
            run(script) { spied, _ ->
                produce(spied)
                if (!last) InventoryBotScript::class.java.getDeclaredMethod("plannedGoalAvailable")
                    .apply { isAccessible = true }.invoke(spied)
                true
            }
            if (last) break
            script = mockingDetails(alice.scriptStack).invocations.filter { it.method.name == "softPushHead" }
                .map { it.arguments[0] }.filterIsInstance<InventoryBotScript>().single()
        }

        assertEquals(listOf("jewellery", "string-jewellery", "enchant"), stages)
        sellAndCheck(AMULET_OF_MAGIC, 1, 900)
    }

    private fun woodcutter() {
        worker(Item(BRONZE_AXE))
        `when`(alice.skill(Skill.WOODCUTTING).staticLevel).thenReturn(1)
        `when`(alice.skill(Skill.WOODCUTTING).level).thenReturn(1)
        `when`(alice.woodcutting.level).thenReturn(1)
        wants(LOGS, 5, 30)
    }

    private fun chooseLogs(): BotScript {
        val found = checkNotNull(WoodcuttingScriptFactory.profitCandidate(alice, 1, marketOnly = true,
            items = setOf(LOGS)))
        return found.start(ArrayList(), 20.minutes)
    }

    private fun chop(amount: Int): Boolean {
        check(alice.inventory.add(Item(LOGS, amount)))
        return true
    }

    @Test
    fun gatheringGoesTheWholeWay() = live {
        woodcutter()

        run(chooseLogs()) { _, _ -> chop(5) }

        sellAndCheck(LOGS, 5, 30)
    }

    @Test
    fun gatheringThatRunsOutOfTimeGoesTheWholeWay() = live {
        woodcutter()

        run(chooseLogs()) { script, pass ->
            if (pass == 0) {
                chop(5)
                val goal = checkNotNull(script.profitGathering)
                age(goal)
            }
            false
        }

        sellAndCheck(LOGS, 5, 30)
    }

    /** Lets the time of a trip run out: its deadline, and with it its commitment and its order. */
    private fun age(goal: ProfitGatheringGoal) {
        val deadline = goal.javaClass.getDeclaredField("deadline").apply { isAccessible = true }
        val passed = goal.deadline - System.currentTimeMillis() + 1
        deadline.setLong(goal, goal.deadline - passed)
        val records = BotExchangeOrders::class.java.getDeclaredField("records").apply { isAccessible = true }
            .get(BotExchangeOrders) as Attribute<String>
        val fields = alice.attributes()[records].split(':')
        alice.attributes()[records] = (fields.dropLast(1) + (fields.last().toLong() - passed)).joinToString(":")
        // The commitment of an order outlasts the trip by the time for the sale.
        assertTrue(NativeOutputDemand.track(alice, goal.identity, mapOf(LOGS to goal.maximumProduced.toLong()),
            System.currentTimeMillis() + 1))
    }

    @Test
    fun gatheringThatIsStoppedStillSellsWhatItGot() = live {
        woodcutter()

        run(chooseLogs()) { script, _ ->
            chop(5)
            script.stop()
            false
        }

        sellAndCheck(LOGS, 5, 30)
    }

    @Test
    fun gatheringThatIsStoppedByALogoutQueuesNoSale() = live {
        woodcutter()

        run(chooseLogs()) { script, _ ->
            chop(5)
            BotAim.logout(alice)
            script.stop()
            false
        }

        assertNull(queuedSale())
        assertEquals(1, lines("Exchange order: gave up").size, lines("Exchange order").toString())
    }

    @Test
    fun gatheringThatResumesIsNotStoppedByItsSave() = live {
        woodcutter()

        val script = run(chooseLogs()) { it, _ ->
            chop(5)
            it.pause()
            false
        }

        assertNull(queuedSale())
        assertEquals(NativeOutputDemand.Order(LOGS, 5, 30), BotExchangeOrders.work(alice, LOGS))
        assertTrue(script.isPaused())
    }

    @Test
    fun gatheringThatIsResumedAfterASaveGoesTheWholeWay() = live {
        woodcutter()
        val script = chooseLogs() as CutTreeBotScript
        assertTrue(checkNotNull(script.profitGathering).canContinue(alice))
        val manager = BotScriptManager()
        manager.addScript<CutTreeBotScript.Companion.CutTreeData>(CutTreeBotScript::class) { bot, data ->
            CutTreeBotScript(bot, data)
        }
        val stack = BotScriptStack(alice, manager)
        stack.pushHead(script)
        val saved = stack.save()
        script.profitGathering?.release()
        val loaded = BotScriptStack(alice, manager).also { it.load(saved) }.scripts.single() as CutTreeBotScript

        run(loaded) { _, _ -> chop(5) }

        sellAndCheck(LOGS, 5, 30)
    }

    /** A shop that sells an item, and a bot that is at it. */
    private fun shopping(item: Int = LOGS): Shop {
        worker(Item(COINS, 100_000))
        val price = ItemPriceData(LOGS, 25.0, 25.0, 1L, 1L)
        val prices = mock(Map::class.java) as Map<Int, ItemPriceData>
        `when`(prices[anyInt()]).thenReturn(price)
        `when`(server.world.economy.prices).thenReturn(prices)
        check(alice.inventory.add(Item(COINS, 1_000)))
        val shop = mock(Shop::class.java, RETURNS_DEEP_STUBS)
        `when`(shop.name).thenReturn("Logs")
        `when`(shop.computeBuyValue(anyInt(), anyInt())).thenAnswer { OptionalInt.of(10 * it.getArgument<Int>(1)) }
        `when`(shop.items.computeIndexForId(item)).thenReturn(0)
        `when`(shop.items[0]!!.isDynamic).thenReturn(false)
        `when`(shop.originalStock(0)).thenReturn(10)
        `when`(shop.items.computeAmountForIndex(0)).thenReturn(10)
        val shops = mock(ShopManager::class.java)
        `when`(shops.catalogueSources(item)).thenAnswer { setOf(shop) }
        `when`(shops.lookup("Logs")).thenReturn(Optional.of(shop))
        `when`(server.world.shops).thenReturn(shops)
        val visits = mock(BotShopActionHandler::class.java) { call ->
            when (call.method.name) {
                "shopDistance" -> 10
                "travelToShop" -> mock(ShopInterface::class.java)
                "buyQuoted" -> {
                    val quantity = call.getArgument<Int>(2)
                    check(alice.inventory.remove(Item(COINS, call.getArgument<Int>(3))))
                    check(alice.inventory.add(Item(item, quantity)))
                    BotExchangeKeep.bought(alice, item)
                    true
                }

                else -> RETURNS_DEFAULTS.answer(call)
            }
        }
        doReturn(visits).`when`(handler).shop
        return shop
    }

    private suspend fun shopResale(merchant: Boolean) {
        shopping()
        `when`(alice.preferences.isMerchant).thenReturn(merchant)
        `when`(alice.preferences.likesActivity(BotActivity.MERCHANTING)).thenReturn(true)
        wants(LOGS, 5, 30)
        val deal = checkNotNull(NativeShopOpportunities.preview(alice, listOf(LOGS), System.currentTimeMillis(),
            catalogue = false))
        val script = NativeShopProfitScript(alice, checkNotNull(NativeShopOpportunities.admit(alice, deal)))
        `when`(alice.scriptStack.current()).thenReturn(script)
        clearInvocations(alice.scriptStack)
        assertTrue(script.start())
        drain()

        sellAndCheck(LOGS, deal.quantity, 30)
    }

    @Test
    fun shopResaleOfAMerchantGoesTheWholeWay() = live { shopResale(merchant = true) }

    @Test
    fun shopResaleOfAnotherBotGoesTheWholeWay() = live { shopResale(merchant = false) }

    @Test
    fun generalStoreSurplusGoesTheWholeWay() = live {
        val shop = shopping()
        check(alice.inventory.add(Item(COINS, 99_000)))
        `when`(alice.preferences.isMerchant).thenReturn(false)
        `when`(alice.preferences.likesActivity(BotActivity.MERCHANTING)).thenReturn(true)
        val stock = Item(LOGS, 10)
        `when`(shop.items.iterator()).thenAnswer { mutableListOf(stock).iterator() }
        wants(LOGS, 5, 30)
        val constructor = GeneralStoreShoppingScript::class.java.declaredConstructors
            .single { it.parameterCount == 3 }.apply { isAccessible = true }
        val script = constructor.newInstance(alice, shop, 2) as GeneralStoreShoppingScript
        `when`(alice.scriptStack.current()).thenReturn(script)
        clearInvocations(alice.scriptStack)
        assertTrue(script.start())
        drain()

        sellAndCheck(LOGS, checkNotNull(queuedSale()).snapshot().remaining, 30)
    }

    /** A general store script of a bot that looks for stock of [item], of which five are wanted. */
    private fun storeVisit(item: Int, merchant: Boolean): GeneralStoreShoppingScript {
        val shop = shopping(item)
        check(alice.inventory.add(Item(COINS, 99_000)))
        `when`(alice.preferences.isMerchant).thenReturn(merchant)
        `when`(alice.preferences.likesActivity(BotActivity.MERCHANTING)).thenReturn(true)
        val stock = Item(item, 10)
        `when`(shop.items.iterator()).thenAnswer { mutableListOf(stock).iterator() }
        wants(item, 5, 30)
        val constructor = GeneralStoreShoppingScript::class.java.declaredConstructors
            .single { it.parameterCount == 3 }.apply { isAccessible = true }
        return constructor.newInstance(alice, shop, 2) as GeneralStoreShoppingScript
    }

    private fun visitStore(script: GeneralStoreShoppingScript) {
        `when`(alice.scriptStack.current()).thenReturn(script)
        clearInvocations(alice.scriptStack)
        assertTrue(script.start())
        drain()
    }

    private suspend fun storeGoodsAreSold(item: Int, merchant: Boolean) {
        visitStore(storeVisit(item, merchant))

        sellAndCheck(item, checkNotNull(queuedSale()) { lines("") }.snapshot().remaining, 30)
    }

    @Test
    fun vialsOfAGeneralStoreAreSoldByABotThatKeepsVials() = live { storeGoodsAreSold(VIAL, merchant = false) }

    @Test
    fun vialsOfAGeneralStoreAreSoldByAMerchant() = live { storeGoodsAreSold(VIAL, merchant = true) }

    @Test
    fun vialsOfAShopAreSoldAndThoseOwnedBeforeStay() = live {
        shopping(VIAL)
        check(alice.bank.add(Item(VIAL, 3)))
        wants(VIAL, 5, 30)
        val deal = checkNotNull(NativeShopOpportunities.preview(alice, listOf(VIAL), System.currentTimeMillis(),
            catalogue = false))
        val script = NativeShopProfitScript(alice, checkNotNull(NativeShopOpportunities.admit(alice, deal)))

        `when`(alice.scriptStack.current()).thenReturn(script)
        clearInvocations(alice.scriptStack)
        assertTrue(script.start())
        drain()
        sellAndCheck(VIAL, deal.quantity, 30)

        assertEquals(3, inBank(VIAL))
    }

    @Test
    fun aStoreSellsNothingToABotThatCouldNotSellIt() = live {
        val script = storeVisit(VIAL, merchant = false)
        // A bot with an offer of its own to buy vials offers none to others.
        val session = server.service.open(alice)
        session.setUp(OfferType.BUY)
        session.itemId = VIAL
        session.quantity = 10
        session.price = 10
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
        val before = coins()

        visitStore(script)

        assertNull(queuedSale())
        assertEquals(before, coins(), lines("").toString())
    }

    @Test
    fun goodsThatDidNotGetToTheirOfferAreNotBoughtAgain() = live {
        visitStore(storeVisit(VIAL, merchant = false))
        val sale = checkNotNull(queuedSale())
        // The desks are not reached in time.
        sale.finish()
        assertEquals(1, lines("Exchange order: gave up").size)
        alice.inventory.filterNotNull().filter { it.id == VIAL }.forEach { check(alice.inventory.remove(it)) }
        val before = coins()

        visitStore(GeneralStoreShoppingScript::class.java.declaredConstructors
            .single { it.parameterCount == 3 }.apply { isAccessible = true }
            .newInstance(alice, server.world.shops.lookup("Logs").get(), 2) as GeneralStoreShoppingScript)

        assertEquals(before, coins(), lines("").toString())
    }

    /** A made up source is not found by its key, so a hunt of an earlier test would keep its camp. */
    private fun freeHuntingGrounds() {
        val leases = EquipmentDropJobs::class.java.getDeclaredField("leases").apply { isAccessible = true }
        (leases.get(EquipmentDropJobs) as MutableMap<*, *>).clear()
    }

    @Test
    fun aHuntGoesTheWholeWay() = live {
        freeHuntingGrounds()
        worker()
        val source = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795), setOf("Ice Queen"), 1.0, 0,
            null, 1, 10, 1)
        val deadline = System.currentTimeMillis() + 600_000L
        val plan = EquipmentDropPlan(source.key, LOGS, false, 0, deadline, 0, mapOf(LOBSTER to 1),
            mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
        // One item is enough for a hunt when it is worth the work.
        wants(LOGS, 1, 150)
        assertTrue(EquipmentDropJobs.acquire(alice, plan, source))
        val script = NpcDropGatheringScript(alice, LOGS, 1, 10.minutes, mutableListOf(), ImmutableSetMultimap.of(),
            sellOnCompletion = true, equipmentPlan = plan)

        run(script) { _, _ -> chop(1) }

        sellAndCheck(LOGS, 1, 150)
    }

    @Test
    fun aHuntThatEndsAtItsGoalGoesTheWholeWay() = live {
        freeHuntingGrounds()
        worker()
        val source = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795), setOf("Ice Queen"), 1.0, 0,
            null, 1, 10, 1)
        val deadline = System.currentTimeMillis() + 600_000L
        val plan = EquipmentDropPlan(source.key, LOGS, false, 0, deadline, 0, mapOf(LOBSTER to 1),
            mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
        wants(LOGS, 5, 150)
        assertTrue(EquipmentDropJobs.acquire(alice, plan, source))
        val script = NpcDropGatheringScript(alice, LOGS, 5, 10.minutes, mutableListOf(), ImmutableSetMultimap.of(),
            sellOnCompletion = true, equipmentPlan = plan)
        val beforeZoneWork = NpcDropGatheringScript::class.java
            .getDeclaredMethod("beforeZoneWork", Continuation::class.java).apply { isAccessible = true }

        run(script) { it, _ ->
            // What was taken to the bank is out of the hands, so the goal is met and the hunt ends itself.
            check(alice.bank.add(Item(LOGS, 5)))
            runBlocking {
                suspendCoroutineUninterceptedOrReturn<Any?> { continuation -> beforeZoneWork.invoke(it, continuation) }
            }
            false
        }

        sellAndCheck(LOGS, 5, 150)
    }

    /** The outfit, supplies and levels of a bot that can fight at a camp and do the Barrows. */
    private fun fighter(vararg spare: Item) {
        outingWorker(Item(4587), Item(1163), Item(1127), Item(1079), Item(4131), Item(952), Item(2434, 4),
            Item(385, 100), Item(954), Item(COINS, 100_000),
            *spare)
        `when`(alice.preferences.isSkiller).thenReturn(false)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_PRAYER, SKILL_RANGED,
            SKILL_MAGIC)) {
            val level = if (id == SKILL_RANGED || id == SKILL_MAGIC) 1 else 80
            val skill = alice.skill(id)
            `when`(skill.level).thenReturn(level)
            `when`(skill.staticLevel).thenReturn(level)
            `when`(alice.skills.getSkill(id)).thenReturn(skill)
        }
        doReturn(EnumSet.noneOf(SubZone::class.java)).`when`(alice).subZones
        `when`(alice.combatLevel).thenReturn(100)
        `when`(alice.healthPercent).thenReturn(100)
    }

    /** Puts hand made sources in place of the reviewed ones, and their monsters into the world. */
    private fun camps(vararg sources: EquipmentDropSources.Source): () -> Unit {
        freeHuntingGrounds()
        val entries = EquipmentDropSources::class.java.getDeclaredField("entries").apply { isAccessible = true }
        val before = entries.get(EquipmentDropSources)
        entries.set(EquipmentDropSources, sources.toList())
        for (name in listOf("spawns", "loot", "crowds")) {
            val kept = CampChoice::class.java.getDeclaredField(name).apply { isAccessible = true }
            (kept.get(CampChoice) as MutableMap<*, *>).clear()
        }
        val npcs = sources.map { source ->
            val id = source.npcIds.single()
            if (NpcCombatDefinition.ALL.get(id).isEmpty) {
                val entry = AreaFiles.read(Path.of("data/game/def/npcs/npc_combat.jsonc")).map { it.asJsonObject }
                    .first { it["id"].asInt == id }
                NpcCombatDefinition.ALL.storeDefinition(NpcCombatDefinitionFileParser().convert(entry))
            }
            mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
                `when`(it.id).thenReturn(id)
                `when`(it.position).thenReturn(source.zone.inside)
                `when`(it.basePosition).thenReturn(source.zone.inside)
                `when`(it.def().name).thenReturn(source.names.single())
            }
        }
        `when`(server.world.npcs.iterator()).thenAnswer { npcs.toMutableList().iterator() }
        return { entries.set(EquipmentDropSources, before) }
    }

    private fun campOf(item: Int, zone: SubZone, chance: Double = 0.5) =
        EquipmentDropSources.Source(item, zone, setOf(110), setOf("Fire giant"), chance, 40, null, 10, 111, 11)

    @Test
    fun aHuntForAnOfferGoesTheWholeWayFromTheChoice() = live {
        fighter()
        val back = camps(campOf(LOGS, SubZone.WATERFALL_FIRE_GIANTS_WEST))
        try {
            wants(LOGS, 1, 20_000)
            `when`(server.world.economy.peekPrice(LOGS)).thenReturn(30_000L)
            val source = EquipmentDropSources.all().single()
            val loadout = checkNotNull(EquipmentDropJobs.loadout(alice, source)) {
                "loadout ${source.zone.entryBlocker(alice)} ${CombatCoordinator.combatReadiness(alice, BotGearPurpose.MELEE)} " +
                "${CampRules.suppliesOwned(alice, source.zone)} ${SlayerKit.loadout(alice, BotGearPurpose.MELEE, null, nativeRules = true)} " +
                CampRules.missingTravelTools(alice, source.zone, want = true) + alice.itemTracker.contains(4587)
            }
            val trip = checkNotNull(HuntValue.trip(alice, source, loadout, 20_000, 20, 20)) { "trip" }
            assertTrue(trip.bites < 20 && trip.coins > 5_000, trip.toString())
            val script = chosenOrderWork()
            assertTrue(script is NpcDropGatheringScript, script.javaClass.name)
            val plan = checkNotNull((script as NpcDropGatheringScript).equipmentPlan)
            assertEquals(EquipmentDropPlan.MAX_KILLS, plan.maxKills, "It goes on for more than one trip.")
            assertEquals(20, plan.supplies.values.single(), "Food for the trips, as far as it is likely to eat.")

            // It picks up the other drops that bring something, and leaves what nothing takes.
            val carries = NpcDropGatheringScript::class.java
                .getDeclaredMethod("worthCarrying", GroundItem::class.java).apply { isAccessible = true }
            fun ground(id: Int, amount: Int) = mock(GroundItem::class.java, RETURNS_DEEP_STUBS).also {
                `when`(it.id).thenReturn(id)
                `when`(it.amount).thenReturn(amount)
            }
            assertEquals(true, carries.invoke(script, ground(COINS, 100)))
            assertEquals(false, carries.invoke(script, ground(COINS, 5)))

            // It goes on while it is hurt and has food to eat, and not without.
            val food = plan.supplies.keys.single()
            `when`(alice.healthPercent).thenReturn(29)
            alice.inventory.add(Item(food))
            assertTrue(EquipmentDropJobs.valid(alice, plan))
            alice.inventory.remove(Item(food))
            assertFalse(EquipmentDropJobs.valid(alice, plan))
            `when`(alice.healthPercent).thenReturn(100)

            // A monster that attacks it on the way does not end a hunt of several trips.
            val crawler = mock(Npc::class.java, RETURNS_DEEP_STUBS).also { `when`(it.id).thenReturn(1600) }
            `when`(alice.combat.lastCombatWith).thenReturn(crawler)
            inCombat = true
            assertTrue(EquipmentDropJobs.valid(alice, plan))
            inCombat = false

            run(script) { _, _ -> chop(1) }

            sellAndCheck(LOGS, 1, 20_000)
        } finally {
            back()
        }
    }

    @Test
    fun aBotWithoutBootsHuntsThemForAnOfferAndSellsThem() = live {
        fighter()
        val back = camps(campOf(4121, SubZone.WATERFALL_FIRE_GIANTS_WEST))
        try {
            // The bot has no boots that are better, but it does not ask to wear these.
            alice.bank.remove(Item(4131))
            wants(4121, 1, 20_000)
            `when`(server.world.economy.peekPrice(4121)).thenReturn(30_000L)
            val script = chosenOrderWork()

            run(script) { _, _ -> alice.inventory.add(Item(4121)) }

            sellAndCheck(4121, 1, 20_000)
        } finally {
            back()
        }
    }

    @Test
    fun aCampTakesAsManyHuntersAsItsMonstersFeed() = live {
        freeHuntingGrounds()
        worker()
        wants(LOGS, 5, 150)
        val carol = player("carol")
        `when`(carol.preferences.isMerchant).thenReturn(true)
        fun hunter(bot: Bot, source: EquipmentDropSources.Source): Boolean {
            val plan = EquipmentDropPlan(source.key, LOGS, false, 0, System.currentTimeMillis() + 500_000L, 0,
                mapOf(LOBSTER to 1), mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
            return EquipmentDropJobs.acquire(bot, plan, source)
        }
        fun camp(spawns: Int) = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795),
            setOf("Ice Queen"), 1.0, 0, null, spawns, 10, 1)

        assertTrue(hunter(alice, camp(2)))
        assertFalse(hunter(carol, camp(2)), "Two monsters feed one hunter.")
        assertTrue(hunter(carol, camp(4)))
        freeHuntingGrounds()
    }

    @Test
    fun aPartyOfBotsDoesNotCallAHunterAway() = live {
        freeHuntingGrounds()
        worker()
        wants(LOGS, 1, 150)
        val source = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795), setOf("Ice Queen"), 1.0, 0,
            null, 1, 10, 1)
        val plan = EquipmentDropPlan(source.key, LOGS, false, 0, System.currentTimeMillis() + 500_000L, 0,
            mapOf(LOBSTER to 1), mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
        val session = mock(BossOutings.Session::class.java, RETURNS_DEEP_STUBS)
        `when`(session.group).thenReturn(null)
        assertFalse(BossCalls.staysOnHunt(alice, session))
        assertTrue(EquipmentDropJobs.acquire(alice, plan, source))
        val script = NpcDropGatheringScript(alice, LOGS, 1, 10.minutes, mutableListOf(), ImmutableSetMultimap.of(),
            equipmentPlan = plan)
        EquipmentDropJobs.attach(alice, script)
        assertTrue(BossCalls.staysOnHunt(alice, session))
        EquipmentDropJobs.release(alice, plan)
        assertFalse(BossCalls.staysOnHunt(alice, session))
    }

    @Test
    fun aHunterGoesOnWhileAnyOfTheOffersIsLeftForIt() = live {
        fighter()
        val source = campOf(LOGS, SubZone.WATERFALL_FIRE_GIANTS_WEST)
        val back = camps(source)
        try {
            wants(LOGS, 1, 20_000)
            val carl = player("carl", inventory = listOf(Item(COINS, 19_000)))
            server.service.open(carl).also {
                it.setUp(OfferType.BUY)
                it.itemId = LOGS
                it.quantity = 1
                it.price = 19_000
                assertTrue(it.confirm() is ExchangeResult.Placed)
                it.close()
            }
            server.settle()
            `when`(server.world.economy.peekPrice(LOGS)).thenReturn(30_000L)
            val plan = checkNotNull((chosenOrderWork() as NpcDropGatheringScript).equipmentPlan)
            assertEquals(19_000, plan.minimumBid)
            // Another hunter takes the share of one offer.
            NativeOutputDemand.mark(player("dora"), "other", LOGS, 1L, plan.deadline)
            NativeOutputDemand.track(player("dora"), "other", mapOf(LOGS to 1L), plan.deadline,
                mapOf(LOGS to 1L))
            assertTrue(EquipmentDropJobs.valid(alice, plan))
        } finally {
            back()
        }
    }

    @Test
    fun aHuntThatIsStoppedWithItsItemStillSellsIt() = live {
        freeHuntingGrounds()
        worker()
        val source = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795), setOf("Ice Queen"), 1.0, 0,
            null, 1, 10, 1)
        val plan = EquipmentDropPlan(source.key, LOGS, false, 0, System.currentTimeMillis() + 600_000L, 0,
            mapOf(LOBSTER to 1), mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
        wants(LOGS, 1, 150)
        assertTrue(EquipmentDropJobs.acquire(alice, plan, source))
        val script = NpcDropGatheringScript(alice, LOGS, 1, 10.minutes, mutableListOf(), ImmutableSetMultimap.of(),
            sellOnCompletion = true, equipmentPlan = plan)

        // The next fight is refused once the item is there, which stops the hunt.
        run(script) { it, _ ->
            chop(1)
            it.prepareCombat()
            false
        }

        sellAndCheck(LOGS, 1, 150)
    }

    @Test
    fun ofTwoHuntsTheOneThatBringsMoreIsTheRateOfTheLook() = live {
        fighter()
        val back = camps(campOf(LOGS, SubZone.WATERFALL_FIRE_GIANTS_WEST, chance = 0.001),
            campOf(FEATHER, SubZone.WATERFALL_FIRE_GIANTS_EAST, chance = 0.5))
        try {
            wants(LOGS, 1, 20_000)
            wants(FEATHER, 1, 20_000)
            `when`(server.world.economy.peekPrice(LOGS)).thenReturn(30_000L)
            `when`(server.world.economy.peekPrice(FEATHER)).thenReturn(30_000L)
            val both = checkNotNull(EquipmentDropJobs.customerRate(alice))
            assertTrue(both > 2.0, both.toString())
        } finally {
            back()
        }
    }

    @Test
    fun aHunterLeavesTheFoodThatItsMonstersDrop() = live {
        fighter()
        val back = camps(campOf(LOGS, SubZone.WATERFALL_FIRE_GIANTS_WEST))
        try {
            val wine = 1993
            wants(LOGS, 1, 20_000)
            wants(wine, 5, 150)
            `when`(alice.actionHandler).thenReturn(mock(BotActionHandler::class.java, RETURNS_DEEP_STUBS))
            `when`(server.world.economy.peekPrice(LOGS)).thenReturn(30_000L)
            `when`(server.world.economy.peekPrice(wine)).thenReturn(150L)
            val script = chosenOrderWork() as NpcDropGatheringScript
            assertFalse(wine in checkNotNull(script.equipmentPlan).supplies)
            val drop = mock(GroundItem::class.java, RETURNS_DEEP_STUBS).also {
                `when`(it.id).thenReturn(wine)
                `when`(it.amount).thenReturn(1)
                `when`(it.view.isGlobal).thenReturn(false)
                `when`(it.view.iterator()).thenAnswer { mutableListOf(alice).iterator() }
            }
            fun ask(type: Class<*>, name: String, vararg parameter: Class<*>) =
                type.getDeclaredMethod(name, *parameter).apply { isAccessible = true }
            val eligible = ask(NpcCombatScript::class.java, "eligibleCombatLoot", GroundItem::class.java)
            val allowed = ask(NpcDropGatheringScript::class.java, "combatActivityAllowed")

            // The looting after a kill takes what is eligible.
            if (eligible.invoke(script, drop) == true) alice.inventory.add(Item(wine))

            assertFalse(wine in alice.inventory.filterNotNull().map { it.id }, "The food stays on the ground.")
            assertFalse(script.allowsLoot(drop), "No reflex takes it either.")
            assertEquals(true, allowed.invoke(script), "The hunt goes on.")
        } finally {
            back()
        }
    }

    @Test
    fun aRareDropDoesNotPayForAHunt() = live {
        fighter()
        val back = camps(campOf(LOGS, SubZone.WATERFALL_FIRE_GIANTS_WEST, chance = 0.001))
        val additions = DropTableHandler::class.java.getDeclaredField("npcAdditions").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val kept = additions.get(DropTableHandler) as Multimap<Int, DropTable>
        val before = ArrayList(kept.get(110))
        try {
            // Food counts for nothing, also while an offer takes it, as a hunt leaves it.
            wants(1993, 50, 150)
            `when`(server.world.economy.peekPrice(1993)).thenReturn(150L)
            DropTableHandler.addToNpc(110, SimpleDropTable(listOf(DropTableItem(1993, 1..1, 1.0))))
            DropTableHandler.addToNpc(110, SimpleDropTable(listOf(DropTableItem(COINS, 100..100, 1.0))))
            DropTableHandler.addToNpc(110, SimpleDropTable(listOf(DropTableItem(COINS, 100_000..100_000, 0.001))))
            val source = EquipmentDropSources.all().single()
            val loadout = checkNotNull(EquipmentDropJobs.loadout(alice, source))
            val trip = checkNotNull(HuntValue.trip(alice, source, loadout, 0L, 20, 20))
            val certain = KillValue.likely(110, trip.expected).getValue(COINS)

            assertTrue(KillValue.amounts(110).getValue(COINS) >= certain + 100.0, "The rare coins are a drop.")
            assertEquals(certain * trip.expected, trip.coins, 1e-6)
        } finally {
            kept.replaceValues(110, before)
            DropTableHandler.multipliers = DropTableHandler.multipliers
            back()
        }
    }

    @Test
    fun aDropThatNothingTakesCountsForNothing() = live {
        fighter()
        wants(LOGS, 5, 150)
        `when`(server.world.economy.peekPrice(FEATHER)).thenReturn(500L)
        assertEquals(1L, HuntValue.price(alice, COINS))
        assertEquals(20L, HuntValue.unit(alice, LOGS, HuntValue.bids(alice)), "No more than the guide price.")
        // Without the Magic level there is no alchemy, and no shop pays 500 for a feather.
        assertTrue(HuntValue.price(alice, FEATHER) < 500L)
    }

    @Test
    fun anOfferPaysForNoMoreDropsThanItWants() = live {
        fighter()
        wants(LOGS, 3, 150)
        `when`(server.world.economy.peekPrice(LOGS)).thenReturn(150L)
        val bids = HuntValue.bids(alice)
        assertEquals(3L, bids.getValue(LOGS).free)
        val drops = HuntValue.drops(alice, LOGS, 40.0, bids)
        assertEquals(listOf(3.0, 37.0), drops.map { it.units })
        assertEquals(150L, drops.first().price)
        assertEquals(HuntValue.price(alice, LOGS), drops.last().price)
        assertTrue(drops.last().price < 150L)
    }

    @Test
    fun aStopOfAScriptThatDoesNotRunReleasesWhatItHolds() = live {
        fighter()
        wants(4708, 1, 20_000)
        `when`(server.world.economy.peekPrice(4708)).thenReturn(20_000L)
        val visit = BarrowsBotScript.visit(alice)
        assertEquals(1L, NativeOutputDemand.deskPromised(server.world, 4708, System.currentTimeMillis()))
        visit.stop()
        assertEquals(0L, NativeOutputDemand.deskPromised(server.world, 4708, System.currentTimeMillis()))

        freeHuntingGrounds()
        wants(LOGS, 1, 150)
        val source = EquipmentDropSources.Source(LOGS, SubZone.ICE_QUEEN_LAIR, setOf(795), setOf("Ice Queen"), 1.0, 0,
            null, 1, 10, 1)
        val plan = EquipmentDropPlan(source.key, LOGS, false, 0, System.currentTimeMillis() + 500_000L, 0,
            mapOf(LOBSTER to 1), mapOf(LOBSTER to 0L), 0, lastOwned = mapOf(LOBSTER to 0), minimumBid = 10)
        assertTrue(EquipmentDropJobs.acquire(alice, plan, source))
        val hunt = NpcDropGatheringScript(alice, LOGS, 1, 10.minutes, mutableListOf(), ImmutableSetMultimap.of(),
            equipmentPlan = plan)
        assertEquals(1, EquipmentDropJobs.hunters(source))
        hunt.stop()
        assertEquals(0, EquipmentDropJobs.hunters(source))
        assertEquals(0L, NativeOutputDemand.deskPromised(server.world, LOGS, System.currentTimeMillis()))
    }

    @Test
    fun aBarrowsPieceGoesTheWholeWayFromTheChoice() = live {
        fighter()
        wants(4708, 1, 20_000)
        `when`(server.world.economy.peekPrice(4708)).thenReturn(20_000L)
        val script = checkNotNull(BarrowsBotScript.select(alice) { true }) { lines("") }
        assertNotNull(script.basket, lines("").toString())

        run(script) { _, _ -> alice.inventory.add(Item(4708)) }

        sellAndCheck(4708, 1, 20_000)
    }

    @Test
    fun aBarrowsVisitGoesMoreOftenWhileAPieceIsWanted() = live {
        fighter()
        val chances = ArrayList<Double>()
        val roll = { chance: Double -> chances.add(chance); false }
        BarrowsBotScript.select(alice, roll)
        wants(4708, 1, 20_000)
        `when`(server.world.currentTick).thenReturn(1L)
        `when`(server.world.economy.peekPrice(4708)).thenReturn(20_000L)
        BarrowsBotScript.select(alice, roll)
        assertTrue(BarrowsBotScript.eligible(alice), "ready ${BarrowsBotScript.plan(alice)} " +
            ActionSafety.NON_COMBAT.allows(alice))
        assertEquals(listOf(0.20, 0.60), chances)
        // A bot that likes to wear the piece and has none keeps what it finds.
        wants(4745, 1, 20_000)
        `when`(server.world.economy.peekPrice(4745)).thenReturn(20_000L)
        `when`(server.world.currentTick).thenReturn(2L)
        assertEquals(listOf(4708), BarrowsOrders.wanted(alice))
    }

    @Test
    fun aBarrowsPieceThatIsTakenOnIsNotAPullForAnotherBot() = live {
        fighter()
        wants(4708, 1, 20_000)
        `when`(server.world.economy.peekPrice(4708)).thenReturn(20_000L)
        assertEquals(listOf(4708), BarrowsOrders.wanted(alice))
        val script = BarrowsBotScript.visit(alice)
        assertNotNull(script.basket)
        assertEquals(1L, NativeOutputDemand.deskPromised(server.world, 4708, System.currentTimeMillis()))
        assertEquals(emptyList<Int>(), BarrowsOrders.wanted(alice))
        script.basket!!.sell(alice, staying = false)
        assertEquals(0L, NativeOutputDemand.deskPromised(server.world, 4708, System.currentTimeMillis()))
    }

    @Test
    fun runeCraftGoesTheWholeWay() = live {
        worker(Item(FIRE_TALISMAN), Item(PURE_ESSENCE, 20), Item(COINS, 10_000))
        // A merchant does not craft fire runes, so this bot works for offers because it is short of coins.
        `when`(alice.preferences.isMerchant).thenReturn(false)
        BotExchangeOrders.noteCoins(alice, true)
        `when`(alice.runecrafting.level).thenReturn(20)
        `when`(alice.runecrafting.staticLevel).thenReturn(20)
        `when`(alice.skill(Skill.RUNECRAFTING).level).thenReturn(20)
        `when`(alice.skill(Skill.RUNECRAFTING).staticLevel).thenReturn(20)
        wants(FIRE_RUNE, 20, 30)
        val script = checkNotNull(BotProductionPlanner.fundedRune(alice, 20, 10.minutes, CraftableRune.FIRE))

        run(script) { it, _ ->
            val plan = checkNotNull(it.productionPlan)
            check(alice.bank.remove(Item(PURE_ESSENCE, plan.operations)))
            check(alice.bank.add(Item(FIRE_RUNE, plan.operations)))
            plan.recordProduction(plan.operations, plan.operations)
            true
        }

        sellAndCheck(FIRE_RUNE, 20, 30)
    }

    /** A bot on a trading spot of the square who asks by hand for one of an item at 40 coins. */
    private fun handBuyer(id: Int): TradeBotScript {
        val market = BotMarketplace.VARROCK
        val buyer = player("hand")
        `when`(buyer.position).thenReturn(market.arrival)
        `when`(buyer.preferences.getWantedItem(id)).thenReturn(WantedItemDefinition(id, 1_000, 1, -1, -1,
            WantedItemDefinition.WantedItemPriority.HIGH, ImmutableSet.of()))
        check(buyer.inventory.add(Item(COINS, 1_000)))
        val script = InventoryProductionFixtures.active(TradeBotScript(buyer, BotTradePurpose.BUY, market,
            purchaseTarget = Item(id, 5), purchasePrice = 40,
            purchaseDeadline = System.currentTimeMillis() + 600_000L, asking = true))
        `when`(buyer.scriptStack.current()).thenReturn(script)
        fun set(name: String, value: Any) =
            TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)
        set("prepared", true)
        set("carriedOffer", mapOf(COINS to 1_000))
        set("expected", listOf(BotTradeItem(Item(id, 5), 40, BotTradePurpose.BUY, buyer)))
        assertNotNull(market.reserveTradingSpot(script))
        return script
    }

    @Test
    fun surplusThatIsSoldToHandBuyersGoesToTheDeskWhenItPaysMore() = live {
        worker(Item(LOGS, 5))
        val buyer = handBuyer(LOGS)
        try {
            wants(LOGS, 5, 90)
            // As after another visit, so that the sale does not go to the desks by its own way.
            BotExchangeSelling.visiting(alice)
            val sell = GoldAcquisitionCoordinator::class.java.declaredMethods
                .single { it.name == "sellSurplus" }.apply { isAccessible = true }

            val found = sell.invoke(GoldAcquisitionCoordinator, alice, emptySet<Int>(),
                System.currentTimeMillis() + 600_000L) as Pair<*, *>?
            val sale = checkNotNull(found).second as NativeProductionSaleScript
            sale.go()

            assertEquals(5, server.service.offersOf("bob").single().filled)
            assertEquals(450, coins())
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(buyer)
        }
    }

    @Test
    fun aBycatchThatSomebodyOffersToBuyGoesToTheDesks() = live {
        worker(Item(SWORDFISH, 5))
        wants(SWORDFISH, 5, 30)
        val fishing = FishBotScript(alice, Tool.HARPOON, 10.minutes, mutableListOf())
        FishBotScript::class.java.getDeclaredField("bycatchLanded").apply { isAccessible = true }.setInt(fishing, 5)
        val goal = mock(ProfitGatheringGoal::class.java)
        `when`(goal.itemId).thenReturn(TUNA)

        val sale = checkNotNull(fishing.fundedHarpoonBycatch(goal)) as NativeProductionSaleScript
        sale.go()

        assertEquals(5, server.service.offersOf("bob").single().filled)
        assertEquals(150, coins())
    }

    @Test
    fun whatABotBoughtForItselfBeforeStaysWhenItResellsFromAShop() = live {
        shopping()
        `when`(alice.preferences.isMerchant).thenReturn(false)
        `when`(alice.preferences.likesActivity(BotActivity.MERCHANTING)).thenReturn(true)
        check(alice.bank.add(Item(LOGS, 3)))
        BotExchangeKeep.bought(alice, LOGS)
        wants(LOGS, 5, 30)
        val deal = checkNotNull(NativeShopOpportunities.preview(alice, listOf(LOGS), System.currentTimeMillis(),
            catalogue = false))
        val script = NativeShopProfitScript(alice, checkNotNull(NativeShopOpportunities.admit(alice, deal)))
        `when`(alice.scriptStack.current()).thenReturn(script)
        clearInvocations(alice.scriptStack)
        assertTrue(script.start())
        drain()

        sellAndCheck(LOGS, deal.quantity, 30)

        assertEquals(3, inBank(LOGS))
        assertTrue(LOGS in BotExchangeKeep.recentlyBought(alice))
    }

    /** A sale of logs that a visit placed, and the step that is due for it an hour or so later. */
    private suspend fun dueSale(): BotExchangeBuying.Ending {
        desk()
        stocked()
        ExchangeVisitBotScript(alice, listOf(Lot(LOGS, 100, 22, 20, 200))).play()
        server.now += 76 * 60_000L
        return BotExchangeSelling.endings(alice).single()
    }

    private fun mover(ending: BotExchangeBuying.Ending) =
        ExchangeVisitBotScript(alice, listOf(checkNotNull(ending.sale)), endings = listOf(ending))

    @Test
    fun aVisitEndsASaleAndOffersAllOfItAgainAtTheNextPrice() = withDesk {
        val ending = dueSale()
        assertEquals(21, ending.sale?.price)

        conserved { mover(ending).play() }

        val offer = offers().single()
        assertEquals(listOf(LOGS, 200, 21), listOf(offer.itemId, offer.quantity, offer.price))
        assertEquals(0, inBank(LOGS))
        logged("moves its offer to sell Logs from 22 to 21 coins, since nobody has bought any for")
        logged("placed 1 of 1 offer(s): all done")
    }

    @Test
    fun afterAMoveThatWasPlacedTheNextOfferBeginsAtThePriceThatItMovedTo() = withDesk {
        val ending = dueSale()
        // A bot with coins is in no hurry.
        check(alice.bank.add(Item(COINS, 10_000)))

        mover(ending).play()

        assertEquals(21, BotExchangeSelling.askingPrice(alice, LOGS))
    }

    @Test
    fun aSaleThatSoldOutBeforeItsStepIsRememberedAtWhatItTradedAt() = withDesk {
        val ending = dueSale()
        // A bot with coins is in no hurry.
        check(alice.bank.add(Item(COINS, 10_000)))
        val buyer = server.create("zed", listOf(Item(COINS, 10_000)))
        val session = server.service.open(buyer)
        session.setUp(OfferType.BUY)
        session.itemId = LOGS
        session.quantity = 100
        session.price = 30
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()

        conserved { mover(ending).play() }

        assertEquals(22, BotExchangeSelling.askingPrice(alice, LOGS))
    }

    @Test
    fun aVisitThatGivesUpASaleLeavesTheItemAloneAndRemembersItsPrice() = withDesk {
        val ending = dueSale()
        BotExchangePricing.remember(alice, OfferType.SELL, LOGS, 17)

        conserved {
            ExchangeVisitBotScript(alice, emptyList(), endings = listOf(ending.copy(givesUp = true, sale = null)))
                .play()
        }

        assertTrue(offers().isEmpty())
        assertTrue(LOGS in BotExchangeBuying.unsold(alice))
        assertEquals(17, BotExchangePricing.rememberedPrice(alice, OfferType.SELL, LOGS, 20))
    }

    @Test
    fun aPriceIsKeptWhenTheBotCanNotPayForTheOfferThoughItStillWantsIt() = withDesk {
        desk()
        funded()
        val bid = wantsLogs()
        BotExchangePricing.remember(alice, OfferType.BUY, LOGS, 23)

        conserved { buyer(bid.copy(price = 1_000_000)).play() }

        assertTrue(buys().isEmpty())
        assertEquals(23, BotExchangePricing.rememberedPrice(alice, OfferType.BUY, LOGS, 20))
    }

    @Test
    fun aVisitThatGivesUpABuyOfferLeavesTheItemAloneAndRemembersItsPrice() = withDesk {
        desk()
        funded()
        buyer(wantsLogs()).play()
        BotExchangePricing.remember(alice, OfferType.BUY, LOGS, 23)
        val ending = BotExchangeBuying.Ending(buys().single().id, LOGS, "nobody has sold it any", true)

        conserved { buyer(endings = listOf(ending)).play() }

        assertTrue(offers().isEmpty())
        assertTrue(BotExchangeBuying.gaveUp(alice, LOGS))
        assertEquals(23, BotExchangePricing.rememberedPrice(alice, OfferType.BUY, LOGS, 20))
    }

    @Test
    fun aMoveThatIsCutOffBetweenTheEndAndTheNewOfferLosesNothing() = withDesk {
        val ending = dueSale()
        val script = mover(ending)

        conserved {
            cut(script) { stop -> afterWithdraw = stop }
            assertTrue(sales().isEmpty(), "ended, and not offered again yet")
            script.play(resumed = true)
        }

        assertEquals(mapOf(LOGS to 200), sales())
        assertEquals(21, offers().single().price)
    }

    @Test
    fun aMoveThatIsGivenUpHalfWayKeepsItsPriceForTheNextVisit() = withDesk {
        val ending = dueSale()

        conserved { cut(mover(ending)) { stop -> afterWithdraw = stop } }

        assertTrue(sales().isEmpty())
        assertEquals(21, BotExchangeSelling.askingPrice(alice, LOGS))
    }

    @Test
    fun aBuyOfferIsEndedAndPlacedAgainAtItsNextPrice() = withDesk {
        desk()
        funded()
        val bid = wantsLogs()
        buyer(bid).play()
        val ending = BotExchangeBuying.Ending(buys().single().id, LOGS, "nobody has sold it any", false,
            bid = bid.copy(price = 21))

        conserved { ExchangeVisitBotScript(alice, emptyList(), buys = listOf(ending.bid!!),
            endings = listOf(ending)).play() }

        assertEquals(listOf(50, 21), buys().single().let { listOf(it.quantity, it.price) })
        assertEquals(10_000 - 1_050, coins())
        logged("moves its offer to buy Logs from 20 to 21 coins")
    }

    @Test
    fun aBuyThatARestartCutOffIsSettledBeforeAnythingNewAndEndedWhenItsWantIsGone() = withDesk {
        desk()
        funded()
        val bid = wantsLogs()
        BotExchangeBuying.remember(alice, bid)
        cutOff { exchange.buy(LOGS, bid.quantity, bid.price) }
        reload()

        assertEquals(offers().single(), exchange.settleSavedOrder())
        assertEquals(null, exchange.settleSavedOrder())
        check(alice.bank.add(Item(LOGS, 1_000)))
        val ending = BotExchangeBuying.endings(alice, false).single()

        conserved { buyer(endings = listOf(ending)).play() }

        assertTrue(offers().isEmpty(), "ended, and its coins collected")
        assertEquals(10_000, coins())
        logged("ended its offer to buy Logs, since it has 1200 of the 1000 it wanted")
        logged("all done")
    }

    @Test
    fun whatWasBoughtIsCollectedKeptOffSaleAndNotOfferedForAgain() = withDesk {
        desk()
        stocked()
        alice.bank.clear()
        check(alice.bank.add(Item(COINS, 3_000)))
        conserved { buyer(wantsLogs()).play() }
        trade(OfferType.SELL, 50, 20)
        assertEquals(37, buys().single().readyItems)

        conserved { buyer().play() }

        assertEquals(37, inBank(LOGS))
        assertTrue(offers().isEmpty())
        assertTrue(LOGS in BotExchangeKeep.recentlyBought(alice))
    }

    @Test
    fun aVisitPlacesAllItsLots() = withDesk {
        desk()
        stocked()

        ExchangeVisitBotScript(alice, twoLots).play()

        assertEquals(mapOf(LOGS to 100, FEATHER to 500), sales())
        assertGoods(logs = 100, feathers = 500)
        logged("placed 2 of 2 offer(s): all done")
    }

    @Test
    fun aRefusedLotGoesBackAndItsReasonIsKept() = withDesk {
        desk()
        stocked()

        ExchangeVisitBotScript(alice, listOf(twoLots[0].copy(price = 0), twoLots[1])).play()

        assertEquals(mapOf(FEATHER to 500), sales())
        assertGoods(logs = 200, feathers = 500)
        logged("Logs was refused, PRICE")
    }

    @Test
    fun aVisitWithoutAFreeSlotPutsItsGoodsBack() = withDesk {
        stocked()
        var occupied = false
        desk {
            if (!occupied) occupy(8)
            occupied = true
        }

        ExchangeVisitBotScript(alice, twoLots).play()

        assertTrue(sales().isEmpty())
        assertGoods(logs = 200, feathers = 1_000)
        logged("NO_FREE_SLOT")
    }

    @Test
    fun aVisitWithoutAPathTakesNothingOut() = withDesk {
        desk()
        stocked()
        walkWorks = false

        ExchangeVisitBotScript(alice, twoLots).play()

        assertGoods(logs = 200, feathers = 1_000)
        logged("no path to the desks")
    }

    @Test
    fun aVisitThatFindsNoClerkPutsItsGoodsBack() = withDesk {
        stocked()
        clerks(present = false)

        ExchangeVisitBotScript(alice, twoLots).play()

        assertTrue(sales().isEmpty())
        assertGoods(logs = 200, feathers = 1_000)
        logged("NO_PATH")
    }

    @Test
    fun aVisitToAnExchangeThatClosedOnTheWayPutsItsGoodsBack() = withDesk {
        desk()
        stocked()
        afterWithdraw = { server.service.isEnabled = false }

        ExchangeVisitBotScript(alice, twoLots).play()

        assertTrue(sales().isEmpty())
        assertGoods(logs = 200, feathers = 1_000)
        logged("CLOSED")
    }

    @Test
    fun aStoppedVisitLeavesGoodsThatTheBotBanksBeforeAnythingElse() = withDesk {
        stocked()
        val script = ExchangeVisitBotScript(alice, twoLots)
        conserved { cut(script) { stop -> desk { stop() } } }
        assertEquals(600, carriedGoods())
        val reflex = ExchangeReturnReflexScript(alice)
        assertTrue(reflex.shouldReact())

        conserved { ExchangeReturnBotScript(alice).run() }

        assertGoods(logs = 200, feathers = 1_000)
        assertFalse(reflex.shouldReact())
    }

    @Test
    fun aVisitThatIsPausedGoesOnAndPlacesEachLotOnce() = withDesk {
        stocked()
        val script = ExchangeVisitBotScript(alice, twoLots)
        cut(script) { stop -> desk { stop() } }

        script.play(resumed = true)

        assertEquals(mapOf(LOGS to 100, FEATHER to 500), sales())
        assertEquals(2, offers().size)
        assertGoods(logs = 100, feathers = 500)
    }

    @Test
    fun aLotThatWasTakenOutIsNotLostWhenASlotGoesDuringAPause() = withDesk {
        desk()
        stocked()
        val script = ExchangeVisitBotScript(alice, twoLots)
        var withdrawn = 0
        cut(script) { stop -> afterWithdraw = { if (++withdrawn == 2) stop() } }
        assertEquals(600, carriedGoods())
        occupy(7)

        script.play(resumed = true)

        assertEquals(mapOf(LOGS to 100), sales())
        assertGoods(logs = 100, feathers = 1_000)
    }

    @Test
    fun goodsOfAVisitThatARestartEndedGoBackFromTheSave() = withDesk {
        stocked()
        cut(ExchangeVisitBotScript(alice, twoLots)) { stop -> desk { stop() } }
        reload()

        assertTrue(ExchangeReturnReflexScript(alice).shouldReact())
        conserved { ExchangeReturnBotScript(alice).run() }

        assertGoods(logs = 200, feathers = 1_000)
    }

    @Test
    fun goodsThatReachNoBankAreRememberedForLater() = withDesk {
        stocked()
        clerks(present = false)
        afterWithdraw = { bankWorks = false }

        ExchangeVisitBotScript(alice, twoLots).play()

        assertEquals(600, carriedGoods())
        assertFalse(BotExchangeGoods.ids(alice).isEmpty())
        logged("still in the inventory")
    }

    @Test
    fun theReflexWaitsLongerAfterEachFailureAndThenGivesTheGoodsUp() = withDesk {
        stocked()
        cut(ExchangeVisitBotScript(alice, twoLots)) { stop -> desk { stop() } }
        bankWorks = false
        val stack = mock(BotScriptStack::class.java)
        `when`(alice.scriptStack).thenReturn(stack)
        var now = 0L
        val reflex = ExchangeReturnReflexScript(alice) { now }
        fun minutes(count: Int) = count * 60_000L

        // Each try fails. The next one is due after 5 minutes, and then after 15.
        for ((attempt, wait) in listOf(5, 15).withIndex()) {
            assertTrue(reflex.shouldReact(), "try $attempt")
            reflex.run()
            ExchangeReturnBotScript(alice).run()
            now += minutes(wait) - 1
            assertFalse(reflex.shouldReact(), "before $wait minutes")
            now += 1
        }
        assertTrue(reflex.shouldReact())
        reflex.run()
        ExchangeReturnBotScript(alice).run()

        verify(stack, times(3)).pushHead(any(ExchangeReturnBotScript::class.java))
        now += minutes(24 * 60)
        assertFalse(reflex.shouldReact())
        assertTrue(BotExchangeGoods.ids(alice).isEmpty())
        assertEquals(0, BotExchangeGoods.failures(alice))
        assertEquals(600, carriedGoods())
    }

    @Test
    fun aBotGetsTheReflexThatBringsTheGoodsBack() {
        val context = mock(LunaContext::class.java, RETURNS_DEEP_STUBS)
        val bot = Bot.Builder(context).setUsername("reflexes")
            .setPersonality(mock(BotPersonality::class.java)).setPreferences(mock(BotPreference::class.java))
            .setSpawnPosition(Position(3200, 3200)).build()
        // A login puts the bot on the map before it becomes active.
        io.luna.game.model.Entity::class.java.getDeclaredField("position").apply { isAccessible = true }
            .set(bot, Position(3200, 3200))
        val onActive = Bot::class.java.getDeclaredMethod("onActive").apply { isAccessible = true }

        onActive.invoke(bot)

        val field = bot.reflex.javaClass.getDeclaredField("reflexes").apply { isAccessible = true }
        assertEquals(1, (field.get(bot.reflex) as List<*>).count { it is ExchangeReturnReflexScript })
    }

    @Test
    fun aSaleThatWasCutOffAndHasFinishedIsNotOfferedAgainInTheNextVisit() = withDesk {
        desk()
        stocked()
        check(alice.inventory.add(Item(LOGS_NOTE, 20)))
        player("bob", listOf(Item(COINS, 100_000)))
        cutOff { exchange.sell(LOGS, 20, 20) }
        trade(OfferType.BUY, 20, 20)
        val session = server.service.open(alice)
        session.collectAll(toBank = true)
        session.close()
        server.settle()
        fun planned(now: Long) = BotExchangeSelling.plan(alice, now, { 1.0 }, { 0.0 }).sales.map { it.itemId }

        assertEquals(listOf(FEATHER), planned(1_000L))
        // It has had its answer, so it says nothing about later lots.
        assertEquals(setOf(FEATHER, LOGS), planned(2_000L).toSet())
    }
}
