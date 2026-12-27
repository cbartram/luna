package engine.exchange

import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangeRefusal.BANK_FULL
import engine.exchange.ExchangeRefusal.BANK_PIN
import engine.exchange.ExchangeRefusal.COLLECT_ONLY
import engine.exchange.ExchangeRefusal.INVENTORY_FULL
import engine.exchange.ExchangeRefusal.NOTHING_READY
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import game.content.bankPin.BankPin
import game.content.bankPin.PinEntryInterface
import game.content.bankPin.bankPin
import game.content.mageArena.MageArenaDialogue
import io.luna.game.event.Event
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcFirstClickEvent
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.mob.overlay.AbstractOverlay
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.persistence.BankPinCredential
import io.luna.game.task.Task
import io.luna.net.client.ClientInterfaceState
import io.luna.net.client.ClientPacketValidator
import io.luna.net.msg.GameMessageWriter
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetPositionMessageWriter
import io.luna.net.msg.out.WidgetTextMessageWriter
import io.luna.net.msg.out.WidgetVisibilityMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doCallRealMethod
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * The collection box of the banks: what it sends, and what its clicks do. Every click goes through the check that a real
 * player's click passes and then through the registered listener. The widgets are read from the packets by their names in
 * `imported_widgets.json`, so no cache with the screen is needed.
 *
 * @author cbartram
 */
internal class CollectionBoxInterfaceTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() {
            Items.initialize()
            if (WidgetDefinition.ALL.get(PinEntryInterface.ID).isEmpty) {
                val keypad = mock(WidgetDefinition::class.java)
                `when`(keypad.id()).thenReturn(PinEntryInterface.ID)
                WidgetDefinition.ALL.storeDefinition(keypad)
            }
            // The tree of the box, as the packer builds it, so that the check of a client's clicks can walk it.
            val layers = LinkedHashMap<String, List<String>>()
            val offers = (1..8).map { "box$it.offer" }
            for (box in 1..8) {
                val buttons = (1..4).map { "box$box.items_options.$it" } + (1..2).map { "box$box.coins_options.$it" }
                buttons.forEach { layers["$it.layer"] = listOf(it) }
                layers["box$box.offer"] = buttons.map { "$it.layer" }
            }
            for ((name, children) in layers) define(id(name), 0, children.map(::id))
            layers.values.flatten().filterNot { it in layers }.forEach { define(id(it), 1) }
            define(id("inventory"), 1)
            define(id("bank"), 1)
            define(ImportedWidgets.id("collection_box"), 0,
                (listOf("inventory", "bank") + offers).map(::id))
            // Opening the offers looks their window up as well.
            define(ImportedWidgets.id("exchange_offers"), 0)
        }

        private fun define(widget: Int, action: Int, children: List<Int> = emptyList()) {
            if (WidgetDefinition.ALL.lookupAll { it.id() == widget }.isEmpty()) {
                WidgetDefinition.ALL.storeDefinition(WidgetDefinition(widget, -1,
                    WidgetDefinition.WidgetType.CONTAINER, emptyArray(), children.toTypedArray(), false,
                    emptyArray(), "", "", -1, -1, action, 0))
            }
        }

        private fun id(name: String) = ImportedWidgets.id("collection_box.$name")

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    private val sent = HashMap<String, MutableList<GameMessageWriter>>()

    private val tasks = ArrayList<Task>()

    private lateinit var listeners: Set<EventMatcherListener<*>>

    @BeforeEach
    fun start() {
        server = ExchangeWorld(folder)
        doAnswer { tasks.add(it.getArgument(0)) }.`when`(server.world).schedule(any())
    }

    @AfterEach
    fun openBank() = Bank.setOpenCheck { true }

    private fun player(name: String = "alice", inventory: List<Item> = emptyList(),
                       bank: List<Item> = emptyList()): Bot {
        val bot = server.create(name, inventory, bank)
        val overlays = AbstractOverlaySet(bot)
        `when`(bot.overlays).thenReturn(overlays)
        val queued = sent.getOrPut(name) { ArrayList() }
        doAnswer { queued.add(it.getArgument(0)) }.`when`(bot).queue(any())
        doCallRealMethod().`when`(bot).sendText(any(), anyInt())
        return bot
    }

    /** Runs [test] as with a cache that has the screens, with the listeners of their script registered. */
    private fun withScreens(test: () -> Unit) {
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            for (screen in listOf("collection_box", "exchange_offers", "exchange_items")) {
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(screen) }.thenReturn(true)
            }
            ScriptFixtures.initialize()
            val firstMatcher = scriptMatchers.size
            val firstListener = scriptListeners.size
            try {
                Class.forName("engine.exchange.ExchangeScreens").getConstructor(Array<String>::class.java)
                    .newInstance(emptyArray<String>() as Any)
                listeners = scriptMatchers.drop(firstMatcher).toSet()
                test()
            } finally {
                val added = scriptMatchers.drop(firstMatcher).toSet()
                Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
                scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
                scriptListeners.subList(firstListener, scriptListeners.size).clear()
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(matcher: Matcher<*, *>) =
        Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            .get(matcher) as Multimap<Any, EventMatcherListener<Event>>

    private fun showing(bot: Bot) = bot.overlays.getOverlay(CollectionBoxInterface::class.java)

    private fun Bot.open(): CollectionBoxInterface {
        ExchangeDesk.collect(this)
        return showing(this)!!
    }

    /** What the client has of the box, from what the server sent. */
    private fun Bot.client(): ClientInterfaceState {
        val state = ClientInterfaceState()
        sent.getValue(username).forEach { it.recordInterfaceState(this, state) }
        return state
    }

    private fun Bot.takes(button: String) =
        ClientPacketValidator.allows(this, ButtonClickEvent(this, id(button)), client())

    /** A click of a real player, which has to get through the check and reaches the listener of the button. */
    private fun Bot.click(button: String) {
        assertTrue(takes(button), "$button is not offered")
        post(button)
    }

    /** A click that reaches the listener without the check, as a bot's does. */
    private fun Bot.post(button: String) {
        val click = ButtonClickEvent(this, id(button))
        actions(Matcher.ALL.getValue(ButtonClickEvent::class))[id(button)].single { it in listeners }.apply(click)
    }

    /** The buttons of a box that a real player can click, by their number. */
    private fun Bot.offered(box: Int, kind: String) =
        (1..(if (kind == "items") 4 else 2)).filter { takes("box$box.${kind}_options.$it") }

    private fun tick() {
        server.settle()
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        tasks.toList().forEach { run.invoke(it) }
    }

    private fun place(bot: Bot, type: OfferType, item: Int, quantity: Int, price: Int): ExchangeOffer {
        val session = server.service.open(bot)
        session.setUp(type)
        session.itemId = item
        session.quantity = quantity
        session.price = price
        val result = session.confirm()
        server.settle()
        return (result as ExchangeResult.Placed).offer
    }

    private fun fields(message: Any) = message.javaClass.declaredFields
        .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .onEach { it.isAccessible = true }
        .map { it.get(message) }

    private fun last(bot: String, type: Class<out GameMessageWriter>, name: String): List<Any?>? =
        sent.getValue(bot).filter { type.isInstance(it) }.map(::fields).lastOrNull { it[0] == id(name) }

    private fun hidden(name: String, bot: String = "alice") =
        last(bot, WidgetVisibilityMessageWriter::class.java, name)!![1] as Boolean

    private fun waiting(box: Int) = sent.getValue("alice").filterIsInstance<WidgetTextMessageWriter>()
        .map(::fields).last { id("box$box.waiting") in it }.first { it !is Int }.toString()

    private fun item(name: String): Item? {
        val message = last("alice", WidgetItemsMessageWriter::class.java, name)!!
        return (message.last() as Collection<*>).single() as Item?
    }

    private fun bar(box: Int) = listOf("orange", "green", "red")
        .map { last("alice", WidgetPositionMessageWriter::class.java, "box$box.bar.$it")!![1] }

    private fun messages(name: String = "alice") = server.messages.filter { it.first == name }.map { it.second }

    private fun total(account: String = "alice") = server.service.offers().filter { it.account == account }

    /** Alice has sold 3 of 5 logs for 30 coins, and the offer is aborted, so 2 logs and 30 coins are ready. */
    private fun soldSome(): Bot {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        val bob = player("bob", listOf(Item(COINS, 1_000)))
        place(alice, SELL, LOGS, 5, 10)
        place(bob, BUY, LOGS, 3, 10)
        server.service.open(alice).abort(0)
        server.settle()
        return alice
    }

    /** Alice has bought [quantity] of an item, which is ready. */
    private fun bought(item: Int, quantity: Int, inventory: List<Item> = emptyList(),
                       bank: List<Item> = emptyList()): Bot {
        val alice = player(inventory = inventory + Item(COINS, quantity), bank = bank)
        val supply = if (ItemDefinition.ALL.retrieve(item).isStackable) listOf(Item(item, quantity))
        else listOf(Item(ItemDefinition.ALL.retrieve(item).notedId.asInt, quantity))
        val bob = player("bob", supply)
        place(alice, BUY, item, quantity, 1)
        place(bob, SELL, item, quantity, 1)
        return alice
    }

    @Test
    fun switchedOffAgainNoOfferIsTakenWhileThoseThatThereAreCanBeAbortedAndCollected() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        val bob = player("bob", listOf(Item(COINS, 1_000)))
        place(alice, SELL, LOGS, 5, 10)
        place(bob, BUY, LOGS, 3, 10)
        server.service.isEnabled = false

        // A player with offers still gets the offers and the box, one without any gets neither.
        assertTrue(ExchangeDesk.hasCollectionBox(alice))
        assertTrue(ExchangeDesk.open(alice))
        val session = server.service.open(alice)
        session.setUp(SELL)
        session.itemId = LOGS
        session.quantity = 1
        session.price = 10
        assertEquals(ExchangeResult.Refused(ExchangeRefusal.CLOSED), session.confirm())
        assertTrue(session.abort(0) is ExchangeResult.Aborted)
        server.settle()
        alice.open()
        assertEquals(ExchangeResult.Collected(2, 30, null),
            server.service.open(alice, collectOnly = true).collect(0, false, false, true, true))
        server.settle()
        assertEquals(emptyList<ExchangeOffer>(), server.service.offersOf("alice"))
        assertEquals(2, alice.inventory.computeAmountForId(LOGS) + alice.inventory.computeAmountForId(LOGS_NOTE))
        assertEquals(30, alice.inventory.computeAmountForId(COINS))

        // With nothing left there is nothing to open.
        assertFalse(ExchangeDesk.open(alice))
        val carol = player("carol")
        ExchangeDesk.collect(carol)
        assertFalse(ExchangeDesk.hasCollectionBox(carol))
        assertNull(showing(carol))
        assertEquals(listOf(ExchangeDesk.NOT_OPEN), messages("carol"))
    }

    @Test
    fun aClientWithAnOlderCacheIsToldToUpdateAndSeesNoScreen() = withScreens {
        val alice = soldSome()
        // The number of widgets of a cache without the screens.
        `when`(alice.lacksWidgets(anyInt())).thenAnswer { it.getArgument<Int>(0) > 18_786 }

        ExchangeDesk.collect(alice)
        assertNull(showing(alice))
        assertFalse(ExchangeDesk.open(alice))
        ExchangeDesk.exchange(alice)
        ExchangeDesk.history(alice)

        assertEquals(listOf(ExchangeDesk.OLD_CLIENT, ExchangeDesk.OLD_CLIENT, ExchangeDesk.OLD_CLIENT),
            messages().filter { it == ExchangeDesk.OLD_CLIENT || it == ExchangeDesk.NOT_OPEN })
    }

    @Test
    fun everyClickAsksForTheWidgetsOfTheScreensThatItOpens() = withScreens {
        val alice = soldSome()
        var widgets = 0
        `when`(alice.lacksWidgets(anyInt())).thenAnswer { it.getArgument<Int>(0) > widgets }
        fun needed(vararg screens: String) = screens.maxOf { ImportedWidgets.countFor(it) }

        fun opens(count: Int, click: () -> Unit, shown: Class<out AbstractOverlay>) {
            for (short in listOf(true, false)) {
                widgets = if (short) count - 1 else count
                alice.overlays.closeWindows()
                click()
                assertEquals(!short, alice.overlays.getOverlay(shown) != null,
                    "${shown.simpleName} with $widgets widgets")
            }
        }

        opens(needed(ExchangeOffersInterface.SCREEN, ExchangeOffersInterface.ITEMS), { ExchangeDesk.exchange(alice) },
            ExchangeOffersInterface::class.java)
        opens(needed(CollectionBoxInterface.SCREEN), { ExchangeDesk.collect(alice) },
            CollectionBoxInterface::class.java)
    }

    @Test
    fun openingSendsEveryBox() = withScreens {
        val alice = soldSome()
        alice.open()

        assertFalse(hidden("box1.offer"))
        for (box in 2..8) assertTrue(hidden("box$box.offer"), "box $box")
        assertTrue(hidden("box1.buy"))
        assertFalse(hidden("box1.sell"))
        assertEquals(LOGS, item("box1.item")!!.id)
        assertEquals(listOf(0, 0, CollectionBoxInterface.BAR), bar(1))
        assertEquals(LOGS to 2, item("box1.items")!!.let { it.id to it.amount })
        assertEquals(COINS to 30, item("box1.coins")!!.let { it.id to it.amount })
        assertEquals("", waiting(1))
        assertEquals(listOf(1, 2, 4), alice.offered(1, "items"))
        assertEquals(listOf(1, 2), alice.offered(1, "coins"))
        for (box in 2..8) {
            assertEquals(emptyList<Int>(), alice.offered(box, "items") + alice.offered(box, "coins"), "box $box")
        }
        assertTrue(alice.takes("inventory") && alice.takes("bank"))
    }

    @Test
    fun theEmptyBoxOpensAndItsButtonsSaySo() = withScreens {
        val alice = player()
        alice.open()

        for (box in 1..8) assertTrue(hidden("box$box.offer"), "box $box")
        alice.click("inventory")
        alice.click("bank")
        assertEquals(listOf(NOTHING_READY.message, NOTHING_READY.message), messages())
    }

    @Test
    fun theNumbersOfTheOptionsAreThoseOfTheirNames() {
        val screens = Files.readString(Path.of("data", "tools", "interfaces", "screens.py"))
        fun options(kind: String) = Regex("Options\\(f\"\\{name}\\.${kind}_options\"[^)]*options=\\(([^)]*)\\)")
            .find(screens)!!.groupValues[1].let { Regex("\"([^\"]+)\"").findAll(it).map { m -> m.groupValues[1] } }
            .toList()
        fun number(kind: String, name: String) = options(kind).indexOf(name) + 1

        assertEquals(CollectionBoxInterface.NOTES, number("items", "Collect-notes"))
        assertEquals(CollectionBoxInterface.ITEMS, number("items", "Collect-items"))
        assertEquals(CollectionBoxInterface.PLAIN, number("items", "Collect"))
        assertEquals(CollectionBoxInterface.BANK, number("items", "Bank"))
        assertEquals(CollectionBoxInterface.COINS_COLLECT, number("coins", "Collect"))
        assertEquals(CollectionBoxInterface.COINS_BANK, number("coins", "Bank"))
        val bar = Regex("(?m)^BOX_BAR = (\\d+)").find(screens)!!.groupValues[1].toInt()
        assertEquals(bar, CollectionBoxInterface.BAR)
    }

    @Test
    fun everyBoxHasItsOwnButtons() = withScreens {
        val alice = player()
        val plr = mock(Player::class.java)
        val overlays = mock(AbstractOverlaySet::class.java)
        val screen = mock(CollectionBoxInterface::class.java)
        `when`(plr.overlays).thenReturn(overlays)
        `when`(overlays.getOverlay(CollectionBoxInterface::class.java)).thenReturn(screen)
        fun called(button: String): List<Any?> {
            org.mockito.Mockito.clearInvocations(screen)
            val click = ButtonClickEvent(plr, id(button))
            actions(Matcher.ALL.getValue(ButtonClickEvent::class))[id(button)].single { it in listeners }.apply(click)
            val call = mockingDetails(screen).invocations.single()
            return listOf(call.method.name) + call.arguments.toList()
        }
        for (slot in 0..7) {
            val box = "box${slot + 1}"
            // collect(slot, items, toBank, asItems)
            assertEquals(listOf("collect", slot, true, false, false), called("$box.items_options.1"))
            assertEquals(listOf("collect", slot, true, false, true), called("$box.items_options.2"))
            assertEquals(listOf("collect", slot, true, false, false), called("$box.items_options.3"))
            assertEquals(listOf("collect", slot, true, true, false), called("$box.items_options.4"))
            assertEquals(listOf("collect", slot, false, false, false), called("$box.coins_options.1"))
            assertEquals(listOf("collect", slot, false, true, false), called("$box.coins_options.2"))
        }
        assertEquals(listOf("collectAll", false), called("inventory"))
        assertEquals(listOf("collectAll", true), called("bank"))
        alice.overlays.closeWindows()
    }

    @Test
    fun collectNotesAndCollectItemsGiveWhatTheySay() = withScreens {
        val alice = bought(LOGS, 4)
        alice.open()

        alice.click("box1.items_options.1")
        assertEquals(4, server.held(alice.inventory, LOGS_NOTE))
        assertEquals(0, server.held(alice.inventory, LOGS))
        assertTrue(total().isEmpty())
        tick()
        assertTrue(hidden("box1.offer"))
    }

    @Test
    fun collectItemsGivesItemsAsFarAsThereIsRoom() = withScreens {
        val alice = bought(LOGS, 40)
        alice.open()

        alice.click("box1.items_options.2")

        assertEquals(28, server.held(alice.inventory, LOGS))
        assertEquals(0, server.held(alice.inventory, LOGS_NOTE))
        assertEquals(12, total().single().readyItems)
        tick()
        assertEquals(12, item("box1.items")!!.amount)
    }

    @Test
    fun oneItemAndAStackableOneHavePlainCollect() = withScreens {
        val alice = bought(FEATHER, 50)
        alice.open()

        assertEquals(listOf(3, 4), alice.offered(1, "items"))
        alice.click("box1.items_options.3")
        assertEquals(50, server.held(alice.inventory, FEATHER))
    }

    @Test
    fun bankAndTheCoinsGoWhereTheirOptionsSay() = withScreens {
        val alice = soldSome()
        alice.open()

        alice.click("box1.items_options.4")
        assertEquals(2, server.held(alice.bank, LOGS))
        tick()
        alice.click("box1.coins_options.1")
        assertEquals(30, server.held(alice.inventory, COINS))
        assertTrue(total().isEmpty())
    }

    @Test
    fun coinsGoToTheBank() = withScreens {
        val alice = soldSome()
        alice.open()

        alice.click("box1.coins_options.2")

        assertEquals(30, server.held(alice.bank, COINS))
        assertEquals(2, total().single().readyItems)
    }

    @Test
    fun whatCanNoLongerBeTradedIsStillCollected() = withScreens {
        val alice = soldSome()
        val tradeable = ItemDefinition::class.java.getDeclaredField("tradeable").apply { isAccessible = true }
        val logs = ItemDefinition.ALL.retrieve(LOGS)
        tradeable.set(logs, false)
        try {
            assertFalse(ItemExchangeDefinition.canTrade(LOGS))
            alice.open()
            alice.click("box1.items_options.1")
            tick()
            alice.click("box1.coins_options.1")
        } finally {
            tradeable.set(logs, true)
        }

        assertEquals(2, server.held(alice.inventory, LOGS_NOTE))
        assertEquals(30, server.held(alice.inventory, COINS))
        assertTrue(total().isEmpty())
    }

    @Test
    fun theButtonsBelowCollectEverything() = withScreens {
        val alice = soldSome()
        alice.open()
        alice.click("inventory")
        assertEquals(2, server.held(alice.inventory, LOGS_NOTE))
        assertEquals(30, server.held(alice.inventory, COINS))

        val carol = player("carol", listOf(Item(LOGS_NOTE, 2)))
        place(carol, SELL, LOGS, 2, 10)
        server.service.open(carol).abort(0)
        server.settle()
        carol.open()
        carol.click("bank")
        assertEquals(2, server.held(carol.bank, LOGS))
    }

    @Test
    fun aFullInventoryLeavesWhatDoesNotFitInTheBox() = withScreens {
        // The stack of coins has room for 5 more, and no slot is free for the logs.
        val alice = soldSome()
        alice.inventory.add(Item(COINS, Int.MAX_VALUE - 5))
        repeat(27) { check(alice.inventory.add(Item(WHIP))) }
        val before = server.totals()
        alice.open()

        alice.click("box1.coins_options.1")
        tick()
        assertEquals(Int.MAX_VALUE.toLong(), server.held(alice.inventory, COINS))
        assertEquals(25L, total().single().readyCoins)
        assertEquals(25, item("box1.coins")!!.amount)

        alice.click("box1.items_options.2")
        assertEquals(INVENTORY_FULL.message, messages().last())
        assertEquals(2, total().single().readyItems)
        assertEquals(before, server.totals())
    }

    @Test
    fun aFullBankTakesMoreOfWhatItHasAndNothingElse() = withScreens {
        // Every slot of the bank is used, one of them by a stack of logs.
        val alice = soldSome()
        alice.bank.add(Item(LOGS))
        for (index in 0 until alice.bank.capacity()) {
            if (alice.bank.get(index) == null) alice.bank.set(index, Item(WHIP))
        }
        alice.open()

        alice.click("box1.coins_options.2")
        assertEquals(BANK_FULL.message, messages().last())
        assertEquals(30L, total().single().readyCoins)

        alice.click("box1.items_options.4")
        assertEquals(3, server.held(alice.bank, LOGS))
        assertEquals(0, total().single().readyItems)
    }

    @Test
    fun moreCoinsThanAStackHoldsAreCollectedInParts() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 3)))
        val bob = player("bob", listOf(Item(COINS, 2_000_000_000)))
        val carol = player("carol", listOf(Item(COINS, 1_000_000_000)))
        place(bob, BUY, LOGS, 1, 1_000_000_000)
        place(bob, BUY, LOGS, 1, 1_000_000_000)
        place(carol, BUY, LOGS, 1, 1_000_000_000)
        place(alice, SELL, LOGS, 3, 1)
        assertEquals(3_000_000_000L, total().single().readyCoins)
        alice.open()
        assertEquals(Int.MAX_VALUE, item("box1.coins")!!.amount)

        alice.click("box1.coins_options.1")
        tick()

        assertEquals(Int.MAX_VALUE.toLong(), server.held(alice.inventory, COINS))
        assertEquals(3_000_000_000L - Int.MAX_VALUE, total().single().readyCoins)
    }

    @Test
    fun theBoxChangesWhenAnOfferFills() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 4)))
        val bob = player("bob", listOf(Item(COINS, 100)))
        place(alice, SELL, LOGS, 4, 10)
        alice.open()
        assertEquals(listOf(0, 0, 0), bar(1))
        assertNull(item("box1.coins"))
        sent.getValue("alice").clear()
        tick()
        assertEquals(emptyList<Any>(), sent.getValue("alice"), "nothing changed")

        place(bob, BUY, LOGS, 1, 10)
        tick()

        assertEquals(listOf(9, 0, 0), bar(1))
        assertEquals(10, item("box1.coins")!!.amount)
    }

    @Test
    fun whileTheOfferIsNotOnTheDiskTheBoxSaysToWait() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        place(alice, SELL, LOGS, 2, 10)
        server.service.open(alice).abort(0)
        alice.open()

        assertEquals(ExchangeOfferDetail.WAITING, waiting(1))
        assertEquals(emptyList<Int>(), alice.offered(1, "items"))
        alice.post("box1.items_options.1")
        assertEquals(0, server.held(alice.inventory, LOGS_NOTE))

        tick()
        assertEquals("", waiting(1))
        assertEquals(listOf(1, 2, 4), alice.offered(1, "items"))
    }

    @Test
    fun aClickOnABoxThatShowsAnOlderOfferOnlyUpdatesIt() = withScreens {
        val alice = soldSome()
        val screen = alice.open()
        val old = total().single()
        // Before the box looks again, the offer is collected and another one takes its slot.
        screen.session.collect(0)
        server.settle()
        val next = (ExchangeTransfers.place(server.service, alice, SELL, LOGS, 2, 10, 0)
            as ExchangeResult.Placed).offer
        server.settle()
        ExchangeTransfers.abort(server.service, alice, 0)
        server.settle()
        assertTrue(next.id != old.id)
        val carried = server.held(alice.inventory, LOGS_NOTE)

        alice.post("box1.items_options.1")

        assertEquals(carried, server.held(alice.inventory, LOGS_NOTE))
        assertEquals(2, total().single().readyItems)
        alice.post("box1.items_options.1")
        assertEquals(carried + 2, server.held(alice.inventory, LOGS_NOTE))
    }

    @Test
    fun walkingAwayEndsTheSessionAndClosesTheBox() = withScreens {
        val alice = soldSome()
        alice.open()
        `when`(alice.position).thenReturn(Position(3165, 3485))

        alice.post("box1.items_options.1")
        alice.post("box1.coins_options.1")
        alice.post("inventory")
        assertEquals(2, total().single().readyItems)
        assertEquals(30L, total().single().readyCoins)

        tick()
        assertNull(showing(alice))
    }

    @Test
    fun theSessionOfTheBoxNeitherPlacesNorAborts() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 4)))
        val offer = place(alice, SELL, LOGS, 2, 10)
        val session = alice.open().session

        session.setUp(SELL, 1)
        session.itemId = LOGS
        session.quantity = 1
        session.price = 10
        val placed = session.confirm()
        val aborted = session.abort(0)

        assertEquals(ExchangeResult.Refused(COLLECT_ONLY), placed)
        assertEquals(ExchangeResult.Refused(COLLECT_ONLY), aborted)
        assertEquals(listOf(offer.id), total().map { it.id })
        assertEquals(OfferState.OPEN, total().single().state)
        assertEquals(2, server.held(alice.inventory, LOGS_NOTE))
    }

    @Test
    fun theBoxAndTheOffersCloseEachOther() = withScreens {
        val alice = player()
        assertTrue(ExchangeDesk.open(alice))
        val offers = alice.overlays.getOverlay(ExchangeOffersInterface::class.java)!!

        val box = alice.open()
        assertNull(alice.overlays.getOverlay(ExchangeOffersInterface::class.java))
        assertFalse(offers.session.isOpen)
        assertTrue(box.session.isOpen)

        ExchangeDesk.open(alice)
        assertNull(showing(alice))
        assertFalse(box.session.isOpen)
        assertTrue(alice.overlays.getOverlay(ExchangeOffersInterface::class.java)!!.session.isOpen)

        val second = alice.open()
        alice.overlays.closeWindows()
        assertFalse(second.session.isOpen)
    }

    @Test
    fun aBankPinIsAskedForBeforeTheBoxOpens() = withScreens {
        Bank.setOpenCheck(BankPin::mayOpenBank)
        val alice = soldSome()
        `when`(alice.isBot).thenReturn(false)
        alice.bankPin = "a saved PIN"

        ExchangeDesk.collect(alice)

        val keypad = alice.overlays.getOverlay(PinEntryInterface::class.java)!!
        assertNull(showing(alice))
        assertFalse(messages().contains(BANK_PIN.message))

        val pins = mock(BankPinCredential::class.java)
        `when`(pins.matches(anyLong(), anyString(), anyString())).thenReturn(true)
        mockStatic(BankPinCredential::class.java).use { credential ->
            credential.`when`<BankPinCredential> { BankPinCredential.get() }.thenReturn(pins)
            repeat(BankPin.LENGTH) { keypad.press(alice, PinEntryInterface.BUTTONS.first) }
            BankPin.entered(alice, keypad)
        }

        assertTrue(showing(alice)!!.session.isOpen)
        assertFalse(alice.bank.isOpen)
    }

    @Test
    fun aSessionWithoutThePinCollectsNothing() = withScreens {
        val alice = soldSome()
        alice.open()
        Bank.setOpenCheck { false }

        alice.post("box1.items_options.4")
        alice.post("box1.coins_options.1")
        alice.post("inventory")
        alice.post("bank")

        assertEquals(2, total().single().readyItems)
        assertEquals(30L, total().single().readyCoins)
        assertEquals(BANK_PIN.message, messages().last())
    }

    @Test
    fun theBankerOffersTheBoxOnlyWhileThereIsOne() {
        ScriptFixtures.initialize()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            val script = Class.forName("engine.bank.OpenBank").getConstructor(Array<String>::class.java)
                .newInstance(emptyArray<String>() as Any)
            val openDialogue = script.javaClass.getMethod("openDialogue", Player::class.java, Int::class.java)
            fun options(): List<String> {
                val alice = player()
                val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
                doReturn(dialogue).`when`(alice).newDialogue()
                openDialogue.invoke(script, alice, 494)
                val call = mockingDetails(dialogue).invocations.single { it.method.name == "options" }
                return call.arguments.filterIsInstance<String>()
            }

            assertFalse(ExchangeDesk.COLLECT_OPTION in options(), "the published cache has no box")
            withScreens { assertEquals(ExchangeDesk.COLLECT_OPTION, options()[2]) }
        } finally {
            scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            scriptListeners.subList(firstListener, scriptListeners.size).clear()
        }
    }

    /** The names of the options of the menu that [open] leads the player to. */
    private fun menu(open: (Bot) -> Unit): List<String> {
        val alice = player("menu")
        val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
        doReturn(dialogue).`when`(alice).newDialogue()
        open(alice)
        val call = mockingDetails(dialogue).invocations.single { it.method.name == "options" }
        val name = DialogueQueueBuilder.DialogueOption::class.java.getDeclaredField("name")
            .apply { isAccessible = true }
        return (call.arguments.single() as List<*>).map { name.get(it) as String }
    }

    /** Loads a script and returns what a first click on the NPC with [npcId] does, while the script is loaded. */
    private fun talkingTo(script: String, npcId: Int, check: (talk: (Bot) -> Unit) -> Unit) {
        ScriptFixtures.initialize()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            Class.forName(script).getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            val added = scriptMatchers.drop(firstMatcher).toSet()
            val npc = mock(Npc::class.java)
            `when`(npc.id).thenReturn(npcId)
            val listener = actions(Matcher.ALL.getValue(NpcFirstClickEvent::class))[npcId].single { it in added }
            check { listener.apply(NpcFirstClickEvent(it, npc)) }
        } finally {
            val added = scriptMatchers.drop(firstMatcher).toSet()
            Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
            scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            scriptListeners.subList(firstListener, scriptListeners.size).clear()
        }
    }

    /** Checks that the menu that [talk] leads to has the box exactly while the cache has it. */
    private fun offersTheBoxOnlyWhileThereIsOne(talk: (Bot) -> Unit, others: List<String>, place: Int) {
        assertEquals(others, menu(talk), "the published cache has no box")
        withScreens {
            assertEquals(others.toMutableList().apply { add(place, ExchangeDesk.COLLECT_OPTION) }, menu(talk))
        }
    }

    @Test
    fun fadliOffersTheBoxOnlyWhileThereIsOne() = talkingTo("game.npc.spawn.duelArena.Fadli", 958) { talk ->
        offersTheBoxOnlyWhileThereIsOne(talk, listOf("What do you do?", "What is this place?",
            "I'd like to access my bank, please.", "Do you watch any matches?"), 3)
    }

    @Test
    fun theTzHaarBankerOffersTheBoxOnlyWhileThereIsOne() =
        talkingTo("game.npc.spawn.tzhaar.TzhaarKetZuh", 2619) { talk ->
            offersTheBoxOnlyWhileThereIsOne(talk,
                listOf("I'd like to access my bank account, please.", "What did you call me?"), 1)
        }

    @Test
    fun gundaiOffersTheBoxOnlyWhileThereIsOne() {
        ScriptFixtures.initialize()
        offersTheBoxOnlyWhileThereIsOne(MageArenaDialogue::gundai,
            listOf("Cool, I'd like to access my bank account please.", "Well, now I know."), 1)
    }

    @Test
    fun withoutTheScreenTheBankSaysThatTheExchangeIsNotOpen() {
        val alice = player()

        ExchangeDesk.collect(alice)

        assertEquals(listOf(ExchangeDesk.NOT_OPEN), messages())
        assertNull(showing(alice))
    }
}
