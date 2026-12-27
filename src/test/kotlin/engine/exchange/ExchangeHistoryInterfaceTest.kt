package engine.exchange

import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import com.google.gson.JsonParser
import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangeRefusal.NOT_LISTED
import engine.exchange.ExchangeRefusal.NO_FREE_SLOT
import engine.exchange.ExchangeRefusal.TOO_EXPENSIVE
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.Items.WHIP_NOTE
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.event.Event
import io.luna.game.event.EventListener
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcThirdClickEvent
import io.luna.game.event.impl.WidgetItemClickEvent.WidgetItemFirstClickEvent
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.task.Task
import io.luna.net.client.ClientInterfaceState
import io.luna.net.client.ClientPacketValidator
import io.luna.net.msg.GameMessageWriter
import io.luna.net.msg.out.InventoryOverlayMessageWriter
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetPositionMessageWriter
import io.luna.net.msg.out.WidgetScrollMessageWriter
import io.luna.net.msg.out.WidgetTextMessageWriter
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doCallRealMethod
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * The trade history of the Grand Exchange: what it sends, and what its clicks do. Every click goes through the check that
 * a real player's click passes and then through the registered listener. The widgets are read from the packets by their
 * names in `imported_widgets.json`, so no cache with the screen is needed.
 *
 * @author cbartram
 */
internal class ExchangeHistoryInterfaceTest {

    companion object {

        private const val SCREEN = ExchangeHistoryInterface.SCREEN
        private const val ROWS = ExchangeHistoryInterface.ROWS

        /** The widgets that this class defined, which no other had. */
        private val added = ArrayList<Int>()

        @JvmStatic
        @BeforeAll
        fun definitions() {
            Items.initialize()
            // The tree of the screen, as the packer builds it, so that the check of a client's clicks can walk it.
            define(id("items"), WidgetDefinition.WidgetType.ITEM_GRID, 0, emptyList(), arrayOf("Buy-offer"))
            define(id("list"), WidgetDefinition.WidgetType.CONTAINER, 0, listOf(id("items")))
            define(id("exchange"), WidgetDefinition.WidgetType.CONTAINER, 1)
            define(ImportedWidgets.id(SCREEN), WidgetDefinition.WidgetType.CONTAINER, 0,
                listOf(id("exchange"), id("list")))
            // Opening the other windows looks them up as well.
            for (window in listOf("exchange_offers", "collection_box")) {
                define(ImportedWidgets.id(window), WidgetDefinition.WidgetType.CONTAINER, 0)
            }
        }

        private fun define(widget: Int, type: WidgetDefinition.WidgetType, action: Int,
                           children: List<Int> = emptyList(), options: Array<String> = emptyArray()) {
            if (WidgetDefinition.ALL.lookupAll { it.id() == widget }.isEmpty()) {
                WidgetDefinition.ALL.storeDefinition(WidgetDefinition(widget, -1, type, emptyArray(),
                    children.toTypedArray(), false, options, "", "", -1, -1, action, 0))
                added += widget
            }
        }

        private fun id(name: String) = ImportedWidgets.id("$SCREEN.$name")

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()

        /** Takes the widgets that this class defined out again, so that others can define their own trees. */
        @JvmStatic
        @AfterAll
        fun removeWidgets() {
            val field = WidgetDefinition.ALL.javaClass.getDeclaredField("definitions")
            field.isAccessible = true
            added.forEach { java.lang.reflect.Array.set(field.get(WidgetDefinition.ALL), it, null) }
            added.clear()
        }
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    private val sent = HashMap<String, MutableList<GameMessageWriter>>()

    private val tasks = ArrayList<Task>()

    private lateinit var buttons: Set<EventMatcherListener<*>>

    private lateinit var listeners: List<EventListener<*>>

    @BeforeEach
    fun start() {
        server = ExchangeWorld(folder)
        schedules()
    }

    @AfterEach
    fun openBank() = Bank.setOpenCheck { true }

    private fun schedules() {
        doAnswer { tasks.add(it.getArgument(0)) }.`when`(server.world).schedule(any())
    }

    private fun player(name: String = "alice", inventory: List<Item> = emptyList()): Bot =
        watch(server.create(name, inventory))

    /** Keeps what is sent to this player. */
    private fun watch(bot: Bot): Bot {
        val overlays = AbstractOverlaySet(bot)
        `when`(bot.overlays).thenReturn(overlays)
        val queued = sent.getOrPut(bot.username) { ArrayList() }
        doAnswer { queued.add(it.getArgument(0)) }.`when`(bot).queue(any())
        doCallRealMethod().`when`(bot).sendText(any(), anyInt())
        return bot
    }

    /** Runs [test] as with a cache that has the screens, with the listeners of their script registered. */
    private fun withScreens(history: Boolean = true, test: () -> Unit) {
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            val screens = listOf("collection_box", "exchange_offers", "exchange_items") +
                if (history) listOf(SCREEN) else emptyList()
            for (screen in screens) {
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(screen) }.thenReturn(true)
            }
            withScript("engine.exchange.ExchangeScreens") { matchers, added ->
                buttons = matchers
                listeners = added
                test()
            }
        }
    }

    private fun withScript(name: String, run: (Set<EventMatcherListener<*>>, List<EventListener<*>>) -> Unit) {
        ScriptFixtures.initialize()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            Class.forName(name).getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            run(scriptMatchers.drop(firstMatcher).toSet(), scriptListeners.drop(firstListener))
        } finally {
            val added = scriptMatchers.drop(firstMatcher).toSet()
            Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
            scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            scriptListeners.subList(firstListener, scriptListeners.size).clear()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(matcher: Matcher<*, *>) =
        Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            .get(matcher) as Multimap<Any, EventMatcherListener<Event>>

    private fun history(bot: Bot) = bot.overlays.getOverlay(ExchangeHistoryInterface::class.java)

    private fun offers(bot: Bot) = bot.overlays.getOverlay(ExchangeOffersInterface::class.java)

    private fun Bot.open(): ExchangeHistoryInterface {
        ExchangeDesk.history(this)
        return history(this)!!
    }

    /** What the client has of the screens, from what the server sent. */
    private fun Bot.client(): ClientInterfaceState {
        val state = ClientInterfaceState()
        sent.getValue(username).filterNot { it is InventoryOverlayMessageWriter }
            .forEach { it.recordInterfaceState(this, state) }
        return state
    }

    /** Posts a click on the button of this widget to the listener of the script. */
    private fun Bot.post(widget: Int) {
        actions(Matcher.ALL.getValue(ButtonClickEvent::class))[widget].single { it in buttons }
            .apply(ButtonClickEvent(this, widget))
    }

    /** "Exchange", clicked by a real player. */
    private fun Bot.exchange() {
        val click = ButtonClickEvent(this, id("exchange"))
        assertTrue(ClientPacketValidator.allows(this, click, client()), "Exchange is not offered")
        post(id("exchange"))
    }

    private fun Bot.buyClick(index: Int, itemId: Int) = WidgetItemFirstClickEvent(this, index, id("items"), itemId)

    /** Posts "Buy-offer" without the check, as a bot's click arrives. */
    @Suppress("UNCHECKED_CAST")
    private fun Bot.postBuy(index: Int, itemId: Int) {
        val click = buyClick(index, itemId)
        listeners.filter { it.eventType == WidgetItemFirstClickEvent::class.java }
            .forEach { (it as EventListener<Event>).apply(click) }
    }

    /** "Buy-offer" on a row, clicked by a real player. */
    private fun Bot.buy(index: Int) {
        val item = items()[index]!!
        assertTrue(ClientPacketValidator.allows(this, buyClick(index, item.id), client()), "row $index")
        postBuy(index, item.id)
    }

    private fun tick() {
        server.settle()
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        tasks.toList().forEach { run.invoke(it) }
    }

    private fun place(bot: Bot, type: OfferType, item: Int, quantity: Int, price: Int) {
        val session = server.service.open(bot)
        session.setUp(type)
        session.itemId = item
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        server.settle()
    }

    private fun collect(bot: Bot) {
        server.service.open(bot).collectAll(toBank = true)
        server.settle()
    }

    /** Alice sells [quantity] logs to Bob at [price], and both collect, so that their slots are free again. */
    private fun sell(alice: Bot, bob: Bot, quantity: Int, price: Int, item: Int = LOGS) {
        place(alice, SELL, item, quantity, price)
        place(bob, BUY, item, quantity, price)
        collect(alice)
        collect(bob)
    }

    private fun trader(name: String = "alice") =
        player(name, listOf(Item(LOGS_NOTE, 100_000), Item(WHIP_NOTE, 100), Item(COINS, 10_000_000)))

    private fun fields(message: Any) = message.javaClass.declaredFields
        .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .onEach { it.isAccessible = true }
        .map { it.get(message) }

    private fun last(bot: String, type: Class<out GameMessageWriter>, name: String): List<Any?>? =
        sent.getValue(bot).filter { type.isInstance(it) }.map(::fields).lastOrNull { it[0] == id(name) }

    private fun text(name: String, bot: String = "alice") = sent.getValue(bot)
        .filterIsInstance<WidgetTextMessageWriter>().map(::fields).last { id(name) in it }.first { it !is Int }
        .toString()

    private fun lines(name: String, bot: String = "alice") = text(name, bot).split("\\n")

    private fun move(name: String, bot: String = "alice") =
        last(bot, WidgetPositionMessageWriter::class.java, name)!!.let { it[1] as Int to it[2] as Int }

    @Suppress("UNCHECKED_CAST")
    private fun Bot.items(): List<Item?> =
        (last(username, WidgetItemsMessageWriter::class.java, "items")!!.last() as Collection<Item?>).toList()

    private fun messages(name: String = "alice") = server.messages.filter { it.first == name }.map { it.second }

    /** If a bag of a row is where it was packed. */
    private fun bag(row: Int, type: String) = move("row$row.${type}_bag") == 0 to 0

    private fun setUpOffer(bot: Bot): List<Any?> {
        val session = offers(bot)!!.session
        assertTrue(offers(bot)!!.detail.isShown)
        assertTrue(session.isOpen)
        return listOf(session.slot, session.type, session.itemId, session.quantity, session.price)
    }

    @Test
    fun anEmptyHistorySaysSoAndShowsNoRows() = withScreens {
        val alice = player()
        alice.open()

        assertEquals(ExchangeHistoryInterface.NO_TRADES, text("empty"))
        assertEquals(0 to -ROWS * ExchangeHistoryInterface.ROW_HEIGHT, move("rows"))
        assertTrue(alice.items().let { it.size == ROWS && it.all { item -> item == null } })
        for (row in 1..ROWS) {
            assertFalse(bag(row, "buy") || bag(row, "sell"), "row $row")
            assertEquals("", text("row$row.type") + text("row$row.name") + text("row$row.coins"))
        }
        assertEquals(0, last("alice", WidgetScrollMessageWriter::class.java, "list")!![1])
        alice.exchange()
        assertNull(history(alice))
        assertNotNull(offers(alice))
    }

    @Test
    fun aRowSaysWhatTradedAndForWhat() = withScreens {
        val alice = trader()
        val bob = trader("bob")
        sell(alice, bob, 1_000, 2)
        sell(alice, bob, 1, 1, WHIP)
        alice.open()
        bob.open()

        assertEquals("", text("empty"))
        assertEquals(0 to -38 * ExchangeHistoryInterface.ROW_HEIGHT, move("rows"))
        assertEquals("Sold:", text("row1.type"))
        assertTrue(bag(1, "sell"))
        assertFalse(bag(1, "buy"))
        assertEquals(listOf("@or1@Abyssal whip"), lines("row1.name"))
        assertEquals(listOf("@or1@1 coin"), lines("row1.coins"))
        // One line of two, and one of three, stand in the middle.
        assertEquals(0 to 6, move("row1.name"))
        assertEquals(0 to 12, move("row1.coins"))
        assertEquals(listOf("@or1@Logs", "x 1,000"), lines("row2.name"))
        assertEquals(listOf("@or1@2,000 coins", "@or1@= 2 each"), lines("row2.coins"))
        assertEquals(0 to 0, move("row2.name"))
        assertEquals(0 to 6, move("row2.coins"))
        assertEquals(listOf(WHIP to 1, LOGS to 1_000), alice.items().take(2).map { it!!.id to it.amount })
        assertNull(alice.items()[2])
        assertEquals("Bought:", text("row2.type", "bob"))
        assertTrue(move("row2.buy_bag", "bob") == 0 to 0 && move("row2.sell_bag", "bob") != 0 to 0)
    }

    @Test
    fun aTaxedSaleShowsThePriceAndTheTax() = withScreens {
        val field = ExchangeService::class.java.getDeclaredField("grandExchange").apply { isAccessible = true }
        (field.get(server.service) as GrandExchange).taxPercent = 2
        val alice = trader()
        val bob = trader("bob")
        sell(alice, bob, 10, 1_000)
        alice.open()
        bob.open()

        assertEquals(listOf("@or1@9,800 coins", "(10,000 - 200)", "@or1@= 1,000 each"), lines("row1.coins"))
        assertEquals(0 to 0, move("row1.coins"))
        assertEquals(listOf("@or1@10,000 coins", "@or1@= 1,000 each"), lines("row1.coins", "bob"))
        alice.buy(0)
        assertEquals(listOf(0, BUY, LOGS, 10, 1_000), setUpOffer(alice))
    }

    @Test
    fun coinsAboveAnIntAreWrittenInFullAndFit() {
        assertEquals(listOf("@or1@2 coins"), ExchangeHistoryInterface.coinLines(1, 2, 0))
        val large = ExchangeHistoryInterface.coinLines(2, 999_000_000_000, 999_999_999)
        assertEquals(listOf("@or1@999,000,000,000 coins", "(999,999,999,999 - 999,999,999)",
            "@or1@= 499,999,999,999 each"), large)
        large.forEach {
            assertTrue(SmallFont.width(it.removePrefix("@or1@")) <= ExchangeHistoryInterface.COINS_WIDTH, it)
        }
    }

    @Test
    fun theNewestIsOnTopAndTheFortyFirstDropsOut() = withScreens {
        val alice = trader()
        val bob = trader("bob")
        for (price in 1..41) sell(alice, bob, 1, price)
        alice.open()

        assertEquals(0 to 0, move("rows"))
        assertEquals(listOf("@or1@41 coins"), lines("row1.coins"))
        assertEquals(listOf("@or1@2 coins"), lines("row40.coins"))
        assertTrue(alice.items().all { it!!.id == LOGS })
        for (row in listOf(0, 19, 39)) {
            alice.open()
            alice.buy(row)
            assertEquals(listOf(0, BUY, LOGS, 1, 41 - row), setUpOffer(alice), "row $row")
            assertNull(history(alice))
        }
    }

    @Test
    fun onlyWhatTradedOfAnAbortedOfferShowsAndNothingWithoutATrade() = withScreens {
        val alice = trader()
        val bob = trader("bob")
        place(alice, SELL, WHIP, 1, 500)
        server.service.open(alice).abort(0)
        server.settle()
        collect(alice)
        place(alice, SELL, LOGS, 5, 10)
        place(bob, BUY, LOGS, 3, 10)
        server.service.open(alice).abort(0)
        server.settle()
        alice.open()

        assertEquals(listOf("@or1@Logs", "x 3"), lines("row1.name"))
        assertEquals(listOf("@or1@30 coins", "@or1@= 10 each"), lines("row1.coins"))
        assertNull(alice.items()[1])
        alice.buy(0)
        assertEquals(listOf(1, BUY, LOGS, 3, 10), setUpOffer(alice))
    }

    @Test
    fun theHistoryIsThereAfterARestart() = withScreens {
        val first = trader()
        sell(first, trader("bob"), 7, 9)
        server.crash()
        schedules()
        val alice = watch(server.login("alice"))
        alice.open()

        assertEquals(listOf("@or1@Logs", "x 7"), lines("row1.name"))
        assertEquals(listOf("@or1@63 coins", "@or1@= 9 each"), lines("row1.coins"))
    }

    @Test
    fun aClickThatNoLongerCountsDoesNothing() = withScreens {
        val alice = trader()
        sell(alice, trader("bob"), 2, 10)
        alice.open()

        for ((index, item) in listOf(-1 to LOGS, ROWS to LOGS, 1 to LOGS, 0 to WHIP)) {
            assertFalse(ClientPacketValidator.allows(alice, alice.buyClick(index, item), alice.client()))
            alice.postBuy(index, item)
            assertNotNull(history(alice))
        }
        // The window is closed.
        alice.overlays.closeWindows()
        alice.postBuy(0, LOGS)
        alice.post(id("exchange"))
        assertNull(offers(alice))
        assertNull(history(alice))
        assertEquals(emptyList<String>(), messages())
    }

    @Test
    fun aPlayerWhoHasLeftGetsNothing() = withScreens {
        val alice = trader()
        sell(alice, trader("bob"), 2, 10)
        val away = Position(alice.position.x + 1, alice.position.y)
        for (click in listOf<() -> Unit>({ alice.postBuy(0, LOGS) }, { alice.post(id("exchange")) }, { tick() })) {
            val here = alice.position
            alice.open()
            `when`(alice.position).thenReturn(away)
            click()
            assertNull(history(alice))
            assertNull(offers(alice))
            `when`(alice.position).thenReturn(here)
        }
    }

    @Test
    fun aBuyOfferWithoutAFreeSlotOrOfAnUntradeableItemSaysSo() = withScreens {
        val alice = trader()
        sell(alice, trader("bob"), 2, 10)
        for (slot in 0 until ExchangeOffersInterface.SLOTS) place(alice, SELL, WHIP, 1, 1_000_000)
        alice.open()
        server.messages.clear()

        alice.buy(0)
        assertEquals(listOf(NO_FREE_SLOT.message), messages())
        assertNotNull(history(alice))

        val tradeable = ItemDefinition::class.java.getDeclaredField("tradeable").apply { isAccessible = true }
        val logs = ItemDefinition.ALL.retrieve(LOGS)
        tradeable.set(logs, false)
        try {
            assertFalse(ItemExchangeDefinition.canTrade(LOGS))
            // It still shows up.
            alice.open()
            server.messages.clear()
            alice.buy(0)
            assertEquals(listOf(NOT_LISTED.message), messages())
            assertNotNull(history(alice))
        } finally {
            tradeable.set(logs, true)
        }
    }

    @Test
    fun aBuyOfferThatCostsMoreThanAStackOfCoinsIsRefused() = withScreens {
        val alice = trader()
        // Two buyers who were there first pay their own price, so that the sale earns more than one stack holds.
        for (name in listOf("bob", "carol")) {
            place(player(name, listOf(Item(COINS, 1_500_000_000))), BUY, LOGS, 1, 1_500_000_000)
        }
        place(alice, SELL, LOGS, 2, 1)
        alice.open()
        server.messages.clear()

        assertEquals(listOf("@or1@3,000,000,000 coins", "@or1@= 1,500,000,000 each"), lines("row1.coins"))
        alice.buy(0)
        assertEquals(listOf(TOO_EXPENSIVE.message), messages())
        assertNotNull(history(alice))
        assertNull(offers(alice))
    }

    @Test
    fun aTradeThatFinishesWhileItIsOpenDoesNotMoveWhatIsClicked() = withScreens {
        val alice = trader()
        val bob = trader("bob")
        sell(alice, bob, 2, 10)
        alice.open()
        sell(alice, bob, 1, 500, WHIP)

        assertEquals(LOGS, alice.items()[0]!!.id)
        alice.buy(0)
        assertEquals(listOf(0, BUY, LOGS, 2, 10), setUpOffer(alice))
    }

    @Test
    fun theButtonOfTheSlotsLeadsNowhereOnceTheirOwnerWasMoved() = withScreens {
        val alice = trader()
        ExchangeDesk.open(alice)
        val away = Position(alice.position.x + 1, alice.position.y)
        `when`(alice.position).thenReturn(away)

        alice.post(ImportedWidgets.id("exchange_offers.history"))

        assertNull(history(alice))
        assertNull(offers(alice))
    }

    @Test
    fun noPinIsAskedForToLookOrToSetUp() = withScreens {
        val alice = trader()
        sell(alice, trader("bob"), 2, 10)
        Bank.setOpenCheck { false }

        alice.open()
        alice.buy(0)
        assertEquals(listOf(0, BUY, LOGS, 2, 10), setUpOffer(alice))
    }

    @Test
    fun theButtonOfTheSlotsAndTheClerkOpenIt() = withScreens {
        val alice = trader()
        ExchangeDesk.open(alice)
        val slots = offers(alice)!!
        alice.post(ImportedWidgets.id("exchange_offers.history"))
        assertNotNull(history(alice))
        assertFalse(slots.session.isOpen, "the session of the slots ends")
        assertNull(offers(alice))

        alice.exchange()
        val again = offers(alice)!!
        assertTrue(again.session.isOpen)
        assertNull(history(alice))

        ExchangeDesk.collect(alice)
        val box = alice.overlays.getOverlay(CollectionBoxInterface::class.java)!!
        assertFalse(again.session.isOpen)
        alice.open()
        assertFalse(box.session.isOpen)
        ExchangeDesk.collect(alice)
        assertNull(history(alice))

        withScript("game.npc.spawn.varrock.GrandExchangeClerks") { matchers, _ ->
            alice.overlays.closeWindows()
            val clerk = ImportedNpcs.npc(2148)
            val npc = mock(Npc::class.java)
            `when`(npc.id).thenReturn(clerk)
            actions(Matcher.ALL.getValue(NpcThirdClickEvent::class))[clerk].single { it in matchers }
                .apply(NpcThirdClickEvent(alice, npc))
            assertNotNull(history(alice))
        }
    }

    @Test
    fun aClientWithoutAllWidgetsOfTheHistoryIsToldToUpdate() = withScreens {
        val alice = player()
        val needed = ImportedWidgets.countFor(ExchangeHistoryInterface.SCREEN)
        for (widgets in listOf(needed - 1, needed)) {
            `when`(alice.lacksWidgets(anyInt())).thenAnswer { it.getArgument<Int>(0) > widgets }
            ExchangeDesk.history(alice)
            assertEquals(widgets == needed, history(alice) != null, "with $widgets widgets")
        }
    }

    @Test
    fun withoutTheScreenOrTheExchangeTheClerkSaysSo() {
        for ((screen, enabled, answer) in listOf(Triple(false, true, ExchangeOfferScreen.NOT_READY),
            Triple(true, false, ExchangeDesk.NOT_OPEN))) {
            withScreens(history = screen) {
                server.service.isEnabled = enabled
                val alice = player("alice-$enabled")
                val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
                doReturn(dialogue).`when`(alice).newDialogue()
                ExchangeDesk.history(alice, 2148)
                verify(dialogue).npc(2148, answer)
                assertNull(history(alice))
            }
        }
    }

    @Test
    fun theScreenIsAsTheServerExpectsIt() {
        val screens = Files.readString(Path.of("data", "tools", "interfaces", "screens.py"))
        fun find(pattern: String) = Regex(pattern).find(screens)!!.groupValues.drop(1).map { it.toInt() }

        assertEquals(listOf(ROWS, ExchangeHistoryInterface.ROW_HEIGHT),
            find("(?m)^HISTORY_ROWS, HISTORY_ROW = (\\d+), (\\d+)"))
        assertEquals(listOf(ExchangeHistoryInterface.NAME_WIDTH),
            find("\\{name}\\.name\", \\d+, top \\+ \\d+, (\\d+), "))
        assertEquals(listOf(ExchangeHistoryInterface.COINS_WIDTH),
            find("\\{name}\\.coins\", \\d+, top \\+ \\d+, (\\d+), "))
        assertTrue("option=\"Exchange\")" in screens)
        assertTrue("\"items\", 90, 7, 1, HISTORY_ROWS, options=(\"Buy-offer\",)" in screens)
    }

    @Test
    fun everyListedNameFitsItsColumnInOneLineOrTwo() {
        val names = Files.newBufferedReader(Path.of("data/dumps/items.json")).use { reader ->
            JsonParser.parseReader(reader).asJsonArray.map { it.asJsonObject }
                .associate { it.get("id").asInt to it.get("name").asString }
        }
        val list = Files.readString(Path.of("data/game/def/items/exchange.jsonc"))
        val ids = Regex("\"id\": (\\d+)").findAll(list).map { it.groupValues[1].toInt() }.toList()
        assertTrue(ids.size > 1_900, "${ids.size} items")
        val width = ExchangeHistoryInterface.NAME_WIDTH
        for (id in ids) {
            val name = names.getValue(id)
            val lines = SmallFont.wrap(name, width).split("\\n")
            assertTrue(lines.size <= 2 && lines.all { SmallFont.width(it) <= width }, "$name: $lines")
        }
    }
}
