package engine.exchange

import api.item.charge.ChargedWeapons
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import engine.controllers.WildernessLocatableController.wildernessLevel
import engine.exchange.ExchangeRefusal.*
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.Items.WHIP_NOTE
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import engine.trade.ConfirmTradeInterface
import engine.trade.OfferTradeInterface
import game.content.bankPin.BankPin
import game.content.bankPin.PinEntryInterface
import game.content.bankPin.bankPin
import game.content.bankPin.bankPinEntered
import game.content.duelArena.DuelArena
import game.content.duelArena.DuelController
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.MobDeathAction
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.controller.PlayerController
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.util.OptionalInt

/**
 * Placing, aborting and collecting for one player: every refusal, what moves where, and the messages.
 *
 * @author cbartram
 */
internal class ExchangeTransfersTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun items() {
            Items.initialize()
            // The PIN keypad, which a refusal opens.
            if (WidgetDefinition.ALL.get(PinEntryInterface.ID).isEmpty) {
                val keypad = mock(WidgetDefinition::class.java)
                `when`(keypad.id()).thenReturn(PinEntryInterface.ID)
                WidgetDefinition.ALL.storeDefinition(keypad)
            }
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    @BeforeEach
    fun start() {
        server = ExchangeWorld(folder)
    }

    @AfterEach
    fun openBank() = Bank.setOpenCheck { true }

    private fun player(name: String = "alice", inventory: List<Item> = emptyList(), bank: List<Item> = emptyList()) =
        server.create(name, inventory, bank)

    private fun ExchangeSession.place(type: OfferType, item: Int, quantity: Int, price: Int,
                                      slot: Int? = null): ExchangeResult {
        setUp(type, slot)
        itemId = item
        this.quantity = quantity
        this.price = price
        return confirm()
    }

    private fun place(bot: Bot, type: OfferType, item: Int, quantity: Int, price: Int,
                      slot: Int? = null): ExchangeResult {
        val result = server.service.open(bot).place(type, item, quantity, price, slot)
        server.settle()
        return result
    }

    private fun collect(bot: Bot, slot: Int = 0, toBank: Boolean = false, asItems: Boolean = false): ExchangeResult {
        val result = server.service.open(bot).collect(slot, toBank, asItems)
        server.settle()
        return result
    }

    private fun placed(result: ExchangeResult): ExchangeOffer = (result as ExchangeResult.Placed).offer

    private fun refused(reason: ExchangeRefusal, result: ExchangeResult) =
        assertEquals(ExchangeResult.Refused(reason), result)

    private fun items(container: ItemContainer) =
        container.save().map { "${it.index}: ${it.id} x ${it.amount} ${it.toItem().isDynamic}" }

    private fun everything(bot: Bot) = listOf(
        items(bot.inventory), items(bot.bank), bot.bank.saveTabs()?.toList(),
        bot.bank.savePlaceholders()?.map { it.toList() }, server.service.offers(),
        server.disk.text(ExchangeStore.LOG),
        if (Files.exists(server.journalFile)) Files.readString(server.journalFile) else "",
        server.worker.waiting.size)

    /** Places a sell offer, or a buy offer, and expects the refusal with nothing changed. */
    private fun refusedWith(reason: ExchangeRefusal, bot: Bot, type: OfferType = SELL, item: Int = LOGS,
                            quantity: Int = 1, price: Int = 10, slot: Int? = null) {
        server.settle()
        val before = everything(bot)
        refused(reason, place(bot, type, item, quantity, price, slot))
        assertEquals(before, everything(bot), "$reason")
        assertTrue(server.messages.last() == bot.username to reason.message, "$reason")
    }

    private fun rich() = player(inventory = listOf(Item(LOGS_NOTE, 100), Item(COINS, 10_000)),
        bank = listOf(Item(COINS, 10_000)))

    @Test
    fun aChargedWeaponIsRefusedUntilItIsUncharged() {
        ChargedWeaponDefinition.loadAll(listOf(ChargedWeaponDefinition(WHIP, WHIP, OptionalInt.empty(),
            OptionalInt.empty(), ImmutableList.of(Hold("feathers", ImmutableSet.of(FEATHER), 100, 1, 1.0)))))
        try {
            val weapon = ChargedWeapons.load(Item(WHIP), FEATHER, 10).weapon
            val alice = player(inventory = listOf(weapon))
            refusedWith(CHARGED, alice, item = WHIP)

            alice.inventory.set(0, ChargedWeapons.unload(weapon).weapon)
            placed(place(alice, SELL, WHIP, 1, 100))
        } finally {
            ChargedWeaponDefinition.loadAll(emptyList())
        }
    }

    @Test
    fun theValuesOfAnOfferAreRefused() {
        val alice = rich()
        refusedWith(QUANTITY, alice, quantity = 0)
        refusedWith(QUANTITY, alice, quantity = -1)
        refusedWith(PRICE, alice, price = 0)
        refusedWith(PRICE, alice, BUY, price = -5)
        refusedWith(TOO_EXPENSIVE, alice, BUY, quantity = 100_000, price = 100_000)
        refusedWith(ExchangeRefusal.COINS, alice, item = COINS)
        refusedWith(ExchangeRefusal.COINS, alice, BUY, item = COINS)
        // A tradeable item that is not listed, an id with no item, and an id outside of them all.
        refusedWith(NOT_LISTED, alice, BUY, item = 2677)
        refusedWith(NOT_LISTED, alice, BUY, item = -4)
        refusedWith(NOT_LISTED, alice, BUY, item = 1_000_000)
        refusedWith(SLOT_UNAVAILABLE, alice, slot = 8)
        refusedWith(SLOT_UNAVAILABLE, alice, slot = -1)
        refusedWith(NOT_ENOUGH_ITEMS, alice, quantity = 101)
        refusedWith(NOT_ENOUGH_ITEMS, alice, item = WHIP)
        refusedWith(NOT_ENOUGH_COINS, alice, BUY, quantity = 1, price = 20_001)

        val session = server.service.open(alice)
        session.setUp(SELL)
        refused(INCOMPLETE, session.confirm())
    }

    @Test
    fun untradeableItemsAndItemsWithTheirOwnDataAreRefused() {
        val fireCape = 6570
        val alice = player(inventory = listOf(DynamicItem(WHIP), Item(fireCape, 1)))
        refusedWith(HAS_OWN_DATA, alice, item = WHIP)
        refusedWith(NOT_LISTED, alice, item = fireCape)
        assertEquals(1, alice.inventory.count { it?.isDynamic == true })

        // A plain one beside it can be sold, and the other stays.
        check(alice.inventory.add(Item(WHIP, 1)))
        placed(place(alice, SELL, WHIP, 1, 100))
        assertEquals(1, alice.inventory.count { it?.isDynamic == true })
        assertEquals(1, alice.inventory.count { it?.id == WHIP })
    }

    @Test
    fun aFullOfferListIsRefused() {
        val alice = rich()
        repeat(8) { placed(place(alice, SELL, LOGS, 1, 10)) }
        refusedWith(NO_FREE_SLOT, alice)
        refusedWith(SLOT_UNAVAILABLE, alice, slot = 3)
    }

    @Test
    fun accountsAndStatesThatCannotUseABankAreRefused() {
        fun check(reason: ExchangeRefusal, change: (Bot) -> Unit) {
            val bot = player("p${server.accounts.size}", listOf(Item(LOGS_NOTE, 10)))
            place(bot, SELL, LOGS, 2, 10)
            server.service.open(bot).abort(0)
            server.settle()
            change(bot)
            refusedWith(reason, bot)
            val before = everything(bot)
            refused(reason, collect(bot))
            assertEquals(before, everything(bot), "$reason when collecting")
        }
        check(ACCOUNT) { `when`(it.isTemporary).thenReturn(true) }
        check(ACCOUNT) { `when`(it.isEventBot).thenReturn(true) }
        check(LOGGING_OUT) { `when`(server.world.logoutService.isSavePending(it.username)).thenReturn(true) }
        check(DEAD) {
            val actions = mock(ActionQueue::class.java)
            doReturn(mock(MobDeathAction::class.java)).`when`(actions).first(MobDeathAction::class.java)
            `when`(it.actions).thenReturn(actions)
        }
        check(TRADING) { `when`(it.overlays.has(OfferTradeInterface::class.java)).thenReturn(true) }
        check(TRADING) { `when`(it.overlays.has(ConfirmTradeInterface::class.java)).thenReturn(true) }
        check(DUELING) { `when`(it.overlays.has(DuelArena.DuelInterface::class.java)).thenReturn(true) }
        check(DUELING) { `when`(it.controllers.primary).thenReturn(mock(DuelController::class.java)) }
        check(ELSEWHERE) { `when`(it.controllers.primary).thenReturn(object : PlayerController(it) {}) }
        check(WILDERNESS) {
            it.wildernessLevel = 1
        }
    }

    @Test
    fun aPlayerWhoIsNoLongerThereIsRefused() {
        val alice = rich()
        val session = server.service.open(alice)
        server.online["alice"] = server.create("other")
        refused(SESSION_ENDED, session.place(SELL, LOGS, 1, 10))
        assertEquals(100, alice.inventory.computeAmountForId(LOGS_NOTE))
    }

    @Test
    fun aClosedExchangeTakesNoOffersButLetsOffersBeAbortedAndCollected() {
        val alice = rich()
        placed(place(alice, SELL, LOGS, 5, 10))
        server.enabled = false
        server.crash()
        val again = server.login("alice")
        refusedWith(CLOSED, again)

        assertTrue(server.service.open(again).abort(0) is ExchangeResult.Aborted)
        server.settle()
        assertEquals(ExchangeResult.Collected(5, 0, null), collect(again))
        assertEquals(100, again.inventory.computeAmountForId(LOGS_NOTE))
    }

    @Test
    fun aDiskThatFailsRefuses() {
        val alice = rich()
        placed(place(alice, SELL, LOGS, 5, 10))
        server.disk.broken = true
        server.service.loggedOut("alice")
        server.service.loggedIn("alice")
        server.settle()

        refusedWith(UNAVAILABLE, alice)
        refused(UNAVAILABLE, server.service.open(alice).abort(0))
    }

    @Test
    fun aSessionEndsWhenItIsClosedOrItsOwnerMovesDiesLogsOutOrOpensAnother() {
        val alice = rich()
        var case = 0
        fun ended(end: (ExchangeSession) -> Unit, undo: () -> Unit = {}) {
            val session = server.service.open(alice)
            end(session)
            server.settle()
            val before = everything(alice)
            assertTrue(!session.isOpen, "case $case is open")
            refused(SESSION_ENDED, session.place(SELL, LOGS, 1, 10))
            refused(SESSION_ENDED, session.abort(0))
            refused(SESSION_ENDED, session.collect(0))
            assertEquals(before, everything(alice))
            assertTrue(!session.isOpen, "case $case")
            undo()
            case++
        }
        ended({ it.close() })
        ended({ server.service.open(alice) })
        ended({ server.service.end("alice") })
        ended({ `when`(alice.position).thenReturn(Position(3165, 3485)) },
            { `when`(alice.position).thenReturn(Position(3164, 3485)) })
        ended({ `when`(alice.health).thenReturn(0) }, { `when`(alice.health).thenReturn(99) })
        ended({ `when`(alice.state).thenReturn(EntityState.INACTIVE) },
            { `when`(alice.state).thenReturn(EntityState.ACTIVE) })
        // A tick ends it for good, also if the player is back by the next request.
        ended({
            `when`(alice.position).thenReturn(Position(3165, 3485))
            server.service.tick()
            `when`(alice.position).thenReturn(Position(3164, 3485))
        })
    }

    @Test
    fun aSecondConfirmationPlacesNothing() {
        val alice = rich()
        val session = server.service.open(alice)
        placed(session.place(SELL, LOGS, 5, 10))
        refused(INCOMPLETE, session.confirm())
        assertEquals(95, alice.inventory.computeAmountForId(LOGS_NOTE))
    }

    @Test
    fun aSellOfferTakesNotesAndItems() {
        val alice = player(inventory = listOf(Item(LOGS, 3), Item(LOGS_NOTE, 5), Item(FEATHER, 7)))
        refusedWith(NOT_ENOUGH_ITEMS, alice, quantity = 9)
        val offer = placed(place(alice, SELL, LOGS_NOTE, 6, 10))
        assertEquals(LOGS, offer.itemId)
        assertEquals(0, alice.inventory.computeAmountForId(LOGS_NOTE))
        assertEquals(2, alice.inventory.computeAmountForId(LOGS))
        assertEquals(7, alice.inventory.computeAmountForId(FEATHER))
    }

    @Test
    fun coinsComeFromTheInventoryFirstAndTheRestFromTheBank() {
        val alice = player(inventory = listOf(Item(COINS, 600)), bank = listOf(Item(LOGS, 3), Item(COINS, 500),
            Item(FEATHER, 2)))
        refusedWith(NOT_ENOUGH_COINS, alice, BUY, quantity = 11, price = 101)
        placed(place(alice, BUY, LOGS, 2, 100))
        assertEquals(400, alice.inventory.computeAmountForId(COINS))
        assertEquals(500, alice.bank.computeAmountForId(COINS))

        placed(place(alice, BUY, LOGS, 5, 100))
        assertEquals(0, alice.inventory.computeAmountForId(COINS))
        assertEquals(400, alice.bank.computeAmountForId(COINS))

        placed(place(alice, BUY, LOGS, 4, 100))
        assertEquals(0, alice.bank.computeAmountForId(COINS))
        assertEquals(listOf(LOGS, FEATHER), alice.bank.filterNotNull().map { it.id })
    }

    private enum class Pin { MISSING, ENTERED, NONE }

    /** A person with the real check of the Bank PIN, who has set one or not, and has entered it or not. */
    private fun withPin(pin: Pin, name: String, inventory: List<Item>, bank: List<Item> = emptyList()): Bot {
        Bank.setOpenCheck(BankPin::mayOpenBank)
        val bot = player(name, inventory, bank)
        `when`(bot.isBot).thenReturn(false)
        if (pin != Pin.NONE) bot.bankPin = "a saved PIN"
        bot.bankPinEntered = pin == Pin.ENTERED
        return bot
    }

    @Test
    fun aBuyOfferNeedsThePinAlsoWhenTheCarriedCoinsAreEnough() {
        for (pin in Pin.entries) {
            // Paid from the inventory, from both, and more than there is.
            for (price in listOf(100, 400, 100_000)) {
                val bot = withPin(pin, "$pin$price", listOf(Item(COINS, 100)), listOf(Item(COINS, 500)))
                if (pin == Pin.MISSING) {
                    refusedWith(BANK_PIN, bot, BUY, quantity = 1, price = price)
                } else if (price == 100_000) {
                    refusedWith(NOT_ENOUGH_COINS, bot, BUY, quantity = 1, price = price)
                } else {
                    placed(place(bot, BUY, LOGS, 1, price))
                    assertEquals(600L - price, server.held(bot.inventory, COINS) + server.held(bot.bank, COINS))
                }
            }
        }
    }

    @Test
    fun everyCollectingNeedsThePin() {
        for (pin in Pin.entries) {
            for (toBank in listOf(false, true)) {
                for ((items, coins) in listOf(true to false, false to true, true to true)) {
                    val case = "${server.accounts.size}"
                    val seller = player("seller$case", listOf(Item(LOGS_NOTE, 5)))
                    val buyer = withPin(Pin.NONE, "buyer$case", listOf(Item(COINS, 60)))
                    placed(place(seller, SELL, LOGS, 5, 10))
                    placed(place(buyer, BUY, LOGS, 5, 12))
                    if (pin != Pin.NONE) buyer.bankPin = "a saved PIN"
                    buyer.bankPinEntered = pin == Pin.ENTERED

                    val before = everything(buyer)
                    val result = server.service.open(buyer).collect(0, toBank, items = items, coins = coins)
                    server.settle()
                    val where = "$pin, toBank $toBank, items $items, coins $coins"
                    if (pin == Pin.MISSING) {
                        assertEquals(ExchangeResult.Refused(BANK_PIN), result, where)
                        assertEquals(before, everything(buyer), where)
                    } else {
                        val got = result as ExchangeResult.Collected
                        assertEquals((if (items) 5 else 0) to (if (coins) 10L else 0L), got.items to got.coins, where)
                    }
                }
            }
        }
    }

    @Test
    fun sellingAndAbortingNeedNoPin() {
        val alice = withPin(Pin.MISSING, "alice", listOf(Item(LOGS_NOTE, 5)))
        placed(place(alice, SELL, LOGS, 5, 10))
        assertTrue(server.service.open(alice).abort(0) is ExchangeResult.Aborted)
        server.settle()
        refused(BANK_PIN, collect(alice))
        assertEquals(5, server.service.offersOf("alice").single().readyItems)
    }

    @Test
    fun botsNeedNoPin() {
        val bot = withPin(Pin.MISSING, "bot", listOf(Item(COINS, 100)))
        `when`(bot.isBot).thenReturn(true)
        placed(place(bot, BUY, LOGS, 1, 100))
        server.service.open(bot).abort(0)
        server.settle()
        assertEquals(ExchangeResult.Collected(0, 100, null), collect(bot))
    }

    @Test
    fun tabsPlaceholdersAndFillersStayAsTheyAre() {
        val alice = player(bank = listOf(Item(LOGS, 3), Item(COINS, 500), Item(FEATHER, 2), Item(WHIP, 1)))
        alice.bank.loadLayout(intArrayOf(2, 1, 0, 0, 0, 0, 0, 0, 0), arrayOf(intArrayOf(4, Bank.FILLER),
            intArrayOf(5, 1513)), true)
        fun layout() = listOf(alice.bank.saveTabs()?.toList(), alice.bank.savePlaceholders()?.map { it.toList() },
            alice.bank.filterNotNull().map { it.id })
        val before = layout()

        placed(place(alice, BUY, LOGS, 1, 100))
        assertEquals(before, layout())
        assertEquals(400, alice.bank.computeAmountForId(COINS))

        server.service.open(alice).abort(0)
        server.settle()
        collect(alice, toBank = true)
        assertEquals(before, layout())
        assertEquals(500, alice.bank.computeAmountForId(COINS))

        // All of a stack leaves no placeholder behind and closes its gap, as any removal does.
        placed(place(alice, BUY, LOGS, 5, 100))
        assertEquals(listOf(LOGS, FEATHER, WHIP), alice.bank.filterNotNull().map { it.id })
        assertEquals(listOf(1, 1), alice.bank.saveTabs()!!.take(2))
    }

    /** Two accounts trade, so that the buyer has items and coins back and the seller has coins. */
    private fun traded(quantity: Int, item: Int = LOGS, note: Int = LOGS_NOTE): Pair<Bot, Bot> {
        val seller = player("seller", listOf(Item(note, quantity)))
        val buyer = player("buyer", listOf(Item(COINS, quantity * 12)))
        placed(place(seller, SELL, item, quantity, 10))
        placed(place(buyer, BUY, item, quantity, 12))
        return seller to buyer
    }

    @Test
    fun moreThanOneOfAnItemThatDoesNotStackComesAsNotes() {
        val (seller, buyer) = traded(5)
        assertEquals(ExchangeResult.Collected(5, 10, null), collect(buyer))
        assertEquals(5, buyer.inventory.computeAmountForId(LOGS_NOTE))
        assertEquals(10, buyer.inventory.computeAmountForId(COINS))
        assertEquals(ExchangeResult.Collected(0, 50, null), collect(seller))
        assertEquals(50, seller.inventory.computeAmountForId(COINS))
        assertTrue(server.service.offers().isEmpty())
    }

    @Test
    fun collectItemsAndOneAloneComeAsItems() {
        val (_, buyer) = traded(3)
        collect(buyer, asItems = true)
        assertEquals(3, buyer.inventory.count { it?.id == LOGS })
        val (_, other) = traded1()
        collect(other)
        assertEquals(1, other.inventory.computeAmountForId(WHIP))
        assertEquals(0, other.inventory.computeAmountForId(WHIP_NOTE))
    }

    private fun traded1(): Pair<Bot, Bot> {
        val seller = player("seller1", listOf(Item(WHIP, 1)))
        val buyer = player("buyer1", listOf(Item(COINS, 10)))
        placed(place(seller, SELL, WHIP, 1, 10))
        placed(place(buyer, BUY, WHIP, 1, 10))
        return seller to buyer
    }

    @Test
    fun aFullInventoryTakesWhatFitsAndKeepsTheRest() {
        val (_, buyer) = traded(5)
        buyer.inventory.clear()
        check(buyer.inventory.add(Item(FEATHER, 1)))
        check(buyer.inventory.add(Item(WHIP, 25)))
        // Two free slots: two logs as items, and no room for the coins.
        val part = collect(buyer, asItems = true) as ExchangeResult.Collected
        assertEquals(2 to 0L, part.items to part.coins)
        assertEquals(3, part.left!!.readyItems)
        assertEquals(10, part.left!!.readyCoins)
        refused(INVENTORY_FULL, collect(buyer, asItems = true))

        // A free slot takes the rest as notes, and the coins still wait.
        check(buyer.inventory.removeExactly(Item(WHIP, 1)))
        assertEquals(3, (collect(buyer) as ExchangeResult.Collected).items)
        refused(INVENTORY_FULL, collect(buyer))
        assertEquals(10, server.service.offers().single { it.account == "buyer" }.readyCoins)
    }

    @Test
    fun aFullBankTakesWhatFitsAndKeepsTheRest() {
        val (_, buyer) = traded(5)
        val full = generateSequence(2000) { it + 1 }
            .filter { ItemDefinition.ALL.get(it).isPresent }.take(Bank.CAPACITY).map { Item(it, 1) }.toList()
        full.forEach { check(buyer.bank.add(it)) }
        refused(BANK_FULL, collect(buyer, toBank = true))
        assertEquals(5, server.service.offers().single { it.account == "buyer" }.readyItems)

        // A stack of the item takes it although no slot is free.
        check(buyer.bank.removeExactly(full.first()))
        check(buyer.bank.add(Item(LOGS, Int.MAX_VALUE - 3)))
        val part = collect(buyer, toBank = true) as ExchangeResult.Collected
        assertEquals(3 to 0L, part.items to part.coins)
        assertEquals(Int.MAX_VALUE, buyer.bank.computeAmountForId(LOGS))
        assertEquals(2, part.left!!.readyItems)
        assertEquals(10, part.left!!.readyCoins)
    }

    @Test
    fun aFullBankWithAPlaceholderOfTheItemTakesAllOfIt() {
        val (_, buyer) = traded(5)
        val others = generateSequence(2000) { it + 1 }
            .filter { ItemDefinition.ALL.get(it).isPresent }.take(Bank.CAPACITY - 1).map { Item(it, 1) }.toList()
        others.forEach { check(buyer.bank.add(it)) }
        buyer.bank.loadLayout(null, arrayOf(intArrayOf(Bank.CAPACITY - 1, LOGS)), true)

        val part = collect(buyer, toBank = true) as ExchangeResult.Collected
        assertEquals(5 to 0L, part.items to part.coins)
        assertEquals(Item(LOGS, 5), buyer.bank.get(Bank.CAPACITY - 1))
        assertEquals(null, buyer.bank.savePlaceholders())
        assertEquals(10, part.left!!.readyCoins)
        refused(BANK_FULL, collect(buyer, toBank = true))
    }

    @Test
    fun botsGetNoMessagesAboutOffers() {
        val seller = player("seller", listOf(Item(LOGS_NOTE, 5)))
        val buyer = player("buyer", listOf(Item(COINS, 50)))
        `when`(seller.isBot).thenReturn(true)
        `when`(buyer.isBot).thenReturn(true)
        server.service.addSavedListener { ExchangeNews.announce(server.world, it) }
        placed(place(seller, SELL, LOGS, 5, 10))
        placed(place(buyer, BUY, LOGS, 5, 10))
        ExchangeNews.report(seller, server.service)
        assertEquals(emptyList<Any>(), server.messages)
    }

    @Test
    fun aStackNeverGoesPastItsLimit() {
        val (seller, _) = traded(5)
        check(seller.inventory.add(Item(COINS, Int.MAX_VALUE - 20)))
        val part = collect(seller) as ExchangeResult.Collected
        assertEquals(20, part.coins)
        assertEquals(30, part.left!!.readyCoins)
        assertEquals(Int.MAX_VALUE, seller.inventory.computeAmountForId(COINS))
        refused(INVENTORY_FULL, collect(seller))
    }

    @Test
    fun whatIsNotThereCannotBeCollectedOrAborted() {
        val alice = rich()
        refused(NO_OFFER, collect(alice))
        refused(NO_OFFER, server.service.open(alice).abort(0))
        placed(place(alice, SELL, LOGS, 5, 10))
        refused(NOTHING_TO_COLLECT, collect(alice))
        server.service.open(alice).abort(0)
        server.settle()
        refused(NOT_OPEN, server.service.open(alice).abort(0))
    }

    @Test
    fun anOfferThatIsNotSavedYetCannotBeCollected() {
        val alice = rich()
        val session = server.service.open(alice)
        placed(session.place(SELL, LOGS, 5, 10))
        session.abort(0)
        refused(UNAVAILABLE, session.collect(0))
        server.settle()
        assertEquals(ExchangeResult.Collected(5, 0, null), server.service.open(alice).collect(0))
    }

    @Test
    fun anExceptionGivesBackWhatWasTaken() {
        val alice = player(inventory = listOf(Item(COINS, 100)), bank = listOf(Item(COINS, 500)))
        doThrow(IllegalStateException("No save data.")).`when`(alice).createSaveData()
        val before = alice.inventory.save().toString() + alice.bank.save()
        assertThrows(IllegalStateException::class.java) {
            server.service.open(alice).place(BUY, LOGS, 3, 100)
        }
        assertEquals(before, alice.inventory.save().toString() + alice.bank.save())
        assertTrue(server.service.offers().isEmpty())
    }

    @Test
    fun aListenerCannotPlaceInsideAnotherPlayersChange() {
        val alice = rich()
        val bob = player("bob", listOf(Item(LOGS_NOTE, 3)))
        var inner: ExchangeResult? = null
        server.exchange.addUnsavedListener {
            if (inner == null) inner = server.service.open(bob).place(SELL, LOGS, 1, 10)
        }
        placed(place(alice, SELL, LOGS, 5, 10))
        refused(UNAVAILABLE, inner!!)
        assertEquals(3, bob.inventory.computeAmountForId(LOGS_NOTE))
    }

    @Test
    fun aJournalThatCannotBeWrittenIsTriedAgainByTheTick() {
        val alice = rich()
        server.breakJournal(true)
        placed(server.service.open(alice).place(SELL, LOGS, 5, 10))
        server.settle()
        assertEquals("", server.disk.text(ExchangeStore.LOG))
        assertEquals(100, server.saves.loadPlayer(null, "alice")!!.inventory.first().amount)

        server.breakJournal(false)
        repeat(5) { server.settle() }
        assertTrue("\"type\":\"placed\"" in server.disk.text(ExchangeStore.LOG))
        assertEquals(95, server.saves.loadPlayer(null, "alice")!!.inventory.first().amount)
    }

    @Test
    fun aTickGivesBackBuyLimits() {
        val limited = ExchangeWorld(folder.resolve("limits"), limits = true)
        val seller = limited.create("seller", listOf(Item(WHIP_NOTE, 100)))
        val buyer = limited.create("buyer", listOf(Item(COINS, 10_000)))
        limited.service.open(seller).place(SELL, WHIP, 100, 1)
        limited.service.open(buyer).place(BUY, WHIP, 100, 1)
        limited.settle()
        val limit = limited.service.buyLimit(WHIP)!!
        assertEquals(limit, limited.service.offersOf("buyer").single().filled)

        limited.now += 4 * 60 * 60 * 1000L
        limited.service.tick()
        assertEquals(minOf(100, limit * 2), limited.service.offersOf("buyer").single().filled)
    }

    @Test
    fun playersAreToldOfFinishedOffersOnceTheyAreSaved() {
        val seller = player("seller", listOf(Item(LOGS_NOTE, 5)))
        val buyer = player("buyer", listOf(Item(COINS, 50)))
        server.service.addSavedListener { ExchangeNews.announce(server.world, it) }
        placed(place(seller, SELL, LOGS, 5, 10))
        server.messages.clear()
        placed(server.service.open(buyer).place(BUY, LOGS, 3, 10))
        assertEquals(emptyList<Any>(), server.messages)
        server.settle()
        assertEquals(listOf("buyer" to "Grand Exchange: Finished buying 3 x Logs."), server.messages)
    }

    @Test
    fun aLoginTellsWhatIsWaiting() {
        val seller = player("seller", listOf(Item(LOGS_NOTE, 5), Item(COINS, 2000)))
        val buyer = player("buyer", listOf(Item(COINS, 50)))
        placed(place(seller, SELL, LOGS, 5, 10))
        placed(place(seller, BUY, FEATHER, 1000, 2))
        server.logout("seller")
        placed(place(buyer, BUY, LOGS, 3, 10))
        server.messages.clear()
        server.login("seller")
        assertEquals(listOf("seller" to "Grand Exchange: Sold 3/5 x Logs."), server.messages)

        server.logout("seller")
        check(buyer.inventory.add(Item(COINS, 100)))
        placed(place(buyer, BUY, LOGS, 2, 10))
        server.messages.clear()
        server.login("seller")
        assertEquals(listOf("seller" to "Grand Exchange: Finished selling 5 x Logs."), server.messages)
    }
}
