package engine.exchange

import engine.exchange.ExchangeRefusal.BANK_PIN
import engine.exchange.ExchangeRefusal.INVENTORY_FULL
import engine.exchange.ExchangeRefusal.NOTHING_READY
import engine.exchange.ExchangeRefusal.NOT_LISTED
import engine.exchange.ExchangeRefusal.PRICE
import engine.exchange.ExchangeRefusal.QUANTITY
import engine.exchange.ExchangeRefusal.TOO_EXPENSIVE
import engine.exchange.ExchangeRefusal.UNAVAILABLE
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.Items.WHIP_NOTE
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import com.google.gson.JsonParser
import engine.bot.coordinator.skill.ScriptFixtures
import game.obj.crossings.ImportedObjects
import io.luna.game.event.Event
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcFirstClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcSecondClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcThirdClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectFirstClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectThirdClickEvent
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.`object`.GameObject
import io.luna.game.persistence.BankPinCredential
import io.luna.util.parser.impl.ImportedNpcs
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import java.nio.file.Files
import java.util.function.Consumer
import game.content.bankPin.BankPin
import game.content.bankPin.PinEntryInterface
import game.content.bankPin.bankPin
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.task.Task
import io.luna.net.msg.GameMessageWriter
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
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doCallRealMethod
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * The eight offer slots: what they send, and what their clicks do. The widgets are read from the packets by their names
 * in `imported_widgets.json`, so no cache with the screen is needed.
 *
 * @author cbartram
 */
internal class ExchangeOffersInterfaceTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun items() {
            Items.initialize()
            if (WidgetDefinition.ALL.get(PinEntryInterface.ID).isEmpty) {
                val keypad = mock(WidgetDefinition::class.java)
                `when`(keypad.id()).thenReturn(PinEntryInterface.ID)
                WidgetDefinition.ALL.storeDefinition(keypad)
            }
            // Opening a window looks its definition up. The published cache has none of the screen.
            for (window in listOf("exchange_offers", "collection_box").map(ImportedWidgets::id)) {
                if (WidgetDefinition.ALL.lookupAll { it.id() == window }.isEmpty()) {
                    WidgetDefinition.ALL.storeDefinition(WidgetDefinition(window, -1,
                        WidgetDefinition.WidgetType.CONTAINER, emptyArray(), emptyArray(), false, emptyArray(), "",
                        "", -1, -1, 0, 0))
                }
            }
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    /** What each account was sent since it was last cleared. */
    private val sent = HashMap<String, MutableList<GameMessageWriter>>()

    private val tasks = ArrayList<Task>()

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

    private fun open(bot: Bot): ExchangeOffersInterface {
        val screen = ExchangeOffersInterface(server.service.open(bot))
        bot.overlays.open(screen)
        return screen
    }

    private fun showing(bot: Bot) = bot.overlays.getOverlay(ExchangeOffersInterface::class.java)

    /** A game tick for the screens. */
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

    private fun id(name: String) = ImportedWidgets.id("exchange_offers.$name")

    private fun fields(message: Any) = message.javaClass.declaredFields
        .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .onEach { it.isAccessible = true }
        .associate { it.name to it.get(message) }

    private fun texts(name: String) = sent.getValue(name).filterIsInstance<WidgetTextMessageWriter>()
        .map { fields(it).values.toList() }
        .associate { values -> values.first { it is Int } as Int to values.first { it !is Int }.toString() }

    private fun positions(name: String) = sent.getValue(name).filterIsInstance<WidgetPositionMessageWriter>()
        .map { fields(it).values.map { value -> value as Int } }
        .associate { it[0] to it[1] }

    private fun hidden(name: String) = sent.getValue(name).filterIsInstance<WidgetVisibilityMessageWriter>()
        .map { fields(it).values.toList() }
        .associate { values -> values.first { it is Int } as Int to values.first { it is Boolean } as Boolean }

    /** How many pixels of each colour a slot's bar was last sent. */
    private fun bar(name: String, slot: Int) = listOf("orange", "green", "red")
        .map { positions(name)[id("slot$slot.bar.$it")] }

    private fun optionHidden(name: String, slot: Int, option: Int) =
        hidden(name)[id("slot$slot.options.$option.layer")]

    private fun messages(name: String) = server.messages.filter { it.first == name }.map { it.second }

    @Test
    fun openingSendsEverySlot() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 3)))
        place(alice, SELL, LOGS, 2, 1)
        open(alice)

        assertEquals(true, hidden("alice")[id("slot1.empty")])
        assertEquals(false, hidden("alice")[id("slot1.offer")])
        for (slot in 2..8) {
            assertEquals(false, hidden("alice")[id("slot$slot.empty")], "slot $slot")
            assertEquals(true, hidden("alice")[id("slot$slot.offer")], "slot $slot")
        }
        assertEquals("Sell", texts("alice")[id("slot1.type")])
        assertEquals("1 coin", texts("alice")[id("slot1.price")])
        assertEquals(listOf(0, 0, 0), bar("alice", 1))
        assertEquals(false, optionHidden("alice", 1, 1))
        assertEquals(false, optionHidden("alice", 1, 2))
    }

    @Test
    fun anOfferThatFillsFinishesAndIsAbortedChangesOnTheScreen() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 20)))
        val bob = player("bob", listOf(Item(COINS, 10_000)))
        place(alice, SELL, LOGS, 4, 1_500)
        place(alice, SELL, LOGS, 10, 5_000)
        open(alice)
        sent.getValue("alice").clear()

        tick()
        assertEquals(emptyList<Any>(), sent.getValue("alice"), "nothing changed")

        place(bob, BUY, LOGS, 1, 1_500)
        tick()
        assertEquals(listOf(26, 0, 0), bar("alice", 1))
        assertEquals(3, sent.getValue("alice").filterIsInstance<WidgetPositionMessageWriter>().size)
        assertTrue(texts("alice").isEmpty(), "the texts did not change")

        sent.getValue("alice").clear()
        place(bob, BUY, LOGS, 3, 1_500)
        tick()
        assertEquals(listOf(0, 105, 0), bar("alice", 1))
        assertEquals(true, optionHidden("alice", 1, 2))
        assertNull(bar("alice", 2)[0], "the other offer was not sent again")

        sent.getValue("alice").clear()
        showing(alice)!!.abort(1)
        assertEquals(listOf(0, 0, 105), bar("alice", 2))
        assertEquals(true, optionHidden("alice", 2, 2))
        assertEquals(ExchangeOffersInterface.ABORTED, messages("alice").takeLast(2))
    }

    @Test
    fun anOfferThatWasCollectedLeavesAnEmptySlot() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 1)))
        place(alice, SELL, LOGS, 1, 10)
        open(alice)
        showing(alice)!!.abort(0)
        sent.getValue("alice").clear()
        tick()
        showing(alice)!!.collect(toBank = false)

        assertEquals(false, hidden("alice")[id("slot1.empty")])
        assertEquals(true, hidden("alice")[id("slot1.offer")])
        assertEquals(1, server.held(alice.inventory, LOGS))
    }

    @Test
    fun aClickOnASlotWhoseOfferChangedDoesNothing() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        place(alice, SELL, LOGS, 1, 10)
        val screen = open(alice)
        val session = screen.session
        session.abort(0)
        server.settle()
        session.collect(0)
        server.settle()
        // Another offer is in the slot before the screen has looked again.
        session.setUp(SELL, 0)
        session.itemId = LOGS
        session.quantity = 1
        session.price = 20
        val next = (session.confirm() as ExchangeResult.Placed).offer
        val before = messages("alice")

        screen.abort(0)

        assertEquals(OfferState.OPEN, server.service.offer(next.id)!!.state)
        assertEquals(before, messages("alice"))
        assertEquals("20 coins", texts("alice")[id("slot1.price")])
        screen.abort(0)
        assertEquals(OfferState.ABORTED, server.service.offer(next.id)!!.state)
    }

    @Test
    fun clicksOnAnEmptySlotOrAUsedOneLookAtTheOffer() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        val screen = open(alice)
        screen.view(3)
        screen.abort(3)
        assertEquals(emptyList<String>(), messages("alice"))

        screen.create(3, SELL)
        assertTrue(screen.detail.isShown)
        assertEquals(SELL to 3, screen.session.type to screen.session.slot)
        screen.detail.back()

        screen.session.setUp(SELL, 3)
        screen.session.itemId = LOGS
        screen.session.quantity = 1
        screen.session.price = 10
        screen.session.confirm()
        screen.create(3, BUY)
        assertFalse(screen.detail.isShown, "a bag of a used slot does nothing")
        screen.view(3)
        assertTrue(screen.detail.isShown)
    }

    @Test
    fun walkingAwayEndsTheSessionAndClosesTheScreen() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        val offer = place(alice, SELL, LOGS, 1, 10)
        val screen = open(alice)
        `when`(alice.position).thenReturn(io.luna.game.model.Position(3165, 3485))

        screen.abort(0)
        screen.collect(toBank = false)
        screen.repeat()
        screen.create(1, BUY)
        assertEquals(OfferState.OPEN, server.service.offer(offer.id)!!.state)
        assertEquals(emptyList<String>(), messages("alice"))

        tick()
        assertNull(showing(alice))
    }

    @Test
    fun anotherWindowEndsTheSession() {
        val alice = player()
        val screen = open(alice)
        alice.overlays.closeWindows()

        assertFalse(screen.session.isOpen)
        tick()
        assertEquals(emptyList<String>(), messages("alice"))
    }

    @Test
    fun openingAgainKeepsTheNewSession() {
        val alice = player()
        val first = open(alice)
        val second = open(alice)

        assertFalse(first.session.isOpen)
        assertTrue(second.session.isOpen)
    }

    @Test
    fun collectingTakesWhatFitsAndGoesOnWithTheNextOffer() {
        // One free slot is left for the whips of the first offer and the coins of the second.
        val alice = player(inventory = listOf(Item(COINS, 100), Item(WHIP_NOTE, 1)) + List(24) { Item(WHIP) })
        val bob = player("bob", listOf(Item(COINS, 10_000), Item(WHIP_NOTE, 5), Item(LOGS_NOTE, 5)))
        place(alice, BUY, LOGS, 5, 10)
        place(alice, SELL, WHIP, 1, 500)
        place(bob, SELL, LOGS, 5, 10)
        place(bob, BUY, WHIP, 1, 500)
        check(alice.inventory.add(Item(WHIP)))
        check(alice.inventory.add(Item(WHIP)))
        check(alice.inventory.add(Item(WHIP)))
        val before = server.totals()

        // The logs cannot go in. The coins of the sale go onto the coins that are there.
        val results = server.service.open(alice).collectAll()
        server.settle()

        assertEquals(2, results.size)
        assertEquals(listOf(INVENTORY_FULL.message), messages("alice").takeLast(1))
        assertEquals(550, server.held(alice.inventory, COINS))
        assertEquals(5, server.service.offers().single { it.account == "alice" }.readyItems)
        assertEquals(before, server.totals())

        val banked = server.service.open(alice).collectAll(toBank = true)
        server.settle()
        assertEquals(1, banked.size)
        assertEquals(5, server.held(alice.bank, LOGS))
        assertEquals(before, server.totals())
        server.service.open(alice).collectAll()
        assertEquals(NOTHING_READY.message, messages("alice").last())
    }

    @Test
    fun collectingSkipsAnOfferThatIsNotOnTheDiskYet() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        place(alice, SELL, LOGS, 1, 10)
        place(alice, SELL, LOGS, 1, 10)
        val session = server.service.open(alice)
        session.abort(0)
        server.settle()
        session.abort(1)

        val results = session.collectAll()

        assertEquals(1, results.count { it is ExchangeResult.Collected })
        assertEquals(UNAVAILABLE.message, messages("alice").last())
        server.settle()
        assertEquals(1, server.held(alice.inventory, LOGS))
        assertEquals(1, server.service.offers().size)
    }

    @Test
    fun aBankPinIsAskedForOnceAndLeadsBackToTheSlots() {
        Bank.setOpenCheck(BankPin::mayOpenBank)
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 2)))
        place(alice, SELL, LOGS, 1, 10)
        place(alice, SELL, LOGS, 1, 10)
        val screen = open(alice)
        screen.abort(0)
        screen.abort(1)
        server.settle()
        `when`(alice.isBot).thenReturn(false)
        alice.bankPin = "a saved PIN"
        sent.getValue("alice").clear()

        screen.collect(toBank = false)

        val keypad = alice.overlays.getOverlay(PinEntryInterface::class.java)!!
        assertFalse(screen.session.isOpen)
        assertEquals(1, messages("alice").count { it == BANK_PIN.message })
        assertEquals(0, server.held(alice.inventory, LOGS))

        val pins = mock(BankPinCredential::class.java)
        `when`(pins.matches(anyLong(), anyString(), anyString())).thenReturn(true)
        mockStatic(BankPinCredential::class.java).use { credential ->
            credential.`when`<BankPinCredential> { BankPinCredential.get() }.thenReturn(pins)
            withScreenInCache {
                repeat(BankPin.LENGTH) { keypad.press(alice, PinEntryInterface.BUTTONS.first) }
                BankPin.entered(alice, keypad)
            }
        }

        val back = showing(alice)!!
        assertTrue(back !== screen && back.session.isOpen)
        assertNull(alice.overlays.getOverlay(PinEntryInterface::class.java))
        assertFalse(alice.bank.isOpen)
        back.collect(toBank = false)
        server.settle()
        assertEquals(2, server.held(alice.inventory, LOGS))
    }

    /** Runs [action] as with a cache that has the screens, which the published one does not. */
    private fun <T> withScreenInCache(action: () -> T): T =
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(CollectionBoxInterface.SCREEN) }.thenReturn(true)
            action()
        }

    /** Loads a script, runs [check] while its handlers are registered, and removes them again. */
    private fun withScript(name: String, check: (added: Set<EventMatcherListener<*>>) -> Unit) {
        ScriptFixtures.initialize()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            Class.forName(name).getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            check(scriptMatchers.drop(firstMatcher).toSet())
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

    /** Hands an event to the one listener of the script for it. */
    private fun post(added: Set<EventMatcherListener<*>>, id: Int, event: Event) =
        actions(Matcher.ALL.getValue(event.javaClass.kotlin))[id].single { it in added }.apply(event)

    @Test
    fun everyButtonOfTheSlotsReachesItsAction() = withScreenInCache {
        withScript("engine.exchange.ExchangeScreens") { added ->
            val screen = mock(ExchangeOffersInterface::class.java)
            val plr = mock(Player::class.java, RETURNS_DEEP_STUBS)
            val overlays = mock(AbstractOverlaySet::class.java)
            `when`(plr.overlays).thenReturn(overlays)
            `when`(overlays.getOverlay(ExchangeOffersInterface::class.java)).thenReturn(screen)
            val session = mock(ExchangeSession::class.java)
            `when`(session.player).thenReturn(plr)
            `when`(screen.session).thenReturn(session)

            fun click(name: String, expected: ExchangeOffersInterface.() -> Unit) {
                clearInvocations(screen)
                post(added, id(name), ButtonClickEvent(plr, id(name)))
                verify(screen).expected()
            }
            for (slot in 0..7) {
                val name = "slot${slot + 1}"
                click("$name.buy") { create(slot, BUY) }
                click("$name.sell") { create(slot, SELL) }
                click("$name.options.1") { view(slot) }
                click("$name.options.2") { abort(slot) }
            }
            click("collect_options.1") { collect(toBank = false) }
            click("collect_options.2") { collect(toBank = true) }
            click("repeat") { repeat() }
            click("history") { history() }
        }
    }

    @Test
    fun theClerkAndTheBoothLeadToTheSlots() = withScreenInCache {
        withScript("game.npc.spawn.varrock.GrandExchangeClerks") { added ->
            val alice = player()
            val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
            doReturn(dialogue).`when`(alice).newDialogue()
            val clerk = ImportedNpcs.npc(2148)
            val npc = mock(Npc::class.java)
            `when`(npc.id).thenReturn(clerk)
            val booth = mock(GameObject::class.java)
            `when`(booth.id).thenReturn(ImportedObjects.number(10061))

            fun opensTheSlots(open: () -> Unit) {
                alice.overlays.closeWindows()
                open()
                assertTrue(showing(alice)!!.session.isOpen)
            }
            opensTheSlots { post(added, clerk, NpcSecondClickEvent(alice, npc)) }
            opensTheSlots { post(added, booth.id, ObjectFirstClickEvent(alice, booth)) }
            opensTheSlots {
                post(added, clerk, NpcFirstClickEvent(alice, npc))
                val trade = ArgumentCaptor.forClass(Consumer::class.java) as ArgumentCaptor<Consumer<Player>>
                verify(dialogue).options(anyString(), any(), eq("I'd like to set up trade offers please."),
                    trade.capture(), anyString(), any())
                trade.value.accept(alice)
            }

            post(added, clerk, NpcThirdClickEvent(alice, npc))
            verify(dialogue).npc(clerk, ExchangeOfferScreen.NOT_READY)
            alice.overlays.closeWindows()
            post(added, booth.id, ObjectThirdClickEvent(alice, booth))
            assertTrue(alice.overlays.getOverlay(CollectionBoxInterface::class.java)!!.session.isOpen)
        }
    }

    @Test
    fun aSavedOfferThatCannotBePlacedIsNotRepeated() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        val untradeable = 6570
        for ((saved, refusal) in listOf(
            "SELL 999999 5 10" to NOT_LISTED, "BUY -1 5 10" to NOT_LISTED, "BUY $untradeable 5 10" to NOT_LISTED,
            "BUY $COINS 5 10" to NOT_LISTED, "SELL $LOGS -5 10" to QUANTITY, "BUY $LOGS 0 10" to QUANTITY,
            "BUY $LOGS 5 0" to PRICE, "BUY $LOGS 100000 100000" to TOO_EXPENSIVE,
        )) {
            alice.lastOffer = saved
            server.messages.clear()
            open(alice).repeat()
            assertEquals(listOf(refusal.message), messages("alice"), saved)
        }
    }

    @Test
    fun everyListedNameFitsItsSlot() {
        val names = Files.newBufferedReader(Path.of("data/dumps/items.json")).use { reader ->
            JsonParser.parseReader(reader).asJsonArray.map { it.asJsonObject }
                .associate { it.get("id").asInt to it.get("name").asString }
        }
        val list = Files.readString(Path.of("data/game/def/items/exchange.jsonc"))
        val ids = Regex("\"id\": (\\d+)").findAll(list).map { it.groupValues[1].toInt() }.toList()
        assertTrue(ids.size > 1_900, "${ids.size} items")
        for (id in ids) {
            val name = names.getValue(id)
            val lines = SmallFont.wrap(name, 65).split("\\n")
            assertTrue(lines.size <= 3 && lines.all { SmallFont.width(it) <= 65 }, "$name: $lines")
            assertEquals(name.filterNot { it == ' ' || it == '-' },
                lines.joinToString("").filterNot { it == ' ' || it == '-' }, name)
        }
    }

    @Test
    fun repeatingSetsUpTheLastOfferWithWhatIsLeftToSell() {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 8)))
        open(alice).repeat()
        assertEquals(ExchangeOffersInterface.NO_LAST_OFFER, messages("alice").last())
        assertNull(alice.lastExchangeOffer())

        place(alice, SELL, LOGS, 5, 70)
        assertEquals(LastOffer(SELL, LOGS, 5, 70), alice.lastExchangeOffer())
        val again = open(alice)
        again.repeat()
        // Of the 5 that were sold, 3 are left.
        assertEquals(listOf(LOGS, 3, 70),
            listOf(again.session.itemId, again.session.quantity, again.session.price))
        assertTrue(again.detail.isShown)

        place(alice, SELL, LOGS, 3, 70)
        open(alice).repeat()
        assertEquals(ExchangeRefusal.NOT_ENOUGH_ITEMS.message, messages("alice").last())
        repeat(6) {
            check(alice.inventory.add(Item(LOGS)))
            place(alice, SELL, LOGS, 1, 70)
        }
        open(alice).repeat()
        assertEquals(ExchangeRefusal.NO_FREE_SLOT.message, messages("alice").last())
    }

    @Test
    fun namesAreBrokenIntoLinesAsOnTheOldScreen() {
        assertEquals("Magic leaves", SmallFont.wrap("Magic leaves", 65))
        assertEquals("Infernal\\nashes", SmallFont.wrap("Infernal ashes", 65))
        assertEquals("Bucket of\\nwater", SmallFont.wrap("Bucket of water", 65))
        assertEquals("Superanti-\\npoison(3)", SmallFont.wrap("Superantipoison(3)", 65))
        assertEquals("Janger-\\nberries", SmallFont.wrap("Jangerberries", 65))
        assertEquals("Cabbages\\n(10)", SmallFont.wrap("Cabbages(10)", 65))
    }
}
