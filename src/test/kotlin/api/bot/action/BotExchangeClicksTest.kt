package api.bot.action

import api.bot.script.InventoryProductionFixtures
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

        /** Something that does not stack, to take up slots. */
        private const val FILLER = 1205


        private val BUTTONS = listOf("history", "repeat", "collect_options.1", "collect_options.2") +
            (1..8).flatMap { listOf("slot$it.buy", "slot$it.sell", "slot$it.options.1", "slot$it.options.2") } +
            listOf("detail.setup.quantity_type", "detail.setup.price_type", "detail.confirm.confirm",
                "detail.warning.yes")

        @JvmStatic
        @BeforeAll
        fun items() {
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
                removeWindows()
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
        val banking = mock(BotBankingActionHandler::class.java)
        handler = mock(BotActionHandler::class.java) { invocation ->
            when (invocation.method.name) {
                "getWidgets" -> widgets
                "getInteractions" -> interactions
                "getBanking" -> banking
                "webWalkTo" -> {
                    walks.add(invocation.arguments.take(2))
                    false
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
}
