package engine.exchange

import engine.exchange.Items.FEATHER
import java.util.OptionalInt
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.def.ChargedWeaponDefinition
import com.google.common.collect.ImmutableSet
import com.google.common.collect.ImmutableList
import api.item.charge.ChargedWeapons
import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangeRefusal.COINS as NO_COINS
import engine.exchange.ExchangeRefusal.HAS_OWN_DATA
import engine.exchange.ExchangeRefusal.INCOMPLETE
import engine.exchange.ExchangeRefusal.NOT_ENOUGH_COINS
import engine.exchange.ExchangeRefusal.NOT_ENOUGH_ITEMS
import engine.exchange.ExchangeRefusal.NOT_LISTED
import engine.exchange.ExchangeRefusal.NO_FREE_SLOT
import engine.exchange.ExchangeRefusal.PRICE
import engine.exchange.ExchangeRefusal.QUANTITY
import engine.exchange.ExchangeRefusal.TOO_EXPENSIVE
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import game.content.bankPin.BankPin
import game.content.bankPin.PinEntryInterface
import game.content.bankPin.bankPin
import io.luna.game.event.Event
import io.luna.game.event.EventListener
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.event.impl.WidgetItemClickEvent.WidgetItemFirstClickEvent
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.mob.varp.Varp
import io.luna.game.model.def.VarpDefinition
import io.luna.net.msg.out.NumberInputMessageWriter
import io.luna.net.msg.out.VarpMessageWriter
import io.luna.game.persistence.BankPinCredential
import io.luna.game.task.Task
import io.luna.net.client.ClientInterfaceState
import io.luna.net.client.ClientPacketValidator
import io.luna.net.msg.out.InventoryOverlayMessageWriter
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
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doCallRealMethod
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * Setting up an offer and looking at one. Every button is clicked through the handlers that the script registers, and the
 * widgets are read from the packets by their names in `imported_widgets.json`, so no cache with the screens is needed.
 *
 * @author cbartram
 */
internal class ExchangeOfferDetailTest {

    companion object {

        private const val MAX = Int.MAX_VALUE

        /** Stand in for the two windows of the client, so that no other test's definitions are in the way. */
        private const val CLIENT_WINDOW = 31_000
        private const val CLIENT_SIDE = 31_001

        /** The buttons of the layer that sets an offer up, apart from those of the own percentages. */
        private val SETUP = listOf("quantity_minus", "quantity_plus", "price_minus", "price_plus", "quantity_1",
            "quantity_10", "quantity_100", "quantity_more", "quantity_type", "price_down", "price_guide",
            "price_type", "price_up")

        @JvmStatic
        @BeforeAll
        fun items() {
            Items.initialize()
            if (VarpDefinition.ALL.get(ExchangeOfferDetail.ITEM_SEARCH_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(ExchangeOfferDetail.ITEM_SEARCH_VARP, 0))
            }
            if (WidgetDefinition.ALL.get(PinEntryInterface.ID).isEmpty) {
                val keypad = mock(WidgetDefinition::class.java)
                `when`(keypad.id()).thenReturn(PinEntryInterface.ID)
                WidgetDefinition.ALL.storeDefinition(keypad)
            }
            val window = ImportedWidgets.id("exchange_offers")
            if (WidgetDefinition.ALL.lookupAll { it.id() == window }.isEmpty()) {
                WidgetDefinition.ALL.storeDefinition(WidgetDefinition(window, -1, WidgetDefinition.WidgetType.CONTAINER,
                    emptyArray(), emptyArray(), false, emptyArray(), "", "", -1, -1, 0, 0))
            }
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()

        /** The advance of each character of the bold font of the client, from the space to the tilde. */
        private val BOLD = intArrayOf(
            4, 4, 7, 14, 9, 12, 12, 4, 5, 5, 10, 8, 4, 8, 4, 7, 9, 7, 9, 8, 8, 8, 9, 7, 9, 9, 4, 5, 7, 9, 7, 9,
            14, 9, 8, 8, 8, 7, 7, 9, 8, 6, 8, 8, 7, 10, 9, 9, 8, 9, 8, 8, 6, 9, 8, 10, 8, 8, 8, 6, 7, 6, 9, 10,
            5, 8, 8, 7, 8, 8, 7, 8, 8, 4, 7, 7, 4, 10, 8, 8, 8, 8, 6, 8, 6, 8, 8, 9, 8, 8, 8, 6, 4, 6, 12)

        private fun boldWidth(text: String) = text.sumOf { BOLD.getOrElse(it - ' ') { 8 } }
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    /** What each account was sent since it was last cleared. */
    private val sent = HashMap<String, MutableList<GameMessageWriter>>()

    private val tasks = ArrayList<Task>()

    /** The guide prices, and 100 coins for every other item. */
    private val guides = HashMap<Int, Long>()

    private lateinit var clicks: Set<EventMatcherListener<*>>
    private lateinit var listeners: List<EventListener<*>>

    @BeforeEach
    fun start() {
        server = ExchangeWorld(folder)
        doAnswer { tasks.add(it.getArgument(0)) }.`when`(server.world).schedule(any())
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.peekPrice(anyInt())).thenAnswer { guides[it.getArgument<Int>(0)] ?: 100L }
        `when`(server.world.economy).thenReturn(economy)
    }

    @AfterEach
    fun openBank() = Bank.setOpenCheck { true }

    /** Runs [test] with the handlers of the script registered and the screens in the cache. */
    private fun withScreens(test: () -> Unit) {
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            for (screen in listOf(ExchangeOffersInterface.SCREEN, ExchangeOffersInterface.ITEMS)) {
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(screen) }.thenReturn(true)
            }
            ScriptFixtures.initialize()
            val firstMatcher = scriptMatchers.size
            val firstListener = scriptListeners.size
            try {
                Class.forName("engine.exchange.ExchangeScreens").getConstructor(Array<String>::class.java)
                    .newInstance(emptyArray<String>() as Any)
                clicks = scriptMatchers.drop(firstMatcher).toSet()
                listeners = scriptListeners.drop(firstListener)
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

    private fun id(name: String) = ImportedWidgets.id("exchange_offers.$name")

    /** Clicks the button of this name. */
    private fun Bot.click(name: String) {
        val id = id(name)
        actions(Matcher.ALL.getValue(ButtonClickEvent::class))[id].single { it in clicks }
            .apply(ButtonClickEvent(this, id))
    }

    private fun Bot.detail(name: String) = click("detail.$name")

    private fun Bot.setup(name: String) = click("detail.setup.$name")

    /** "Offer" on the item in a slot of the inventory. */
    @Suppress("UNCHECKED_CAST")
    private fun Bot.offerItem(index: Int, itemId: Int = inventory[index]?.id ?: -1) {
        val event = WidgetItemFirstClickEvent(this, index, ImportedWidgets.id("exchange_items.items"), itemId)
        listeners.filter { it.eventType == WidgetItemFirstClickEvent::class.java }
            .forEach { (it as EventListener<Event>).apply(event) }
    }

    /** Answers the number prompt that is open. */
    private fun Bot.answer(value: Int) {
        val prompt = overlays.getOverlay(NumberInput::class.java)!!
        overlays.overlayMap.values.remove(prompt)
        prompt.input(this, value)
    }

    private fun Bot.prompt() = overlays.getOverlay(NumberInput::class.java)

    private fun player(name: String = "alice", inventory: List<Item> = emptyList(),
                       bank: List<Item> = emptyList()): Bot {
        val bot = server.create(name, inventory, bank)
        val overlays = AbstractOverlaySet(bot)
        `when`(bot.overlays).thenReturn(overlays)
        `when`(bot.health).thenReturn(10)
        val queued = sent.getOrPut(name) { ArrayList() }
        doAnswer { queued.add(it.getArgument(0)) }.`when`(bot).queue(any())
        doCallRealMethod().`when`(bot).sendText(any(), anyInt())
        return bot
    }

    private fun Bot.open(): ExchangeOffersInterface {
        val screen = ExchangeOffersInterface(server.service.open(this))
        overlays.open(screen)
        return screen
    }

    private fun Bot.screen() = overlays.getOverlay(ExchangeOffersInterface::class.java)!!

    private fun Bot.session() = screen().session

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

    private fun fields(message: Any) = message.javaClass.declaredFields
        .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .onEach { it.isAccessible = true }
        .map { it.get(message) }

    /** The text that a widget was sent last. */
    private fun Bot.text(name: String) = sent.getValue(username).filterIsInstance<WidgetTextMessageWriter>()
        .map(::fields).lastOrNull { values -> values.any { it == id(name) } }
        ?.first { it !is Int }?.toString()

    private fun Bot.hidden(name: String) = sent.getValue(username).filterIsInstance<WidgetVisibilityMessageWriter>()
        .map(::fields).last { values -> values.any { it == id(name) } }.first { it is Boolean } as Boolean

    private fun Bot.items(name: String): Item? = sent.getValue(username).filterIsInstance<WidgetItemsMessageWriter>()
        .map(::fields).last { values -> values.any { it == id(name) } }
        .filterIsInstance<Collection<*>>().single().single() as Item?

    private fun Bot.moved(name: String) = sent.getValue(username).filterIsInstance<WidgetPositionMessageWriter>()
        .map(::fields).last { it[0] == id(name) }[1] as Int

    private fun messages(name: String) = server.messages.filter { it.first == name }.map { it.second }

    private fun Bot.said(text: String) = messages(username).count { it == text }

    private fun guideOf(item: Int, price: Long) {
        guides[item] = price
    }

    /** Sets up a buy offer of [item] in the first slot by its id. */
    private fun Bot.buying(item: Int = LOGS) {
        click("slot1.buy")
        answer(item)
    }

    private fun assertOffer(bot: Bot, quantity: Int, price: Int) {
        val session = bot.session()
        assertEquals(quantity to price, session.quantity to session.price)
    }

    @Test
    fun aBuyBagAsksForAnItemAndFillsInItsGuidePrice() = withScreens {
        val alice = player()
        alice.open()

        alice.click("slot3.buy")

        assertTrue(alice.hidden("slots"))
        assertFalse(alice.hidden("detail"))
        assertFalse(alice.hidden("detail.setup"))
        assertTrue(alice.hidden("detail.status"))
        assertEquals("Grand Exchange: Set up offer", alice.text("title"))
        assertEquals("Buy offer", alice.text("detail.type"))
        assertEquals(ExchangeOfferDetail.CHOOSE, alice.text("detail.name"))
        assertNull(alice.items("detail.item"))
        assertEquals(ExchangeOfferDetail.ASK_ITEM, alice.text("detail.hint"))

        guideOf(LOGS, 1_234)
        alice.answer(LOGS_NOTE)

        assertEquals("", alice.text("detail.hint"))
        assertEquals(2, alice.session().slot)
        assertEquals(LOGS, alice.session().itemId)
        assertOffer(alice, 1, 1_234)
        assertEquals(LOGS, alice.items("detail.item")!!.id)
        assertEquals("1", alice.text("detail.quantity"))
        assertEquals("1,234 coins", alice.text("detail.price"))
        assertEquals("1,234 coins", alice.text("detail.total"))
        assertEquals("1,234", alice.text("detail.guide"))
        assertEquals("+1K", alice.text("detail.setup.quantity_more_text"))
    }

    @Test
    fun aWrongItemIdIsRefused() = withScreens {
        val alice = player()
        alice.open()
        for ((id, refusal) in listOf(COINS to NO_COINS, 0 to NOT_LISTED, -5 to NOT_LISTED, MAX to NOT_LISTED)) {
            alice.buying(id)
            assertNull(alice.session().itemId)
            assertEquals(refusal.message, messages("alice").last())
            alice.detail("back")
        }
    }

    @Test
    fun theItemBoxAsksAgain() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()

        alice.detail("choose.choose")
        alice.answer(WHIP)

        assertEquals(WHIP, alice.session().itemId)
    }

    @Test
    fun everyQuantityButtonAddsOrTakesItsAmount() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()
        fun after(button: String, from: Int, to: Int) {
            alice.session().quantity = from
            alice.setup(button)
            assertOffer(alice, to, 100)
        }
        after("quantity_minus", 10, 9)
        after("quantity_minus", 1, 1)
        after("quantity_minus", MAX, MAX - 1)
        for ((button, amount) in listOf("quantity_plus" to 1, "quantity_1" to 1, "quantity_10" to 10,
            "quantity_100" to 100, "quantity_more" to 1_000)) {
            after(button, 1, 1 + amount)
            after(button, MAX, MAX)
            after(button, MAX - 1, MAX)
        }
        assertEquals("2,147,483,647", alice.text("detail.quantity"))
        assertEquals("214,748,364,700 coins", alice.text("detail.total"))
    }

    @Test
    fun everyPriceButtonStepsByAtLeastACoin() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()
        fun after(button: String, from: Int, to: Int) {
            alice.session().price = from
            alice.setup(button)
            assertOffer(alice, 1, to)
        }
        after("price_minus", 10, 9)
        after("price_minus", 1, 1)
        after("price_minus", MAX, MAX - 1)
        after("price_plus", 1, 2)
        after("price_plus", MAX, MAX)
        after("price_down", 1_000, 950)
        after("price_down", 1, 1)
        after("price_down", 2, 1)
        after("price_down", 9, 8)
        after("price_down", 30, 28)
        after("price_down", MAX, 2_040_109_465)
        after("price_up", 1_000, 1_050)
        after("price_up", 1, 2)
        after("price_up", 30, 32)
        after("price_up", MAX, MAX)
        guideOf(LOGS, 77)
        after("price_guide", MAX, 77)
        guideOf(LOGS, 0)
        after("price_guide", 5, 1)
        guideOf(LOGS, Long.MAX_VALUE)
        after("price_guide", 5, MAX)
        assertEquals("2,147,483,647 coins", alice.text("detail.price"))
    }

    @Test
    fun theOwnPercentagesAreAskedForKeptAndUsed() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()
        assertEquals("-X%", alice.text("detail.setup.price_own_down_text"))
        assertEquals("+X%", alice.text("detail.setup.price_own_up_text"))

        // Without one, the left click asks for it and changes nothing.
        alice.setup("price_own_down_options.1")
        for (wrong in listOf(0, -1, 101, MAX)) {
            alice.answer(wrong)
            assertOffer(alice, 1, 100)
            alice.setup("price_own_down_options.1")
        }
        alice.answer(10)
        assertEquals("-10%", alice.text("detail.setup.price_own_down_text"))
        assertOffer(alice, 1, 100)
        alice.setup("price_own_down_options.1")
        assertOffer(alice, 1, 90)

        alice.setup("price_own_up_options.2")
        alice.answer(50)
        alice.setup("price_own_up_options.1")
        assertOffer(alice, 1, 135)
        assertEquals(10, alice.exchangeLowerPercent)
        assertEquals(50, alice.exchangeRaisePercent)

        alice.setup("price_own_down_options.2")
        alice.answer(100)
        alice.setup("price_own_down_options.1")
        assertOffer(alice, 1, 1)
        alice.session().price = MAX
        alice.setup("price_own_up_options.1")
        assertOffer(alice, 1, MAX)
    }

    @Test
    fun typedQuantitiesAndPricesHaveToBeAtLeastOne() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()
        for (wrong in listOf(0, -7)) {
            alice.setup("quantity_type")
            alice.answer(wrong)
            alice.setup("price_type")
            alice.answer(wrong)
            assertOffer(alice, 1, 100)
        }
        assertEquals(2, alice.said(QUANTITY.message))
        assertEquals(2, alice.said(PRICE.message))

        alice.setup("quantity_type")
        alice.answer(MAX)
        alice.setup("price_type")
        alice.answer(MAX)
        assertOffer(alice, MAX, MAX)
        assertEquals("4,611,686,014,132,420,609 coins", alice.text("detail.total"))
        alice.click("detail.confirm.confirm")
        assertEquals(TOO_EXPENSIVE.message, messages("alice").last())
        assertTrue(server.service.offersOf("alice").isEmpty())
    }

    @Test
    fun whileNoNewOffersAreTakenNoneIsSetUp() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        val screen = alice.overlays.getOverlay(ExchangeOffersInterface::class.java)!!
        server.service.isEnabled = false

        screen.create(0, BUY)
        screen.create(0, SELL)
        alice.offerItem(0)
        screen.detail.fill(0, SELL, LOGS, 10, 1)

        assertFalse(screen.detail.isShown)
        assertNull(screen.session.type)
        assertEquals(List(4) { ExchangeRefusal.CLOSED.message }, messages("alice"))
    }

    @Test
    fun aPromptThatIsAnsweredTooLateDoesNothing() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        alice.buying()

        // Another offer.
        alice.setup("quantity_type")
        val old = alice.prompt()!!
        alice.offerItem(0)
        old.input(alice, 3)
        assertEquals(5, alice.session().quantity)

        // Back at the slots, and at a new offer.
        alice.setup("price_type")
        val price = alice.prompt()!!
        alice.detail("back")
        price.input(alice, 3)
        assertNull(alice.session().itemId)
        alice.buying()
        price.input(alice, 3)
        assertOffer(alice, 1, 100)

        // A screen that was closed, and one that was walked away from.
        alice.setup("price_type")
        val last = alice.prompt()!!
        val session = alice.session()
        alice.overlays.closeWindows()
        last.input(alice, 3)
        assertEquals(100, session.price)
        alice.open()
        alice.buying()
        alice.setup("price_type")
        val walked = alice.prompt()!!
        val elsewhere = alice.position.translate(1, 0)
        `when`(alice.position).thenReturn(elsewhere)
        walked.input(alice, 3)
        assertEquals(100, alice.session().price)
    }

    @Test
    fun offeringAnItemSetsUpItsSale() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5), Item(LOGS), Item(COINS, 9), Item(1), Item(WHIP)))
        alice.open()
        guideOf(LOGS, 40)

        alice.offerItem(0)

        assertEquals("Sell offer", alice.text("detail.type"))
        assertEquals(0, alice.session().slot)
        assertEquals(LOGS, alice.session().itemId)
        assertOffer(alice, 6, 40)
        assertEquals("All", alice.text("detail.setup.quantity_more_text"))
        assertEquals("240 coins", alice.text("detail.total"))

        alice.session().quantity = 1
        alice.setup("quantity_more")
        assertOffer(alice, 6, 40)

        // Another item takes its place in the same slot.
        alice.offerItem(4)
        assertEquals(WHIP to 0, alice.session().itemId to alice.session().slot)

        alice.offerItem(2)
        assertEquals(NO_COINS.message, messages("alice").last())
        // A toolkit is nothing that the exchange takes.
        alice.offerItem(3)
        assertEquals(NOT_LISTED.message, messages("alice").last())
        assertEquals(WHIP, alice.session().itemId)
    }

    @Test
    fun anItemThatIsNotThereIsNotOffered() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()

        alice.offerItem(0, WHIP)
        alice.offerItem(27, LOGS_NOTE)
        alice.offerItem(28, LOGS_NOTE)
        alice.offerItem(-1, LOGS_NOTE)

        assertFalse(alice.screen().detail.isShown)
    }

    @Test
    fun offeringAnItemWithoutAFreeSlotSaysSo() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 20)))
        repeat(8) { place(alice, SELL, LOGS, 1, 10) }
        alice.open()

        alice.offerItem(0)

        assertEquals(NO_FREE_SLOT.message, messages("alice").last())
        assertFalse(alice.screen().detail.isShown)
    }

    @Test
    fun theButtonsOfAnOfferWithoutAnItemDoNothing() = withScreens {
        val alice = player()
        alice.open()
        alice.click("slot1.sell")
        for (button in listOf("quantity_plus", "quantity_more", "price_plus", "price_up", "price_guide",
            "quantity_type", "price_type", "price_own_up_options.1", "price_own_down_options.2")) {
            alice.setup(button)
        }
        assertOffer(alice, 0, 0)
        assertNull(alice.prompt())

        alice.click("detail.confirm.confirm")

        assertEquals(INCOMPLETE.message, messages("alice").last())
    }

    @Test
    fun hiddenButtonsDoNothing() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        for (button in listOf("back", "setup.quantity_plus", "confirm.confirm", "warning.yes", "status.abort",
            "status.items_options.1", "choose.choose")) {
            alice.detail(button)
        }
        assertFalse(alice.screen().detail.isShown)
        assertNull(alice.prompt())
        assertTrue(messages("alice").isEmpty())

        alice.offerItem(0)
        for (button in listOf("slot2.buy", "slot2.sell", "repeat", "collect_options.1")) alice.click(button)
        assertEquals(0 to SELL, alice.session().slot to alice.session().type)
        assertNull(alice.prompt())
    }

    @Test
    fun confirmPlacesWhatIsSetUpAndShowsTheSlots() = withScreens {
        val alice = player(inventory = listOf(Item(COINS, 2_000)))
        alice.open()
        alice.click("slot4.buy")
        alice.answer(LOGS)
        alice.setup("quantity_10")

        alice.click("detail.confirm.confirm")

        val offer = server.service.offersOf("alice").single()
        assertEquals(listOf(3, 11, 100), listOf(offer.slot, offer.quantity, offer.price))
        assertEquals(900, server.held(alice.inventory, COINS))
        assertFalse(alice.hidden("slots"))
        assertTrue(alice.hidden("detail"))
        assertEquals("Grand Exchange", alice.text("title"))
    }

    @Test
    fun anOfferThatCanNotBePaidIsRefused() = withScreens {
        val alice = player(inventory = listOf(Item(COINS, 99)))
        alice.open()
        alice.buying()

        alice.click("detail.confirm.confirm")

        assertEquals(NOT_ENOUGH_COINS.message, messages("alice").last())
        assertTrue(server.service.offersOf("alice").isEmpty())
        assertEquals(99, server.held(alice.inventory, COINS))
        assertTrue(alice.screen().detail.isShown)
    }

    @Test
    fun itemsThatAreGoneAreNotOffered() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        alice.offerItem(0)
        assertOffer(alice, 5, 100)

        alice.inventory.set(0, Item(LOGS_NOTE, 4))
        alice.click("detail.confirm.confirm")

        assertEquals(NOT_ENOUGH_ITEMS.message, messages("alice").last())
        assertTrue(server.service.offersOf("alice").isEmpty())
        assertEquals(4, server.held(alice.inventory, LOGS_NOTE))
    }

    @Test
    fun aVeryLowSaleIsAskedAboutOnce() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        guideOf(LOGS, 1_000)
        alice.offerItem(0)
        alice.session().price = 99

        alice.click("detail.confirm.confirm")

        assertTrue(server.service.offersOf("alice").isEmpty())
        assertFalse(alice.hidden("detail.warning"))
        assertTrue(alice.hidden("detail.confirm"))
        // A second click on where "Confirm" was does nothing.
        alice.click("detail.confirm.confirm")
        assertTrue(server.service.offersOf("alice").isEmpty())

        alice.click("detail.warning.no")
        assertFalse(alice.hidden("detail.confirm"))
        alice.click("detail.warning.yes")
        assertTrue(server.service.offersOf("alice").isEmpty())

        // A change takes the question away.
        alice.click("detail.confirm.confirm")
        alice.setup("price_plus")
        assertTrue(alice.hidden("detail.warning"))
        alice.click("detail.warning.yes")
        assertTrue(server.service.offersOf("alice").isEmpty())

        alice.session().price = 99
        alice.click("detail.confirm.confirm")
        alice.click("detail.warning.yes")
        assertEquals(99, server.service.offersOf("alice").single().price)
    }

    @Test
    fun aTenthOfTheGuidePriceIsNotAskedAbout() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 5)))
        alice.open()
        guideOf(LOGS, 1_000)
        alice.offerItem(0)
        alice.session().price = 100

        alice.click("detail.confirm.confirm")

        assertEquals(100, server.service.offersOf("alice").single().price)
    }

    @Test
    fun theBankPinBringsBackWhatWasSetUp() = withScreens {
        Bank.setOpenCheck(BankPin::mayOpenBank)
        val alice = player(inventory = listOf(Item(COINS, 1_000)))
        alice.open()
        `when`(alice.isBot).thenReturn(false)
        alice.bankPin = "a saved PIN"
        alice.click("slot2.buy")
        alice.answer(LOGS)
        alice.session().quantity = 3
        val first = alice.screen()

        alice.click("detail.confirm.confirm")

        val keypad = alice.overlays.getOverlay(PinEntryInterface::class.java)!!
        assertFalse(first.session.isOpen)
        assertTrue(server.service.offersOf("alice").isEmpty())
        val pins = mock(BankPinCredential::class.java)
        `when`(pins.matches(anyLong(), anyString(), anyString())).thenReturn(true)
        mockStatic(BankPinCredential::class.java).use { credential ->
            credential.`when`<BankPinCredential> { BankPinCredential.get() }.thenReturn(pins)
            repeat(BankPin.LENGTH) { keypad.press(alice, PinEntryInterface.BUTTONS.first) }
            BankPin.entered(alice, keypad)
        }

        val session = alice.session()
        assertTrue(alice.screen() !== first)
        assertEquals(listOf(1, LOGS, 3, 100), listOf(session.slot, session.itemId, session.quantity, session.price))
        assertEquals(BUY, session.type)
        assertNull(alice.prompt())
        alice.click("detail.confirm.confirm")
        assertEquals(3, server.service.offersOf("alice").single().quantity)
    }

    @Test
    fun aPlacedOfferShowsWhatBecameOfItAndIsCollectedInParts() = withScreens {
        val alice = player(inventory = listOf(Item(COINS, 20_000)))
        val bob = player("bob", inventory = listOf(Item(LOGS_NOTE, 30)))
        place(bob, SELL, LOGS, 30, 150)
        place(alice, BUY, LOGS, 100, 160)
        alice.open()

        alice.click("slot1.options.1")

        assertEquals("Grand Exchange: Offer status", alice.text("title"))
        assertEquals("100", alice.text("detail.quantity"))
        assertEquals("160 coins", alice.text("detail.price"))
        assertEquals("16,000 coins", alice.text("detail.total"))
        assertEquals("You have bought a total of 30 so far\\nfor 4,500 coins.", alice.text("detail.status.progress"))
        assertTrue(alice.hidden("detail.setup"))
        assertFalse(alice.hidden("detail.status"))
        assertFalse(alice.hidden("detail.status.abortable"))
        assertEquals(30, alice.items("detail.status.items")!!.amount)
        // The money that came back from the better price.
        assertEquals(300, alice.items("detail.status.coins")!!.amount)
        assertFalse(alice.hidden("detail.status.items_options.1.layer"))

        alice.click("detail.status.coins_options.1")
        server.settle()
        assertEquals(20_000 - 16_000 + 300, server.held(alice.inventory, COINS))
        tick()
        assertNull(alice.items("detail.status.coins"))
        assertEquals(30, alice.items("detail.status.items")!!.amount)

        alice.click("detail.status.items_options.1")
        tick()
        assertEquals(30, server.held(alice.inventory, LOGS_NOTE))
        assertNull(alice.items("detail.status.items"))

        alice.click("detail.status.abort")
        assertEquals(ExchangeOffersInterface.ABORTED, messages("alice").takeLast(2))
        assertEquals("You bought a total of 30\\nfor 4,500 coins.", alice.text("detail.status.progress"))
        assertTrue(alice.hidden("detail.status.abortable"))
        // Until the change is on the disk, the boxes wait.
        assertEquals(ExchangeOfferDetail.WAITING, alice.text("detail.status.waiting"))
        assertTrue(alice.hidden("detail.status.coins_options.1.layer"))
        val before = messages("alice").size
        alice.click("detail.status.coins_options.1")
        assertEquals(before, messages("alice").size)

        tick()
        assertEquals("", alice.text("detail.status.waiting"))
        alice.click("detail.status.coins_options.2")
        tick()

        // All of it is collected, so the slot is empty and the slots are back.
        assertFalse(alice.screen().detail.isShown)
        assertTrue(server.service.offersOf("alice").isEmpty())
        assertEquals(70 * 160, server.held(alice.bank, COINS))
    }

    @Test
    fun theItemsOfAnOfferCanBeCollectedAsItemsOrIntoTheBank() = withScreens {
        val alice = player(inventory = listOf(Item(COINS, 1_000)))
        val bob = player("bob", inventory = listOf(Item(LOGS_NOTE, 3)))
        place(bob, SELL, LOGS, 3, 10)
        place(alice, BUY, LOGS, 3, 10)
        alice.open()
        alice.click("slot1.options.1")

        alice.click("detail.status.items_options.2")
        tick()

        assertEquals(3, alice.inventory.count { it?.id == LOGS })
        assertFalse(alice.screen().detail.isShown)

        val carol = player("carol", inventory = listOf(Item(LOGS_NOTE, 3)))
        place(carol, SELL, LOGS, 3, 10)
        place(alice, BUY, LOGS, 3, 10)
        alice.open()
        alice.click("slot1.options.1")
        alice.click("detail.status.items_options.3")
        tick()
        assertEquals(3, server.held(alice.bank, LOGS))
    }

    @Test
    fun aClickOnAnOfferThatWasReplacedGoesBackToTheSlots() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 9)))
        place(alice, SELL, LOGS, 2, 10)
        alice.open()
        alice.click("slot1.options.1")
        // The offer ends and another one takes its slot behind the screen.
        val session = alice.session()
        session.abort(0)
        server.settle()
        session.collect(0)
        server.settle()
        session.setUp(SELL, 0)
        session.itemId = LOGS
        session.quantity = 3
        session.price = 10
        session.confirm()

        alice.click("detail.status.abort")

        assertEquals(OfferState.OPEN, server.service.offersOf("alice").single().state)
        assertFalse(alice.screen().detail.isShown)
    }

    @Test
    fun theItemsBesideTheWindowFollowTheInventory() = withScreens {
        val alice = player()
        val items = ImportedWidgets.id("exchange_items.items")
        alice.open()
        assertEquals(items, alice.inventory.secondaryWidget.asInt)

        alice.overlays.closeWindows()

        assertFalse(alice.inventory.secondaryWidget.isPresent)
    }

    @Test
    fun aChargedWeaponIsNotOffered() = withScreens {
        ChargedWeaponDefinition.loadAll(listOf(ChargedWeaponDefinition(WHIP, WHIP, OptionalInt.empty(),
            OptionalInt.empty(), ImmutableList.of(Hold("feathers", ImmutableSet.of(FEATHER), 100, 1, 1.0)))))
        try {
            val weapon = ChargedWeapons.load(Item(WHIP), FEATHER, 10).weapon
            val alice = player(inventory = listOf(weapon))
            alice.open()

            alice.offerItem(0)

            assertEquals(ChargedWeapons.UNCHARGE_FIRST, messages("alice").last())
            assertFalse(alice.screen().detail.isShown)

            alice.inventory.set(0, ChargedWeapons.unload(weapon).weapon)
            alice.offerItem(0)

            assertTrue(alice.screen().detail.isShown)
        } finally {
            ChargedWeaponDefinition.loadAll(emptyList())
        }
    }

    @Test
    fun anUntradeableChargedWeaponIsNotToldToUncharge() = withScreens {
        ChargedWeaponDefinition.loadAll(listOf(ChargedWeaponDefinition(7958, 7958, OptionalInt.empty(),
            OptionalInt.empty(), ImmutableList.of(Hold("feathers", ImmutableSet.of(FEATHER), 100, 1, 1.0)))))
        try {
            val alice = player(inventory = listOf(ChargedWeapons.load(Item(7958), FEATHER, 10).weapon))
            alice.open()

            alice.offerItem(0)

            assertEquals(HAS_OWN_DATA.message, messages("alice").last())
            assertFalse(alice.screen().detail.isShown)
        } finally {
            ChargedWeaponDefinition.loadAll(emptyList())
        }
    }

    @Test
    fun anItemWithDataOfItsOwnIsNotOffered() = withScreens {
        val alice = player(inventory = listOf(DynamicItem(WHIP)))
        alice.open()

        alice.offerItem(0)

        assertEquals(HAS_OWN_DATA.message, messages("alice").last())
        assertFalse(alice.screen().detail.isShown)
    }

    @Test
    fun aSaleWithoutTaxSaysNothingAboutAFee() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 100)))
        val bob = player("bob", inventory = listOf(Item(COINS, 100_000)))
        alice.open()
        alice.offerItem(0)
        alice.session().price = 1_000
        alice.setup("price_plus")
        alice.setup("price_minus")
        assertEquals("100,000 coins", alice.text("detail.total"))
        alice.click("detail.confirm.confirm")
        server.settle()
        place(bob, BUY, LOGS, 100, 1_000)
        alice.click("slot1.options.1")

        assertEquals("You sold a total of 100\\nfor 100,000 coins.", alice.text("detail.status.progress"))
    }

    @Test
    fun aSaleWithTaxShowsTheFeeAndWhatIsLeft() = withScreens {
        tax(2)
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 100)))
        val bob = player("bob", inventory = listOf(Item(COINS, 100_000)))
        alice.open()
        alice.offerItem(0)
        alice.session().price = 999
        alice.setup("price_plus")
        assertEquals("98,000 coins (100,000 - 2,000 fee)", alice.text("detail.total"))
        alice.session().price = 40
        alice.setup("price_plus")
        assertEquals("4,100 coins (no fee expected)", alice.text("detail.total"))

        alice.session().price = 999
        alice.setup("price_plus")
        alice.click("detail.confirm.confirm")
        server.settle()
        place(bob, BUY, LOGS, 100, 1_000)
        alice.click("slot1.options.1")

        assertEquals("You sold a total of 100\\nfor 98,000 coins.\\n(100,000 - 2,000 fee)",
            alice.text("detail.status.progress"))
        // A buy offer has no fee.
        alice.detail("back")
        alice.click("slot2.buy")
        alice.answer(LOGS)
        assertEquals("100 coins", alice.text("detail.total"))
    }

    /** Turns the sales tax of the exchange on. */
    private fun tax(percent: Int) {
        val field = ExchangeService::class.java.getDeclaredField("grandExchange").apply { isAccessible = true }
        (field.get(server.service) as GrandExchange).taxPercent = percent
    }

    @Test
    fun repeatSetsTheLastOfferUpAgain() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 9)))
        place(alice, SELL, LOGS, 2, 10)
        alice.open()

        alice.click("repeat")

        val session = alice.session()
        assertEquals(listOf(1, LOGS, 2, 10), listOf(session.slot, session.itemId, session.quantity, session.price))
        assertEquals(SELL, session.type)
        assertNull(alice.prompt())
        assertFalse(alice.hidden("detail.setup"))
    }

    @Test
    fun theSlotsAreSentAgainAfterTheArrowBack() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 9)))
        alice.open()
        alice.offerItem(0)

        alice.detail("back")

        assertFalse(alice.hidden("slots"))
        assertTrue(alice.hidden("detail"))
        assertNull(alice.session().type)
    }

    @Test
    fun onlyThePromptForAnItemIsMarkedForTheSearchOfTheClient() = withScreens {
        val alice = player()
        alice.open()
        val messages = sent.getValue(alice.username)

        // Each question for an item is marked, also one that follows another without an answer.
        repeat(2) { attempt ->
            messages.clear()
            if (attempt == 0) alice.click("slot1.buy") else alice.detail("choose.choose")
            val prompt = messages.indexOfFirst { it is NumberInputMessageWriter }
            assertEquals(listOf(ExchangeOfferDetail.ITEM_SEARCH_VARP, 1), varpOf(messages[prompt - 1]))
            assertTrue(messages.take(prompt).any { it is WidgetTextMessageWriter }, "the hint comes first")
            assertFalse(messages.drop(prompt).any { it is WidgetTextMessageWriter })
        }

        alice.answer(LOGS)
        for (button in listOf("quantity_type", "price_type", "price_own_down_options.1")) {
            messages.clear()
            alice.setup(button)
            assertEquals(1, messages.count { it is NumberInputMessageWriter }, button)
            assertFalse(messages.any { it is VarpMessageWriter }, button)
        }
    }

    private fun varpOf(message: GameMessageWriter): List<Int> {
        val varp = fields(message).filterIsInstance<Varp>().single()
        return listOf(varp.id, varp.value)
    }

    @Test
    fun everyPromptSaysOnTheScreenWhatToType() = withScreens {
        val alice = player()
        alice.open()
        alice.click("slot1.buy")
        assertEquals(ExchangeOfferDetail.ASK_ITEM, alice.text("detail.hint"))
        alice.answer(LOGS)
        val prompts = listOf("quantity_type" to ExchangeOfferDetail.ASK_QUANTITY,
            "price_type" to ExchangeOfferDetail.ASK_PRICE,
            "price_own_down_options.1" to ExchangeOfferDetail.ASK_PERCENT,
            "price_own_up_options.2" to ExchangeOfferDetail.ASK_PERCENT)
        for ((button, hint) in prompts) {
            alice.setup(button)
            assertEquals(hint, alice.text("detail.hint"), button)
            alice.answer(3)
            assertEquals("", alice.text("detail.hint"), button)
            // The client closes the prompt with the next click and says nothing, so the click takes the hint away.
            alice.setup(button)
            alice.setup("quantity_plus")
            assertEquals("", alice.text("detail.hint"), button)
        }
        alice.setup("price_type")
        alice.detail("back")
        assertEquals("", alice.text("detail.hint"))
        alice.click("slot1.buy")
        alice.click("history")
        assertEquals("", alice.text("detail.hint"))
        assertEquals(ExchangeOfferScreen.NOT_READY, messages("alice").last())
    }

    /** Asks for an item, does [click], which closes the client's prompt, and answers the question all the same. */
    private fun closesTheQuestion(click: Bot.() -> Unit) {
        val alice = player(inventory = listOf(Item(COINS, 5)))
        alice.open()
        alice.click("slot1.buy")
        val question = alice.prompt()!!

        alice.click()

        assertEquals("", alice.text("detail.hint"))
        question.input(alice, LOGS)
        assertNull(alice.session().itemId)
    }

    @Test
    fun aStepButtonEndsTheQuestion() = withScreens { closesTheQuestion { setup("quantity_plus") } }

    @Test
    fun theHistoryButtonEndsTheQuestion() = withScreens { closesTheQuestion { click("history") } }

    @Test
    fun aClickOnAnItemThatIsRefusedEndsTheQuestion() = withScreens { closesTheQuestion { offerItem(0) } }

    @Test
    fun allOfAnItemIsFromOneToTheLargestAmount() = withScreens {
        val alice = player(inventory = listOf(Item(LOGS)))
        alice.open()
        alice.offerItem(0)
        alice.session().quantity = 50
        alice.setup("quantity_more")
        assertEquals(1, alice.session().quantity)

        // Notes fill one slot to the largest amount, and there is one more beside them.
        alice.inventory.set(1, Item(LOGS_NOTE, MAX))
        alice.setup("quantity_more")
        assertEquals(MAX, alice.session().quantity)
        assertEquals("2,147,483,647", alice.text("detail.quantity"))
    }

    @Test
    fun theOwnPercentagesWorkAtOneAndAtTheLargestPrice() = withScreens {
        val alice = player()
        alice.open()
        alice.buying()
        alice.exchangeLowerPercent = 10
        alice.exchangeRaisePercent = 10
        fun after(button: String, from: Int, to: Int) {
            alice.session().price = from
            alice.setup(button)
            assertEquals(to, alice.session().price, "$button from $from")
        }
        after("price_own_up_options.1", 1, 2)
        after("price_own_down_options.1", 1, 1)
        after("price_own_up_options.1", MAX, MAX)
        after("price_own_down_options.1", MAX, 1_932_735_282)
        alice.exchangeLowerPercent = 100
        alice.exchangeRaisePercent = 100
        after("price_own_up_options.1", 1, 2)
        after("price_own_down_options.1", MAX, 1)
    }

    @Test
    fun oneCoinIsSaidAsOneCoinEverywhere() = withScreens {
        tax(2)
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 1)))
        val bob = player("bob", inventory = listOf(Item(COINS, 1)))
        alice.open()
        alice.offerItem(0)
        alice.session().price = 2
        alice.setup("price_minus")
        assertEquals("1 coin", alice.text("detail.price"))
        assertEquals("1 coin (no fee expected)", alice.text("detail.total"))
        alice.click("detail.confirm.confirm")
        alice.click("detail.warning.yes")
        server.settle()
        assertEquals("1 coin", alice.text("slot1.price"))
        place(bob, BUY, LOGS, 1, 1)
        alice.click("slot1.options.1")

        assertEquals("1 coin", alice.text("detail.price"))
        assertEquals("1 coin", alice.text("detail.total"))
        assertEquals("You sold a total of 1\\nfor 1 coin.\\n(no fee charged)", alice.text("detail.status.progress"))
    }

    @Test
    fun aTotalTooLongForOneLineStandsInTwo() = withScreens {
        tax(2)
        val alice = player(inventory = listOf(Item(LOGS_NOTE, 1)))
        alice.open()
        alice.offerItem(0)
        alice.session().quantity = MAX
        alice.session().price = MAX
        alice.setup("price_plus")

        assertEquals("", alice.text("detail.total"))
        // 5,000,000 coins is the most that is taken for one item.
        val lines = alice.text("detail.total_long")!!.split("\\n")
        assertEquals(listOf("4,600,948,595,897,420,609 coins",
            "(4,611,686,014,132,420,609 - 10,737,418,235,000,000 fee)"), lines)
        lines.forEach { assertTrue(SmallFont.width(it) <= 412, it) }

        // The largest total that can be offered fits in one line.
        alice.session().quantity = 1
        alice.setup("price_plus")
        assertEquals("2,142,483,647 coins (2,147,483,647 - 5,000,000 fee)", alice.text("detail.total"))
        assertEquals("", alice.text("detail.total_long"))
    }

    @Test
    fun theProgressBarOfAnOfferShowsItsStateAndHowMuchTraded() = withScreens {
        val alice = player(inventory = listOf(Item(COINS, 2_000)))
        val bob = player("bob", inventory = listOf(Item(LOGS_NOTE, 100)))
        place(bob, SELL, LOGS, 30, 10)
        place(alice, BUY, LOGS, 100, 10)
        alice.open()
        alice.click("slot1.options.1")
        fun bar() = listOf("orange", "green", "red").map { alice.moved("detail.status.bar.$it") }

        // 30 of 100 are 87 of the 290 pixels.
        assertEquals(listOf(87, 0, 0), bar())
        alice.detail("status.abort")
        assertEquals(listOf(0, 0, 290), bar())

        alice.detail("back")
        place(bob, SELL, LOGS, 5, 10)
        place(alice, BUY, LOGS, 5, 10)
        // Placing outside of the screen ended its session.
        alice.overlays.closeWindows()
        alice.open()
        alice.click("slot2.options.1")
        assertEquals(listOf(0, 290, 0), bar())
    }

    @Test
    fun theProgressBarIsAsWideAsThePackerDrawsIt() {
        val screens = java.nio.file.Files.readString(Path.of("data", "tools", "interfaces", "screens.py"))
        val packed = Regex("(?m)^STATUS_BAR = (\\d+)").find(screens)!!.groupValues[1].toInt()

        assertEquals(packed, ExchangeOfferDetail.STATUS_BAR)
    }

    /** The layers of the two screens and what each of them holds, as `screens.py` puts them together. */
    private fun layers(): Map<String, List<String>> {
        val layers = LinkedHashMap<String, List<String>>()
        fun options(name: String, count: Int): List<String> = (1..count).map { number ->
            layers["$name.$number.layer"] = listOf("$name.$number")
            "$name.$number.layer"
        }
        for (slot in 1..8) {
            layers["slot$slot.empty"] = listOf("slot$slot.buy", "slot$slot.sell")
            layers["slot$slot.offer"] = options("slot$slot.options", 2)
        }
        layers["slots"] = listOf("repeat") + options("collect_options", 2) +
            (1..8).flatMap { listOf("slot$it.empty", "slot$it.offer") }
        layers["detail.choose"] = listOf("detail.choose.choose")
        layers["detail.setup"] = SETUP.map { "detail.setup.$it" } +
            options("detail.setup.price_own_down_options", 2) + options("detail.setup.price_own_up_options", 2)
        layers["detail.confirm"] = listOf("detail.confirm.confirm")
        layers["detail.warning"] = listOf("detail.warning.no", "detail.warning.yes")
        layers["detail.status.abortable"] = listOf("detail.status.abort")
        layers["detail.status"] = listOf("detail.status.abortable") +
            options("detail.status.items_options", 3) + options("detail.status.coins_options", 2)
        layers["detail"] = listOf("detail.back", "detail.choose", "detail.setup", "detail.confirm",
            "detail.warning", "detail.status")
        return layers
    }

    private fun define(id: Int, type: WidgetDefinition.WidgetType, action: Int, children: List<Int>,
                       options: Array<String> = emptyArray()) {
        if (WidgetDefinition.ALL.lookupAll { it.id() == id }.isEmpty()) {
            WidgetDefinition.ALL.storeDefinition(WidgetDefinition(id, -1, type, emptyArray(), children.toTypedArray(),
                false, options, "", "", -1, -1, action, 0))
        }
    }

    /** What the client has of the screens, from what the server sent. */
    private fun Bot.client(): ClientInterfaceState {
        val state = ClientInterfaceState()
        state.openWindow(CLIENT_WINDOW, CLIENT_SIDE, false)
        sent.getValue(username).filterNot { it is InventoryOverlayMessageWriter }
            .forEach { it.recordInterfaceState(this, state) }
        return state
    }

    /** Checks that a real player's clicks get through to exactly these buttons, and to the items beside them. */
    private fun Bot.takesOnly(mode: String, expected: List<String>) {
        val state = client()
        val buttons = layers().values.flatten().filterNot { it in layers().keys } + "history"
        val taken = buttons.filter { ClientPacketValidator.allows(this, ButtonClickEvent(this, id(it)), state) }
        assertEquals(expected.toSortedSet(), taken.toSortedSet(), mode)
        val items = ImportedWidgets.id("exchange_items.items")
        val slot = inventory.indexOfFirst { it != null }
        val click = WidgetItemFirstClickEvent(this, slot, items, inventory[slot]!!.id)
        assertTrue(ClientPacketValidator.allows(this, click, state), "the items, $mode")
    }

    @Test
    fun aRealPlayersClicksGetThroughToWhatIsShownAndNothingElse() = withScreens {
        val layers = layers()
        for ((name, children) in layers) {
            define(id(name), WidgetDefinition.WidgetType.CONTAINER, 0, children.map(::id))
        }
        layers.values.flatten().filterNot { it in layers.keys }
            .forEach { define(id(it), WidgetDefinition.WidgetType.CONTAINER, 1, emptyList()) }
        define(id("history"), WidgetDefinition.WidgetType.CONTAINER, 1, emptyList())
        define(CLIENT_WINDOW, WidgetDefinition.WidgetType.CONTAINER, 0,
            listOf(id("history"), id("slots"), id("detail")))
        val items = ImportedWidgets.id("exchange_items.items")
        define(items, WidgetDefinition.WidgetType.ITEM_GRID, 0, emptyList(), arrayOf("Offer"))
        define(CLIENT_SIDE, WidgetDefinition.WidgetType.CONTAINER, 0, listOf(items))

        val alice = player(inventory = listOf(Item(LOGS_NOTE, 9), Item(COINS, 5_000)))
        val bob = player("bob", inventory = listOf(Item(LOGS_NOTE, 3)))
        place(bob, SELL, LOGS, 3, 10)
        place(alice, BUY, LOGS, 10, 20)
        alice.open()
        val setup = SETUP.map { "detail.setup.$it" } + listOf("price_own_down_options", "price_own_up_options")
            .flatMap { listOf("detail.setup.$it.1", "detail.setup.$it.2") }
        val detail = listOf("history", "detail.back")
        val bags = (2..8).flatMap { listOf("slot$it.buy", "slot$it.sell") }

        alice.takesOnly("slots", bags + listOf("history", "repeat", "collect_options.1", "collect_options.2",
            "slot1.options.1", "slot1.options.2"))

        alice.click("slot2.buy")
        alice.takesOnly("buy setup", detail + setup + "detail.choose.choose" + "detail.confirm.confirm")

        alice.offerItem(0)
        alice.takesOnly("sell setup", detail + setup + "detail.confirm.confirm")

        alice.session().price = 1
        alice.click("detail.confirm.confirm")
        alice.takesOnly("warning", detail + setup + "detail.warning.no" + "detail.warning.yes")

        alice.detail("back")
        alice.click("slot1.options.1")
        alice.takesOnly("status of an open offer", detail + "detail.status.abort" +
            listOf("items_options.1", "items_options.2", "items_options.3", "coins_options.1", "coins_options.2")
                .map { "detail.status.$it" })

        alice.detail("status.abort")
        alice.takesOnly("waiting for the disk", detail)
        tick()
        alice.takesOnly("status of an ended offer", detail +
            listOf("items_options.1", "items_options.2", "items_options.3", "coins_options.1", "coins_options.2")
                .map { "detail.status.$it" })

        alice.detail("back")
        alice.takesOnly("slots again", bags + listOf("history", "repeat", "collect_options.1", "collect_options.2",
            "slot1.options.1"))
    }

    @Test
    fun theNamesAndTextsOfEveryListedItemFit() = withScreens {
        val tooWide = ArrayList<String>()
        for (entry in ItemExchangeDefinition.ALL) {
            val item = ItemDefinition.ALL.get(entry.id()).orElse(null) ?: continue
            if (boldWidth(item.name) > 297) tooWide += "name ${item.name}"
            val lines = SmallFont.wrap(item.description, ExchangeOfferDetail.DESCRIPTION_WIDTH).split("\\n")
            // The box holds four lines of 15 pixels.
            if (lines.size > 4 || lines.any { SmallFont.width(it) > ExchangeOfferDetail.DESCRIPTION_WIDTH }) {
                tooWide += "description ${item.name}: ${lines.size} lines"
            }
        }
        assertEquals(emptyList<String>(), tooWide)
        // The longest amounts, in the fields that they stand in.
        val largest = "2,147,483,647"
        assertTrue(SmallFont.width("$largest coins") <= 194)
        val wide = ExchangeOfferDetail.PROGRESS_WIDTH
        assertTrue(SmallFont.width("for 9,223,372,036,854,775,807 coins.") <= wide)
        assertTrue(SmallFont.width("You have bought a total of $largest so far") <= wide)
        // The total is in the bold font.
        assertTrue(boldWidth("4,611,686,014,132,420,609 coins (no fee expected)") <= 412)
    }
}
