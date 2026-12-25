package api.bot.action

import api.bot.script.InventoryProductionFixtures
import api.bot.action.trading.BotExchangeBuying
import api.bot.action.trading.BotExchangeKeep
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
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.spy
import org.mockito.Mockito.verify
import org.mockito.Mockito.RETURNS_DEFAULTS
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
        assertEquals(50, buys().single().quantity, "half of 10,000 coins")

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
    fun afterAMoveThatWasPlacedTheNextOfferBeginsAtAFirstPriceAgain() = withDesk {
        val ending = dueSale()
        // A bot with coins is in no hurry, so its first price is the same before and after.
        check(alice.bank.add(Item(COINS, 10_000)))
        val first = BotExchangeSelling.askingPrice(alice, LOGS)

        mover(ending).play()

        assertNull(BotExchangePricing.rememberedPercent(alice, OfferType.SELL, LOGS))
        assertEquals(first, BotExchangeSelling.askingPrice(alice, LOGS))
    }

    @Test
    fun aSaleThatSoldOutBeforeItsStepLeavesNoPriceToRemember() = withDesk {
        val ending = dueSale()
        // A bot with coins is in no hurry, so its first price is the same before and after.
        check(alice.bank.add(Item(COINS, 10_000)))
        val first = BotExchangeSelling.askingPrice(alice, LOGS)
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

        assertNull(BotExchangePricing.rememberedPercent(alice, OfferType.SELL, LOGS))
        assertEquals(first, BotExchangeSelling.askingPrice(alice, LOGS))
    }

    @Test
    fun aVisitThatGivesUpASaleLeavesTheItemAloneAndForgetsItsPrice() = withDesk {
        val ending = dueSale()
        BotExchangePricing.remember(alice, OfferType.SELL, LOGS, 17, 20)

        conserved {
            ExchangeVisitBotScript(alice, emptyList(), endings = listOf(ending.copy(givesUp = true, sale = null)))
                .play()
        }

        assertTrue(offers().isEmpty())
        assertTrue(LOGS in BotExchangeBuying.unsold(alice))
        assertNull(BotExchangePricing.rememberedPercent(alice, OfferType.SELL, LOGS))
    }

    @Test
    fun aVisitThatGivesUpABuyOfferLeavesTheItemAloneAndForgetsItsPrice() = withDesk {
        desk()
        funded()
        buyer(wantsLogs()).play()
        BotExchangePricing.remember(alice, OfferType.BUY, LOGS, 23, 20)
        val ending = BotExchangeBuying.Ending(buys().single().id, LOGS, "nobody has sold it any", true)

        conserved { buyer(endings = listOf(ending)).play() }

        assertTrue(offers().isEmpty())
        assertTrue(BotExchangeBuying.gaveUp(alice, LOGS))
        assertNull(BotExchangePricing.rememberedPercent(alice, OfferType.BUY, LOGS))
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
        assertEquals(50, buys().single().readyItems)

        conserved { buyer().play() }

        assertEquals(50, inBank(LOGS))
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
