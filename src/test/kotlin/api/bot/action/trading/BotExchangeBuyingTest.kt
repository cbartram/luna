package api.bot.action.trading

import api.bot.action.incomingAmount
import api.bot.action.stockIdFor
import api.bot.action.trading.BotExchangeBuying.Want
import api.bot.script.BotCook
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import com.google.common.collect.Iterators
import engine.bot.coordinator.GoldAcquisitionCoordinator
import engine.bot.coordinator.RangedTrainingPlan
import engine.bot.gear.BotEquipmentPreferences
import engine.exchange.ExchangeOffer
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.player.item.consume.food.Food
import game.player.item.consume.potion.Potion
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.memory.BotMemory
import io.luna.game.model.mob.bot.memory.BotSupplyMemory.Stock
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.item.Item
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.item.economy.ItemPriceData
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import api.bot.action.BotItemSources
import api.bot.action.BotSupplySources
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import engine.bot.coordinator.MerchantingCoordinator
import game.bot.scripts.ExchangeVisitBotScript
import io.luna.game.model.mob.bot.script.BotScriptStack
import org.mockito.Mockito.mockingDetails
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.model.EntityState
import io.luna.game.model.mob.bot.brain.BotPersonality
import io.luna.game.model.mob.attr.Attribute
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

/**
 * What a bot offers to buy on the Grand Exchange, for how much, and which of its buy offers it ends.
 *
 * @author cbartram
 */
internal class BotExchangeBuyingTest {

    companion object {
        private const val RAW_LOBSTER = 377
        private const val ARROW_SHAFT = 52
        private const val TINDERBOX = 590
        private const val CHISEL = 1755
        private const val COAL = 453
        private const val SUPER_STRENGTH_4 = 2440
        private const val BRONZE_AXE = 1351
        private const val RUNE_AXE = 1359
        private const val IRON_SCIMITAR = 1323
        private const val BRONZE_SCIMITAR = 1321

        @JvmStatic
        @BeforeAll
        fun items() {
            InventoryProductionFixtures.initializeCombat()
            Items.initialize()
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld
    private val economy = mock(WorldEconomy::class.java)
    private val originalEconomy = world.economy
    private val prices = HashMap<Int, ItemPriceData>()
    private val shops = ArrayList<Shop>()
    private var sellers = 0

    @AfterEach
    fun restoreEconomy() {
        BotItemSources.reset()
        values.forEach { (id, value) -> worth(id, value) }
        `when`(world.economy).thenReturn(originalEconomy)
    }

    private fun withScreens(check: () -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun bot(coins: Int = 100_000, name: String = "alice", guide: Long = 40L): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(economy.getPrice(anyInt())).thenReturn(guide)
        `when`(economy.getRealPrice(anyInt())).thenReturn(guide.toDouble())
        `when`(economy.peekPrice(anyInt())).thenReturn(guide)
        `when`(economy.prices).thenReturn(prices)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        `when`(server.world.shops.values()).thenReturn(shops)
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        if (coins > 0) InventoryProductionFixtures.bank(bot, Item(COINS, coins))
        return bot
    }

    /** Somebody has traded the item a moment ago. */
    private fun traded(id: Int) {
        val data = mock(ItemPriceData::class.java)
        listOf("samples" to 5L, "lastUpdated" to System.currentTimeMillis()).forEach { (name, value) ->
            ItemPriceData::class.java.getField(name).apply { isAccessible = true }.set(data, value)
        }
        prices[id] = data
    }

    private fun saved(bot: Bot, vararg wants: Pair<Int, Int>) {
        `when`(bot.preferences.explicitWantedItemTargets).thenReturn(wants.toMap())
        for ((id, target) in wants) {
            val wanted = WantedItemDefinition(id, -1, target, -1, -1, WantedItemPriority.HIGH,
                WantedItemDefinition.DEFAULT_TAGS)
            `when`(bot.preferences.getExplicitWantedItem(id)).thenReturn(wanted)
        }
    }

    private fun bids(bot: Bot, most: Int = 20, share: Double = 0.5) =
        BotExchangeBuying.bids(bot, most, share = share, minimum = 1)

    private fun logs(bot: Bot) = bids(bot).filter { it.itemId == LOGS }

    private fun offer(bot: Bot, bid: BotExchangeBuying.Bid) {
        BotExchangeBuying.remember(bot, bid)
        place(bot, OfferType.BUY, bid.itemId, bid.quantity, bid.price)
    }

    private fun place(bot: Bot, type: OfferType, id: Int, quantity: Int, price: Int) {
        val session = server.service.open(bot)
        session.setUp(type)
        session.itemId = id
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    /** The definitions of the fixtures have no values, which shops and alchemy go by. */
    private fun worth(id: Int, value: Int) {
        val field = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        values.putIfAbsent(id, field.getInt(ItemDefinition.ALL.retrieve(id)))
        field.setInt(ItemDefinition.ALL.retrieve(id), value)
    }

    private val values = HashMap<Int, Int>()

    private fun stock(id: Int, amount: Int, general: Boolean = false, name: String = "Shop") {
        val shop = Shop(server.world, name, RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        shop.isGeneralStore = general
        check(shop.items.add(Item(id, amount)))
        val seller = mock(Npc::class.java)
        `when`(seller.id).thenReturn(522)
        shop.registerNpcSeller(Shop.NpcSeller(seller.id, 2, null, null))
        shops += shop
    }

    /** Another account sells [quantity] of an item, which fills the buy offers for it. */
    private fun fill(id: Int, quantity: Int) {
        // Notes, so that any amount fits into the inventory of the seller.
        val noted = ItemDefinition.ALL.retrieve(id).notedId.orElse(id)
        val seller = server.create("seller${++sellers}", listOf(Item(noted, quantity)))
        place(seller, OfferType.SELL, id, quantity, 1)
    }

    private fun temporary(bot: Bot, id: Int, target: Int) {
        val wanted = WantedItemDefinition(id, -1, target, -1, -1, WantedItemPriority.HIGH,
            WantedItemDefinition.DEFAULT_TAGS)
        `when`(bot.preferences.temporaryWantedItems).thenAnswer {
            Iterators.unmodifiableIterator(listOf(wanted).iterator())
        }
        `when`(bot.preferences.getWantedItem(id)).thenReturn(wanted)
    }

    private fun training(bot: Bot, id: Int, target: Int) {
        val supplies = BotMemory(bot).supplies
        `when`(bot.memory.supplies).thenReturn(supplies)
        supplies.remember(Skill.FLETCHING, 99, 0, mapOf(id to Stock(1, target)), 60 * 60_000L)
    }

    /** A bot with a potion need that is not urgent: it has the least that it needs, and less than it wants. */
    private fun potions(bot: Bot) {
        BotPotionDemand.request(bot, Potion.SUPER_STRENGTH)
        InventoryProductionFixtures.bank(bot, Item(SUPER_STRENGTH_4, 2))
    }

    /** What the bot goes shopping for of an item, or `null` if it does not. */
    private fun shopping(bot: Bot, id: Int): Int? = (BotTradeIntentions.purchases(bot).find { it.id == id }
        ?: BotTradeBuyingPolicy.demand(bot, id))?.target

    /**
     * The open offer leaves the shopping list as it is, what it bought lowers it, and once the bot has the goods from
     * elsewhere the offer is ended.
     */
    private fun followsAWant(bot: Bot, want: Want, item: Int? = null, part: Int = 0) {
        val bid = bids(bot).first { it.want == want && (item == null || it.itemId == item) }
        val before = checkNotNull(shopping(bot, bid.itemId)) { "$want is not on the shopping list" }

        offer(bot, bid)

        assertEquals(before, shopping(bot, bid.itemId), "$want: an open offer is only a hope")
        assertTrue(bids(bot).none { it.itemId == bid.itemId }, "$want: not offered for twice")
        assertTrue(BotExchangeBuying.endings(bot, false).none { it.itemId == bid.itemId })
        if (part > 0) {
            fill(bid.itemId, part)
            assertEquals(part.toLong(), bot.incomingAmount(bid.itemId))
            assertEquals(before - part, shopping(bot, bid.itemId), "$want: lowered by what was bought")
        }
        InventoryProductionFixtures.bank(bot, Item(bid.itemId, bid.target))
        assertTrue(BotExchangeBuying.endings(bot, false).any { it.itemId == bid.itemId }, "$want: it has the goods")
    }

    @Test
    fun aSavedTargetStaysOnTheShoppingListUntilTheGoodsAreThere() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        followsAWant(bot, Want.SAVED, LOGS, part = 30)
    }

    @Test
    fun aTrainingSupplyStaysOnTheShoppingList() = withScreens {
        val bot = bot()
        traded(LOGS)
        training(bot, LOGS, 100)
        followsAWant(bot, Want.TRAINING, LOGS, part = 30)
    }

    @Test
    fun aTemporaryWantStaysOnTheShoppingList() = withScreens {
        val bot = bot()
        temporary(bot, LOGS, 100)
        followsAWant(bot, Want.TEMPORARY, LOGS, part = 30)
    }

    @Test
    fun equipmentStaysOnTheShoppingList() = withScreens {
        followsAWant(bot(), Want.GEAR)
    }

    @Test
    fun potionsStayOnTheShoppingList() = withScreens {
        val bot = bot()
        potions(bot)
        followsAWant(bot, Want.POTION)
    }

    @Test
    fun whatAnActivityNeedsStaysOnTheShoppingList() = withScreens {
        val bot = bot()
        traded(LOGS)
        BotTradeIntentions.recordStockTarget(bot, LOGS, 100)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 10))
        followsAWant(bot, Want.ACTIVITY, LOGS, part = 30)
    }

    @Test
    fun anOfferForFoodIsEndedOnceTheBotHasEnoughOfAnotherKind() = withScreens {
        val bot = bot()
        BotTradeIntentions.requestFood(bot)
        InventoryProductionFixtures.bank(bot, Item(Food.SHRIMP.id, 20))
        val bid = bids(bot, share = 1.0).single { it.want == Want.FOOD }
        offer(bot, bid)
        assertTrue(BotExchangeBuying.endings(bot, false).none { it.itemId == bid.itemId })

        InventoryProductionFixtures.bank(bot, Item(BotFoodDemand.alternatives(bot).first { it != bid.itemId }, 100))

        assertTrue(BotExchangeBuying.endings(bot, false).any { it.itemId == bid.itemId })
    }

    @Test
    fun aSavedTargetThatIsReachedIsNotWhatAnotherNeedAsksFor() = withScreens {
        val bot = bot()
        traded(LOGS)
        saved(bot, LOGS to 10)
        training(bot, LOGS, 100)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 20))

        val bid = bids(bot).single { it.itemId == LOGS }

        assertEquals(Want.TRAINING, bid.want)
        assertNotNull(BotExchangeBuying.stillWanted(bot, bid, minimum = 1))
    }

    @Test
    fun everyBidIsStillWantedRightAfter() = withScreens {
        val bot = bot()
        traded(LOGS)
        saved(bot, FEATHER to 100)
        training(bot, LOGS, 100)
        temporary(bot, COAL, 20)
        potions(bot)
        BotTradeIntentions.recordStockTarget(bot, TINDERBOX, 20)
        InventoryProductionFixtures.bank(bot, Item(TINDERBOX, 15))
        BotTradeIntentions.requestFood(bot)
        InventoryProductionFixtures.bank(bot, Item(Food.SHRIMP.id, 20))
        BotTradeIntentions.recordToolUpgrade(bot, setOf(BRONZE_AXE, RUNE_AXE), RUNE_AXE)

        val bids = bids(bot, share = 1.0)

        for (bid in bids) assertNotNull(BotExchangeBuying.stillWanted(bot, bid, minimum = 1), "$bid")
        assertTrue(bids.map { it.want }.containsAll(listOf(Want.SAVED, Want.TRAINING, Want.TEMPORARY, Want.POTION,
            Want.GEAR, Want.ACTIVITY)), "${bids.map { it.want to it.itemId }}")
    }

    @Test
    fun whatABotOffersToBuyItDoesNotSell() = withScreens {
        val bot = bot()
        InventoryProductionFixtures.bank(bot, Item(LOGS, 500))
        assertTrue(BotExchangeSelling.lots(bot, minimum = 1, most = 8).any { it.itemId == LOGS })

        place(bot, OfferType.BUY, LOGS, 10, 3)

        assertTrue(BotExchangeSelling.lots(bot, minimum = 1, most = 8).none { it.itemId == LOGS })
    }

    @Test
    fun aSellingVisitTakesTheLastSlotForASale() = withScreens {
        val bot = bot()
        saved(bot, CHISEL to 10)
        InventoryProductionFixtures.inventory(bot, Item(LOGS_NOTE, 70))
        repeat(7) { place(bot, OfferType.SELL, LOGS, 10, 1_000) }
        InventoryProductionFixtures.bank(bot, Item(FEATHER, 1_000))
        var now = 100 * 60 * 60_000L
        BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.99 }, { 0.5 })
        now += 60 * 60_000L

        val visit = BotExchangeSelling.plan(bot, now, { 1.0 }, { 0.0 }, { 0.5 })

        assertEquals(listOf(FEATHER), visit.sales.map { it.itemId }, "$visit")
        assertTrue(visit.buys.isEmpty(), "$visit")
    }

    private fun weapon(bot: Bot, price: Long) {
        val slot = "gear:${BotEquipmentPreferences.planningPurpose(bot).name}:${Equipment.WEAPON}"
        `when`(economy.getPrice(IRON_SCIMITAR)).thenReturn(price)
        BotGearDemand.record(bot, slot, IRON_SCIMITAR, listOf(IRON_SCIMITAR), spendingLimit = 0)
    }

    private var rangedWeapon = 0
    private var weapons = 1

    /** A bot with a planned Ranged visit, for which it lacks the weapon. */
    private fun rangedBot(coins: Int): Bot {
        val bot = bot(coins = coins)
        `when`(bot.skill(Skill.RANGED).staticLevel).thenReturn(1)
        val kit = checkNotNull(RangedTrainingPlan.plan(bot, 5.minutes)) { "no kit to plan" }
        rangedWeapon = kit.weapon
        weapons = checkNotNull(kit.targets[kit.weapon])
        return bot
    }

    /** Every item costs a coin, except the weapons of the kit, which cost [total] together. */
    private fun weaponCosts(total: Long) {
        `when`(economy.getPrice(anyInt())).thenAnswer {
            if (it.getArgument<Int>(0) == rangedWeapon) total / weapons else 1L
        }
    }

    /** Ends what the errand of a bot that is short of coins ends, as its visit does, and collects. */
    private fun endShortOfCoins(bot: Bot): List<BotExchangeBuying.Ending> {
        assertTrue(GoldAcquisitionCoordinator.needsCoins(bot))
        BotExchangeSelling.errand(bot, 100 * 60 * 60_000L, { 1.0 }, { 0.0 }, { 0.5 }, short = true)
        val endings = BotExchangeSelling.errand(bot, 101 * 60 * 60_000L, { 1.0 }, { 0.0 }, { 0.5 },
            short = GoldAcquisitionCoordinator.needsCoins(bot)).endings
        val session = server.service.open(bot)
        for (ending in endings) {
            session.abort(server.service.offersOf("alice").single { it.id == ending.offerId }.slot)
            server.settle()
            BotExchangeBuying.giveUp(bot, ending.itemId)
        }
        session.collectAll(toBank = true)
        session.close()
        server.settle()
        return endings
    }

    @Test
    fun aBotWhoseWeaponWouldBecomeTooExpensivePlacesNoOffer() = withScreens {
        val bot = bot(coins = 20_000)
        saved(bot, LOGS to 1_000)
        val all = BotGearDemand.equipmentAllowance(bot).toLong()

        weapon(bot, all)

        assertFalse(BotGearDemand.needsFunding(bot), "it has the coins for it")
        assertEquals(0L, BotExchangeBuying.budget(bot, 0.5))
        assertTrue(bids(bot).isEmpty())
        weapon(bot, all / 4)
        assertTrue(BotExchangeBuying.budget(bot, 0.5) > 0, "a cheap one leaves room for offers")
    }

    @Test
    fun aWeaponNeedEndsOffersThatHoldItsCoinsAndTheyAreNotPlacedAgain() = withScreens {
        val bot = bot(coins = 20_000)
        saved(bot, LOGS to 100, FEATHER to 100)
        val price = BotGearDemand.equipmentAllowance(bot).toLong() * 9 / 10
        for (bid in bids(bot).filter { it.want == Want.SAVED }) offer(bot, bid)
        fill(LOGS, 30)

        weapon(bot, price)

        assertEquals(setOf(LOGS, FEATHER), endShortOfCoins(bot).map { it.itemId }.toSet())
        assertFalse(BotGearDemand.needsFunding(bot), "the coins are back")
        saved(bot, LOGS to 100, FEATHER to 100, CHISEL to 10)
        val left = BotExchangeBuying.budget(bot, 0.5)
        assertFalse(BotGearDemand.needsFunding(bot, left))
        assertTrue(bids(bot).none { it.itemId == LOGS || it.itemId == FEATHER })
        assertTrue(bids(bot).sumOf { it.worth } <= left)
    }

    @Test
    fun whatIsAboveTheNeedOfARangedKitCanGoIntoOffers() = withScreens {
        val bot = rangedBot(20_000)
        saved(bot, LOGS to 1_000)

        weaponCosts(15_000L)

        assertFalse(RangedTrainingPlan.needsFunding(bot))
        val left = BotExchangeBuying.budget(bot, 0.5)
        assertTrue(left in 1 until BotCashBudget.optionalCoins(bot), "$left")
        assertFalse(RangedTrainingPlan.needsFunding(bot, left))
        val step = BotCashBudget.optionalCoins(bot) / 32 + 1
        assertTrue(RangedTrainingPlan.needsFunding(bot, left + step), "it is about all that is above the need")
        assertTrue(bids(bot).sumOf { it.worth } in 1..left)
    }

    @Test
    fun aRangedKitEndsOffersThatHoldItsCoinsAndTheyAreNotPlacedAgain() = withScreens {
        val bot = rangedBot(20_000)
        weaponCosts(250L)
        saved(bot, LOGS to 100, FEATHER to 100)
        for (bid in bids(bot).filter { it.want == Want.SAVED }) offer(bot, bid)
        fill(LOGS, 30)

        weaponCosts(15_000L)

        assertEquals(setOf(LOGS, FEATHER), endShortOfCoins(bot).map { it.itemId }.toSet())
        assertFalse(RangedTrainingPlan.needsFunding(bot))
        saved(bot, LOGS to 100, FEATHER to 100, CHISEL to 10)
        assertTrue(bids(bot).none { it.itemId == LOGS || it.itemId == FEATHER })
    }

    @Test
    fun whatTheBotGotOnTheWayIsNotOfferedFor() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        val bid = bids(bot).single { it.itemId == LOGS }
        assertEquals(100, bid.quantity)

        InventoryProductionFixtures.bank(bot, Item(LOGS, 60))

        val still = checkNotNull(BotExchangeBuying.stillWanted(bot, bid, minimum = 1))
        assertEquals(40, still.quantity)
        assertEquals(60, still.owned)
    }

    @Test
    fun foodThatTheBotGotOnTheWayIsNotOfferedFor() = withScreens {
        val bot = bot()
        BotTradeIntentions.requestFood(bot)
        InventoryProductionFixtures.bank(bot, Item(Food.SHRIMP.id, 14))
        val bid = bids(bot, share = 1.0).single { it.want == Want.FOOD }
        val other = BotFoodDemand.alternatives(bot).first { it != bid.itemId }

        InventoryProductionFixtures.bank(bot, Item(other, bid.quantity - 2))

        assertEquals(2, checkNotNull(BotExchangeBuying.stillWanted(bot, bid, minimum = 1)).quantity)
    }

    @Test
    fun potionsThatTheBotGotOnTheWayAreNotOfferedFor() = withScreens {
        val bot = bot()
        potions(bot)
        val bid = bids(bot, share = 1.0).single { it.want == Want.POTION }
        val missing = bid.target - bid.owned
        check(missing > 1) { "$bid" }

        InventoryProductionFixtures.bank(bot, Item(bid.itemId, missing - 1))

        assertEquals(1, checkNotNull(BotExchangeBuying.stillWanted(bot, bid, minimum = 1)).quantity)
    }

    @Test
    fun aWantBecomesOneOfferAndNotASecondOneAtTheNextVisit() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        val bid = bids(bot).single { it.itemId == LOGS }
        assertEquals(100, bid.quantity)
        assertEquals(Want.SAVED, bid.want)

        offer(bot, bid)

        assertTrue(bids(bot).none { it.itemId == LOGS })
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty(), "the want is still there")
    }

    @Test
    fun aShortLivedNeedIsNotOfferedForWhileAShopSellsItForNoMore() = withScreens {
        val bot = bot()
        traded(LOGS)
        BotTradeIntentions.recordStockTarget(bot, LOGS, 100)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 50))
        assertNotNull(bids(bot).find { it.itemId == LOGS })

        stock(LOGS, 1_000)

        assertNull(bids(bot).find { it.itemId == LOGS }, "logs cost a few coins in a shop")
    }

    @Test
    fun theFirstBidGoesByPatienceAndUrgencyAndIsNeverAboveAShopOrTheCostOfMaking() = withScreens {
        val patient = (1..40).map { BotExchangeBuying.biddingPrice(bot(name = "buyer$it", guide = 1_000L), LOGS) }
        val urgent = (1..40).map {
            BotExchangeBuying.biddingPrice(bot(name = "buyer$it", guide = 1_000L), LOGS, urgent = true)
        }
        assertTrue(patient.all { it in 900..1_100 }, "$patient")
        assertTrue(urgent.all { it in 1_000..1_100 }, "$urgent")
        assertTrue(patient.toSet().size > 5 && urgent.toSet().size > 5, "$patient $urgent")

        val bot = bot(guide = 1_000L)
        // A lasting want bids a little less than the shop, a short lived one as much as it at most.
        assertEquals(665, BotExchangeBuying.biddingPrice(bot, LOGS, shop = 700L))
        assertEquals(700, BotExchangeBuying.biddingPrice(bot, LOGS, shop = 700L, lasting = false))
        assertEquals(600, BotExchangeBuying.biddingPrice(bot, LOGS, shop = 700L, making = 600L))
        assertEquals(0, BotExchangeBuying.biddingPrice(bot, LOGS, guide = 0L))
    }

    @Test
    fun aLastingWantIsOfferedForBelowTheShopThatSellsIt() = withScreens {
        val bot = bot()
        worth(IRON_SCIMITAR, 112)
        stock(IRON_SCIMITAR, 100)
        val asks = BotSupplySources.reachableQuote(bot, IRON_SCIMITAR, 1)!!.maximumUnitPrice.toLong()
        `when`(economy.peekPrice(anyInt())).thenReturn(asks)
        saved(bot, IRON_SCIMITAR to 1)

        val bid = bids(bot).single { it.itemId == IRON_SCIMITAR }

        assertTrue(bid.price < asks, "$bid, the shop asks $asks")
        assertTrue(BotExchangeSelling.askingPrice(bot, IRON_SCIMITAR, asks) < asks, "a seller has to be under it too")
        `when`(economy.peekPrice(anyInt())).thenReturn(asks * 3)
        assertTrue(bids(bot).single { it.itemId == IRON_SCIMITAR }.price < asks, "also far under the guide price")
    }

    /** A saved target of [target] logs with a standing offer of [price] for each of [quantity]. */
    private fun standing(coins: Int, guide: Long, target: Int, quantity: Int, price: Int): Bot {
        val bot = bot(coins = coins, guide = guide)
        saved(bot, LOGS to target)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(quantity = quantity, price = price))
        return bot
    }

    private fun moveGuide(guide: Long) {
        `when`(economy.peekPrice(anyInt())).thenReturn(guide)
    }

    private fun ending(bot: Bot) = BotExchangeBuying.endings(bot, false).single()

    @Test
    fun aBidOverTwiceAFallenGuidePriceComesDownAtTheNextVisit() = withScreens {
        val bot = standing(coins = 100_000, guide = 100L, target = 10, quantity = 10, price = 200)
        moveGuide(60L)

        val ending = ending(bot)

        assertEquals(120 to 10, ending.bid?.let { it.price to it.quantity }, ending.why)
    }

    @Test
    fun aBidAtTheMostThatItsBotPaysIsNotReplacedAtEveryVisit() = withScreens {
        val bot = standing(coins = 100_000, guide = 60L, target = 10, quantity = 10, price = 120)
        repeat(3) {
            server.now += 60_000L
            assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
        }
    }

    @Test
    fun aBidThatIsOneCoinOverTheMostStands() = withScreens {
        val bot = standing(coins = 100_000, guide = 100L, target = 10, quantity = 10, price = 121)
        moveGuide(60L)
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())

        moveGuide(59L)
        assertEquals(118, ending(bot).bid?.price)
    }

    @Test
    fun aBidForMoreCoinsThanTheShareIsNowKeepsItsPriceWithFewerItems() = withScreens {
        val bot = standing(coins = 4_000, guide = 60L, target = 10, quantity = 10, price = 100)
        check(bot.bank.removeExactly(Item(COINS, 1_000)))

        val ending = ending(bot)

        assertEquals(100 to 7, ending.bid?.let { it.price to it.quantity }, ending.why)
    }

    @Test
    fun aBidForManyStaysWhileAllOfItIsAtMostAFifthOverTheShare() = withScreens {
        val bot = standing(coins = 4_000, guide = 10L, target = 100, quantity = 100, price = 10)

        check(bot.bank.removeExactly(Item(COINS, 200)))

        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
    }

    @Test
    fun aBidForManyShrinksOnceAllOfItIsMoreThanAFifthOverTheShare() = withScreens {
        val bot = standing(coins = 4_000, guide = 10L, target = 100, quantity = 100, price = 10)

        check(bot.bank.removeExactly(Item(COINS, 800)))

        val ending = ending(bot)
        assertEquals(10 to 80, ending.bid?.let { it.price to it.quantity }, ending.why)
    }

    @Test
    fun aBidEndsWhenAShopSellsForLessThanSellersTake() = withScreens {
        // The safety limit keeps all bots at 48 coins or more.
        `when`(economy.usualPrice(LOGS)).thenReturn(240L)
        val bot = standing(coins = 100_000, guide = 60L, target = 10, quantity = 10, price = 60)
        shopAt(amount = 100, price = 20)

        val ending = ending(bot)

        assertNull(ending.bid, ending.why)
        assertTrue(ending.givesUp)
    }

    /** A shop that has [amount] logs and asks [price] for each. */
    private fun shopAt(amount: Int, price: Int) {
        stock(LOGS, amount)
        // What a shop asks is kept for a while, so the value is found by asking the shop itself.
        val shop = shops.last()
        worth(LOGS, (1..1_000).first {
            worth(LOGS, it)
            shop.computeBuyValue(shop.stockIdFor(LOGS), 1).asInt == price
        })
    }

    /** Somebody else asks [price] for each of [quantity] logs. */
    private fun seller(quantity: Int, price: Int) {
        val noted = ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS)
        val other = server.create("seller", listOf(Item(noted, quantity)))
        place(other, OfferType.SELL, LOGS, quantity, price)
    }

    @Test
    fun aNewBidComesDownToTheShopThatHasTheQuantityAtItsPrice() = withScreens {
        val bot = bot(coins = 4_000, guide = 100L)
        saved(bot, LOGS to 100)
        BotExchangePricing.remember(bot, OfferType.BUY, LOGS, 10)
        shopAt(amount = 60, price = 50)
        seller(quantity = 250, price = 100)

        val bid = bids(bot).single { it.itemId == LOGS }

        assertEquals(48 to 20, bid.price to bid.quantity)
    }

    @Test
    fun aRaisedBidComesDownToTheShopThatHasTheQuantityAtItsPrice() = withScreens {
        val bot = standing(coins = 4_000, guide = 100L, target = 100, quantity = 100, price = 10)
        shopAt(amount = 60, price = 50)
        seller(quantity = 250, price = 100)

        val ending = ending(bot)

        assertEquals(48 to 20, ending.bid?.let { it.price to it.quantity }, ending.why)
    }

    @Test
    fun aGeneralStoreOnlyKeepsABidLowWhenItSellsAllThatIsWanted() = withScreens {
        val bot = bot()
        worth(IRON_SCIMITAR, 112)
        stock(IRON_SCIMITAR, 1, general = true)
        val asks = BotSupplySources.reachableQuote(bot, IRON_SCIMITAR, 1)!!.maximumUnitPrice.toLong()
        `when`(economy.peekPrice(anyInt())).thenReturn(asks * 3)

        saved(bot, IRON_SCIMITAR to 2)
        assertTrue(bids(bot).single { it.itemId == IRON_SCIMITAR }.price > asks, "one piece is not all of it")

        saved(bot, IRON_SCIMITAR to 1)
        assertTrue(bids(bot).single { it.itemId == IRON_SCIMITAR }.price < asks, "the store has all of it")
    }

    /** A general merchant that has sold [quantity] logs by hand for [coins], if it has sold any. */
    private fun merchant(coins: Int = 100_000, sold: Long? = 1_000L, quantity: Int = 10): Bot {
        val bot = bot(coins, name = "carol", guide = 100L)
        `when`(bot.preferences.isMerchant).thenReturn(true)
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        if (sold != null) bot.memory.market.traded(LOGS, false, quantity, sold, System.currentTimeMillis())
        return bot
    }

    private fun bought(id: Long, quantity: Int, coins: Long) = ExchangeOffer(id, "carol", OfferType.BUY, LOGS,
        quantity, (coins / quantity).toInt(), 0, 0L, quantity, coins, state = OfferState.FINISHED)

    private fun holding(bot: Bot) = BotExchangeMerchant.holding(bot, LOGS)

    /** Tells merchants of what they collect, as the server does. */
    private fun listen() = server.service.addSavedListener { BotExchangeMerchant.heard(server.world, it) }

    private fun collect(bot: Bot) {
        val slot = server.service.offersOf(bot.username).single().slot
        val session = server.service.open(bot)
        session.collect(slot, toBank = true)
        session.close()
        server.settle()
    }

    @Test
    fun aMerchantOffersOnlyForWhatItHasSoldByHandAndPaysLess() = withScreens {
        assertTrue(bids(merchant(sold = null)).isEmpty(), "it has sold nothing")
        val bot = merchant()
        saved(bot, IRON_SCIMITAR to 1)

        val bid = bids(bot).single()

        assertEquals(LOGS, bid.itemId, "its own wants are not offered for")
        assertEquals(10, bid.quantity, "what it usually sells by hand")
        // 100 coins by hand less its margin of 5 percent, which is also 95 percent of the guide price.
        assertTrue(bid.price in 80..95, "$bid")
        server.exchange.taxPercent = 2
        // 98 coins are left of 100 after the tax, and 93 after the margin.
        assertTrue(bids(bot).single().price <= 93)
        server.exchange.taxPercent = null
        assertTrue(bids(merchant(sold = 800L)).isEmpty(), "no seller takes as little as it can pay")
    }

    @Test
    fun aMerchantHasATenthOfItsCapitalInAnItemAtMost() = withScreens {
        assertEquals(2, bids(merchant(coins = 2_500)).single().quantity)
        val stocked = merchant()
        InventoryProductionFixtures.bank(stocked, Item(LOGS, 11))
        assertTrue(bids(stocked).isEmpty(), "it has more than a lot of them already")
    }

    @Test
    fun aMerchantKeepsWhatItSellsByHandOffTheExchange() = withScreens {
        val bot = merchant()
        val now = System.currentTimeMillis()
        val later = now + 8 * 60 * 60_000L
        fun listed(time: Long = now) =
            BotExchangeMerchant.offerable(bot, time).filter { it.item.id == LOGS }.sumOf { it.item.amount }
        InventoryProductionFixtures.bank(bot, Item(LOGS, 10))
        assertEquals(0, listed(), "no more than it usually sells at once")
        InventoryProductionFixtures.bank(bot, Item(LOGS, 1))
        assertEquals(1, listed())
        BotExchangeMerchant.collected(bot, bought(1L, 10, 900L))
        assertEquals(0, listed(), "what it bought is young, and it keeps what it usually sells on top of it")
        assertEquals(11, listed(later))
        // 10 of its own and the 10 that it bought, and then some more.
        InventoryProductionFixtures.bank(bot, Item(LOGS, 9))
        assertEquals(0, listed(), "a sale would count for what it bought")
        InventoryProductionFixtures.bank(bot, Item(LOGS, 5))
        assertEquals(5, listed())
    }

    @Test
    fun damagedEntriesOfAMerchantAreLeftOut() = withScreens {
        val bot = merchant()
        @Suppress("UNCHECKED_CAST")
        fun write(field: String, text: String) {
            val attribute = BotExchangeMerchant::class.java.getDeclaredField(field).apply { isAccessible = true }
            bot.attributes()[attribute.get(BotExchangeMerchant) as Attribute<String>] = text
        }
        write("holdings", "x,1,2,3,4,5,6,7;$LOGS,0,900,0,0,0,0,0;$LOGS,5;$COAL,2,100,0,0,0,0,0")
        write("stops", "$LOGS;$LOGS,soon")

        assertEquals(listOf(COAL), BotExchangeMerchant.holdings(bot).map { it.itemId })
        assertEquals(0L, BotExchangeMerchant.unitCost(bot, LOGS))
        assertFalse(BotExchangeMerchant.stopped(bot, LOGS))
    }

    @Test
    fun aMerchantCountsWhatItCollectsAndWhatItSellsByHand() = withScreens {
        listen()
        val bot = merchant()
        val bid = bids(bot).single()
        offer(bot, bid)
        fill(LOGS, bid.quantity)
        assertEquals(bid.quantity.toLong(), BotMerchantMarket.positions(bot).single().stock)
        assertNull(holding(bot), "not before it is collected")

        collect(bot)

        val cost = bid.quantity * bid.price.toLong()
        assertEquals(bid.quantity to cost, holding(bot)!!.let { it.pieces to it.cost })
        assertEquals(bid.price.toLong(), BotExchangeMerchant.unitCost(bot, LOGS))
        assertTrue(BotExchangeSelling.askingPrice(bot, LOGS, 100L) >= bid.price, "not below what it cost")
        InventoryProductionFixtures.bank(bot, Item(LOGS, bid.quantity))
        assertTrue(bids(bot).isEmpty(), "none while some are not sold")

        BotOwnPrices.remember(bot, mapOf(LOGS to 4), mapOf(COINS to 440))
        holding(bot)!!.let {
            assertEquals(listOf(6L, 6L * bid.price, 4L, 4L * bid.price, 440L),
                listOf(it.pieces.toLong(), it.cost, it.sold.toLong(), it.spent, it.brought))
        }
        BotOwnPrices.remember(bot, mapOf(LOGS to 6), mapOf(COINS to 660))
        assertNull(holding(bot))
    }

    @Test
    fun aLotThatSoldOutOnTheExchangeIsNotWrittenOffBeforeItIsCollected() = withScreens {
        listen()
        val bot = merchant()
        val noted = ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS)
        // Twice at a loss, which only counts if the pieces were sold and not written off as gone.
        repeat(2) { round ->
            BotExchangeMerchant.collected(bot, bought(100L + round, 10, 900L))
            check(bot.inventory.add(Item(noted, 10)))
            place(bot, OfferType.SELL, LOGS, 10, 50)
            val buyer = server.create("buyer$round", listOf(Item(COINS, 1_000)))
            place(buyer, OfferType.BUY, LOGS, 10, 50)

            BotExchangeSelling.plan(bot, share = { 1.0 }, roll = { 0.0 })

            assertEquals(10, holding(bot)?.pieces, "its offer is still in a slot")
            collect(bot)
            assertNull(holding(bot))
        }
        assertTrue(BotExchangeMerchant.stopped(bot, LOGS))
    }

    @Test
    fun aSellOfferThatIsCollectedInTwoPartsCountsOnce() = withScreens {
        val bot = merchant()
        BotExchangeMerchant.collected(bot, bought(1L, 10, 900L))
        val part = ExchangeOffer(2L, "carol", OfferType.SELL, LOGS, 10, 100, 0, 0L, 4, 400L, tax = 8)
        BotExchangeMerchant.collected(bot, part)
        val ended = part.copy(filled = 6, coins = 600L, tax = 12, readyCoins = 100L, state = OfferState.ABORTED)
        BotExchangeMerchant.collected(bot, ended)
        BotExchangeMerchant.collected(bot, ended.copy(readyCoins = 0L))

        assertEquals(listOf(4L, 6L, 588L), holding(bot)!!.let { listOf(it.pieces.toLong(), it.sold.toLong(), it.brought) })
    }

    @Test
    fun aSecondPurchaseJoinsTheFirstAtTheAverageCost() = withScreens {
        val bot = merchant()
        BotExchangeMerchant.collected(bot, bought(1L, 10, 900L))
        BotExchangeMerchant.collected(bot, bought(2L, 5, 500L))
        assertEquals(15 to 1_400L, holding(bot)!!.let { it.pieces to it.cost })
        assertEquals(94L, BotExchangeMerchant.unitCost(bot, LOGS))

        BotExchangeMerchant.sold(bot, LOGS, 12, 1_200L, "by hand")

        assertEquals(3 to 280L, holding(bot)!!.let { it.pieces to it.cost })
    }

    @Test
    fun piecesThatTheMerchantNoLongerHasAreNeitherAProfitNorALoss() = withScreens {
        val bot = merchant()
        repeat(2) {
            BotExchangeMerchant.collected(bot, bought(1L + it, 10, 900L))
            InventoryProductionFixtures.bank(bot, Item(LOGS, 3))
            BotExchangeMerchant.settle(bot)
            assertEquals(3 to 270L, holding(bot)!!.let { held -> held.pieces to held.cost })
            check(bot.bank.removeExactly(Item(LOGS, 3)))
            BotExchangeMerchant.settle(bot)
            assertNull(holding(bot))
        }
        assertFalse(BotExchangeMerchant.stopped(bot, LOGS))
    }

    @Test
    fun aMerchantThatLosesOnAnItemTwiceLeavesItAlone() = withScreens {
        val bot = merchant()
        for (id in 1L..2L) {
            BotExchangeMerchant.collected(bot, bought(id, 10, 900L))
            assertFalse(BotExchangeMerchant.stopped(bot, LOGS))
            BotExchangeMerchant.sold(bot, LOGS, 10, 500L, "by hand")
        }

        assertTrue(BotExchangeMerchant.stopped(bot, LOGS))
        assertTrue(bids(bot).isEmpty())
    }

    @Test
    fun aStepUpKeepsAMerchantWithinATenthOfItsCapital() = withScreens {
        val bot = merchant(coins = 2_550)
        offer(bot, bids(bot).single().copy(price = 85, quantity = 3, target = 3))
        server.now += turn

        val next = checkNotNull(BotExchangeBuying.endings(bot, false).single().bid)

        assertTrue(next.price > 85, "$next")
        assertEquals(2, next.quantity)
    }

    @Test
    fun aMerchantThatShopsForItselfGoesToTheMarket() = withScreens {
        var tick = 0L
        fun visits(needs: Boolean): Boolean = (1..40).any {
            // Only a few visits are worked out in one tick.
            `when`(server.world.currentTick).thenReturn(++tick)
            val bot = merchant()
            val stack = mock(BotScriptStack::class.java)
            val overlays = AbstractOverlaySet(bot)
            `when`(bot.overlays).thenReturn(overlays)
            `when`(bot.scriptStack).thenReturn(stack)
            // A skiller shops for no equipment of its own, so it has no need unless it is given one.
            `when`(bot.preferences.isSkiller).thenReturn(true)
            // It owns what it would otherwise shop for, such as what a holiday brings, so it only needs what is saved.
            for (wanted in BotTradeIntentions.purchases(bot)) {
                InventoryProductionFixtures.bank(bot, Item(wanted.id, wanted.target))
            }
            if (needs) saved(bot, IRON_SCIMITAR to 1)
            MerchantingCoordinator.accept(bot)
            mockingDetails(stack).invocations.any { it.arguments.firstOrNull() is ExchangeVisitBotScript }
        }
        assertFalse(visits(needs = true))
        assertTrue(visits(needs = false))
    }

    @Test
    fun aPoorBotKeepsItsCoins() = withScreens {
        val poor = bot(coins = 900, name = "poor")
        saved(poor, LOGS to 1_000)
        assertEquals(0L, BotExchangeBuying.budget(poor, 0.5))
        assertTrue(bids(poor).isEmpty())

        val little = bot(coins = 1_100, name = "little")
        assertEquals(100L, BotExchangeBuying.budget(little, 0.5))
    }

    @Test
    fun atMostItsShareOfTheCoinsIsInOffersOverAllVisits() = withScreens {
        val bot = bot(coins = 100_000)
        saved(bot, LOGS to 100_000)
        val bid = bids(bot, share = 0.2).single { it.itemId == LOGS }
        assertTrue(bid.worth in 19_900L..20_000L, "${bid.worth}")

        offer(bot, bid)

        assertTrue(BotExchangeBuying.budget(bot, 0.2) < 100)
        assertEquals(0L, BotExchangeBuying.budget(bot, 0.0))
    }

    @Test
    fun whatAnActivityNeedsAtOnceIsNotOfferedFor() = withScreens {
        val bot = bot()
        BotTradeIntentions.recordStockTarget(bot, TINDERBOX, 1)
        assertTrue(bids(bot).none { it.itemId == TINDERBOX })

        traded(LOGS)
        BotTradeIntentions.recordStockTarget(bot, LOGS, 500)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 50))

        assertEquals(Want.ACTIVITY, bids(bot).single { it.itemId == LOGS }.want)
    }

    @Test
    fun equipmentThatNobodyTradedLatelyTakesAtMostTwoSlots() = withScreens {
        val bot = bot()
        val gear = bids(bot).filter { it.want == Want.GEAR }
        assertEquals(2, gear.size, "$gear")

        for (bid in gear) offer(bot, bid)
        assertTrue(bids(bot).none { it.want == Want.GEAR })

        traded(gear.first().itemId)
        assertEquals(1, bids(bot).count { it.want == Want.GEAR })
    }

    /** A saved target of logs that is offered for at a guide price of 1,000 coins. */
    private fun offered(): Pair<Bot, BotExchangeBuying.Bid> {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 20)
        val bid = bids(bot).single { it.itemId == LOGS }
        offer(bot, bid)
        return bot to bid
    }

    /** Longer than any bot waits for a step. */
    private val turn = 76 * 60_000L

    @Test
    fun aBuyOfferThatNothingWasSoldToMovesUpAStepAtItsTurn() = withScreens {
        val (bot, bid) = offered()
        server.now += 44 * 60_000L
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty(), "no bot is so quick")
        server.now += turn

        val ending = BotExchangeBuying.endings(bot, false).single()
        val next = checkNotNull(ending.bid) { ending.why }

        assertFalse(ending.givesUp)
        assertTrue(next.price - bid.price in 30..160, "from ${bid.price} to ${next.price}")
        assertEquals(bid.quantity, next.quantity)
        assertEquals(bid.key, next.key)
    }

    @Test
    fun aBuyOfferThatPaysTheMostItWillStaysForADayAndThenEnds() = withScreens {
        val bot = bot(guide = 1_000L)
        `when`(economy.usualPrice(LOGS)).thenReturn(240L)
        saved(bot, LOGS to 20)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(price = 1_200))
        server.now += turn
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
        server.now += BotExchangeBuying.AT_MOST_MILLIS

        val ending = BotExchangeBuying.endings(bot, false).single()

        assertTrue(ending.givesUp)
        assertNull(ending.bid)
        val later = System.currentTimeMillis()
        BotExchangeBuying.giveUp(bot, LOGS, later)
        assertTrue(BotExchangeBuying.gaveUp(bot, LOGS, later))
        assertFalse(BotExchangeBuying.gaveUp(bot, LOGS, later + BotExchangeBuying.GIVEN_UP_MILLIS))
    }

    @Test
    fun aBidRisesFromItsOwnPriceAndByMoreStepsAfterALongerTime() = withScreens {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 10)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(price = 1_500))
        val percent = BotExchangePricing.stepPercent(bot, LOGS)
        server.now += turn
        assertEquals(BotExchangeRules.raise(1_500, percent, 1.0, 1),
            BotExchangeBuying.endings(bot, false).single().bid?.price?.toLong())

        server.now += 20 * turn

        assertEquals(minOf(2_000, BotExchangeRules.raise(1_500, percent, 1.0, 6)),
            BotExchangeBuying.endings(bot, false).single().bid?.price?.toLong())
    }

    @Test
    fun aBidRisesFasterWhileOthersWantMuchAndNobodySells() = withScreens {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 10)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(price = 1_000))
        place(server.create("eve", listOf(Item(COINS, 100_000))), OfferType.BUY, LOGS, 100, 600)
        server.now += turn

        val next = checkNotNull(BotExchangeBuying.endings(bot, false).single().bid)

        assertEquals(BotExchangeRules.raise(1_000, BotExchangePricing.stepPercent(bot, LOGS), 2.0, 1),
            next.price.toLong())
    }

    @Test
    fun aBotHasAQuarterOfItsCoinsInAnOfferAndBuysFewerAsThePriceRises() = withScreens {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 100)
        val bid = bids(bot).single { it.itemId == LOGS }
        assertTrue(bid.worth <= 25_000 && bid.worth > 23_000, "$bid")
        offer(bot, bid)
        server.now += 20 * turn

        val next = checkNotNull(BotExchangeBuying.endings(bot, false).single().bid)

        assertTrue(next.price > bid.price && next.quantity < bid.quantity, "$bid then $next")
        assertTrue(next.worth <= 25_000, "$next")
    }

    @Test
    fun aCookNeverBidsMoreForRawFishThanTheMealsBring() = withScreens {
        val name = (0..1_000).map { "cook$it" }.first(BotCook::chosen)
        val bot = bot(name = name, guide = 1_000L)
        `when`(bot.username).thenReturn(name)
        `when`(bot.preferences.skills).thenReturn(setOf(Skill.COOKING))
        val cooking = bot.skill(Skill.COOKING)
        `when`(cooking.staticLevel).thenReturn(60)
        `when`(cooking.level).thenReturn(60)
        val most = BotCook.highestBid(bot, RAW_LOBSTER)
        assertTrue(most < 900, "$most")
        saved(bot, RAW_LOBSTER to 10)
        BotExchangePricing.remember(bot, OfferType.BUY, RAW_LOBSTER, 2_000)

        assertEquals(most, bids(bot).single { it.itemId == RAW_LOBSTER }.price.toLong())
    }

    @Test
    fun aBalancedBidGoesNoFurtherThanTheBandOverTheGuidePrice() = withScreens {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 10)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(price = 1_080))
        place(server.create("eve", listOf(Item(ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS), 10))),
            OfferType.SELL, LOGS, 10, 1_500)
        server.now += 20 * turn

        assertEquals(1_100, BotExchangeBuying.endings(bot, false).single().bid?.price)
    }

    @Test
    fun aBidThatStaysAtTheEdgeOfItsBandForADayEnds() = withScreens {
        val bot = bot(guide = 1_000L)
        saved(bot, LOGS to 10)
        offer(bot, bids(bot).single { it.itemId == LOGS }.copy(price = 1_100))
        place(server.create("eve", listOf(Item(ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS), 10))),
            OfferType.SELL, LOGS, 10, 1_500)
        server.now += turn
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
        server.now += BotExchangeBuying.AT_MOST_MILLIS

        assertTrue(BotExchangeBuying.endings(bot, false).single().givesUp)
    }

    @Test
    fun makingOnlyCostsSomethingWhileTheMaterialsAreOnSale() = withScreens {
        val bot = bot()
        val fletching = bot.skill(Skill.FLETCHING)
        `when`(fletching.staticLevel).thenReturn(99)
        `when`(fletching.level).thenReturn(99)
        assertNull(BotExchangeBuying.makingCost(bot, ARROW_SHAFT))

        place(server.create("eve", listOf(Item(ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS), 10))),
            OfferType.SELL, LOGS, 10, 300)

        assertEquals(20L, BotExchangeBuying.makingCost(bot, ARROW_SHAFT))
        worth(LOGS, 30)
        stock(LOGS, 5)
        assertTrue(checkNotNull(BotExchangeBuying.makingCost(bot, ARROW_SHAFT)) < 20L, "a shop asks less")
    }

    @Test
    fun noBidGoesOverTwiceTheGuidePriceHoweverMuchIsWanted() = withScreens {
        val bot = bot(guide = 100L)
        place(server.create("eve", listOf(Item(COINS, 100_000))), OfferType.BUY, LOGS, 500, 100)
        place(server.create("mal", listOf(Item(ItemDefinition.ALL.retrieve(LOGS).notedId.orElse(LOGS), 1))),
            OfferType.SELL, LOGS, 1, 199)
        saved(bot, LOGS to 10)
        BotExchangePricing.remember(bot, OfferType.BUY, LOGS, 400)
        assertEquals(200, BotExchangeBuying.biddingPrice(bot, LOGS))
        assertNull(BotExchangeBook.bidMeeting(bot, LOGS, 40L, 80, 1_000L, 1))

        val bid = bids(bot).single { it.itemId == LOGS }
        offer(bot, bid.copy(price = 190))
        server.now += 20 * turn

        assertTrue(BotExchangeBuying.endings(bot, false).all { (it.bid?.price ?: 0) <= 200 })
    }

    @Test
    fun aBotAsksTheShopsForAsManyAsItCanPayFor() = withScreens {
        val bot = bot(coins = 2_000, guide = 100L)
        worth(LOGS, 60)
        stock(LOGS, 5)
        saved(bot, LOGS to 100)
        val shop = checkNotNull(BotExchangePricing.shopAsks(bot, LOGS, 5, reachable = true))

        val bid = bids(bot).single { it.itemId == LOGS }

        assertTrue(bid.price < shop, "$bid beside a shop that asks $shop")
    }

    @Test
    fun aMerchantThatPaysItsMostDoesNotWaitWithItsOffer() = withScreens {
        val bot = merchant()
        offer(bot, bids(bot).single().copy(price = 95))
        server.now += turn

        assertTrue(BotExchangeBuying.endings(bot, false).single().givesUp)
    }

    @Test
    fun aMerchantRemembersAPriceForSixHours() = withScreens {
        val bot = merchant()
        BotExchangePricing.remember(bot, OfferType.BUY, LOGS, 90, 1_000L)
        fun at(time: Long) = BotExchangePricing.rememberedPrice(bot, OfferType.BUY, LOGS, 100, time)

        assertEquals(90, at(1_000L + BotExchangePricing.MERCHANT_MILLIS - 1))
        assertNull(at(1_000L + BotExchangePricing.MERCHANT_MILLIS))
    }

    @Test
    fun aShopOnlyKeepsAPriceLowWhenTheShopsHaveTheAmount() = withScreens {
        val bot = bot()
        worth(LOGS, 100)
        stock(LOGS, 5)
        stock(LOGS, 3)

        assertNotNull(BotExchangePricing.shopAsks(bot, LOGS, 8, reachable = true))
        assertNull(BotExchangePricing.shopAsks(bot, LOGS, 9, reachable = true))
        assertNotNull(BotExchangePricing.shopAsks(bot, LOGS, 8))
        assertNull(BotExchangePricing.shopAsks(bot, LOGS, 9))
    }

    @Test
    fun aShopThatTheBotCanNotGoIntoLimitsNoPrice() = withScreens {
        val bot = bot()
        worth(LOGS, 100)
        stock(LOGS, 50, name = "Fishing Guild Shop.")
        val fishing = bot.skill(Skill.FISHING)
        `when`(fishing.level).thenReturn(67)
        assertNull(BotExchangePricing.shopAsks(bot, LOGS, 1))

        `when`(fishing.level).thenReturn(68)

        assertNotNull(BotExchangePricing.shopAsks(bot, LOGS, 1))
    }

    @Test
    fun whatIsNeededNowAndNobodySellsCountsAsWantedUntilItIsOfferedForOrOld() = withScreens {
        val bot = bot()
        val other = bot(name = "eve")
        BotExchangeNeeds.note(bot, LOGS, 50, 1_000L)

        assertEquals(50, BotExchangeNeeds.units(other, LOGS, now = 1_000L))
        assertEquals(0, BotExchangeNeeds.units(bot, LOGS, now = 1_000L))
        assertEquals(0, BotExchangeNeeds.units(other, LOGS, now = 1_000L + BotExchangeNeeds.MILLIS))
        BotExchangeNeeds.note(bot, LOGS, 50, 1_000L)
        BotExchangeNeeds.met(bot, LOGS)
        assertEquals(0, BotExchangeNeeds.units(other, LOGS, now = 1_000L))
    }

    @Test
    fun aBotStartsAtThePriceThatItRemembers() = withScreens {
        val bot = bot(guide = 1_000L)
        BotExchangePricing.remember(bot, OfferType.BUY, LOGS, 1_700)

        assertEquals(1_700, BotExchangeBuying.biddingPrice(bot, LOGS))
    }

    @Test
    fun anOfferThatWasFilledPartlyCountsFromItsLastTrade() = withScreens {
        val (bot, bid) = offered()
        server.now += turn
        fill(LOGS, 8)
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty(), "it has just traded")
        server.now += turn

        val next = checkNotNull(BotExchangeBuying.endings(bot, false).single().bid)

        assertEquals(bid.quantity - 8, next.quantity)
        assertTrue(next.price > bid.price)
    }

    @Test
    fun aStepThatIsDueIsAReasonForAnErrandAndTakesItsSlot() = withScreens {
        val (bot, _) = offered()
        var now = 100 * 60 * 60_000L
        BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })
        now += 60 * 60_000L
        val early = BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })
        assertTrue(early.endings.isEmpty(), "nothing is due: $early")
        server.now += turn
        now += 60 * 60_000L

        val visit = BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })

        assertEquals(1, visit.endings.size, "$visit")
        assertEquals(visit.endings.single().bid, visit.buys.first())
    }

    @Test
    fun anOfferWhoseWantIsMetInAnotherWayIsEndedAndOnlyOneThatWasPlacedForAWant() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        offer(bot, bids(bot).single { it.itemId == LOGS })
        place(bot, OfferType.BUY, FEATHER, 10, 3)

        InventoryProductionFixtures.bank(bot, Item(LOGS, 100), Item(FEATHER, 1_000))

        val ending = BotExchangeBuying.endings(bot, false).single()
        assertEquals(LOGS, ending.itemId)
        assertTrue("it has 100" in ending.why, ending.why)
        assertFalse(ending.givesUp)
    }

    @Test
    fun aBotThatIsShortOfCoinsEndsItsOffers() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        offer(bot, bids(bot).single { it.itemId == LOGS })

        assertEquals(LOGS, BotExchangeBuying.endings(bot, true).single().itemId)
        val visit = BotExchangeSelling.errand(bot, 100 * 60 * 60_000L, { 1.0 }, { 0.0 }, { 0.5 }, short = true)
        assertTrue(visit.isEmpty(), "its first errand is not due yet")
        val next = BotExchangeSelling.errand(bot, 101 * 60 * 60_000L, { 1.0 }, { 0.99 }, { 0.5 }, short = true)
        assertEquals(1, next.endings.size)
        assertTrue(next.sales.isEmpty() && next.buys.isEmpty())
    }

    @Test
    fun aBotWithSomethingToBuyAndNothingToSellGoes() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        var now = 100 * 60 * 60_000L
        BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })
        now += 60 * 60_000L

        assertTrue(BotExchangeSelling.plan(bot, now, { 1.0 }, { 0.0 }, { 0.5 }).isEmpty(), "not a selling visit")
        val visit = BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })

        assertTrue(LOGS in visit.buys.map { it.itemId }, "$visit")
        assertTrue(visit.sales.isEmpty())
    }

    @Test
    fun aVisitSellsFirstAndKeepsTwoSlotsForBuying() = withScreens {
        val bot = bot()
        saved(bot, FEATHER to 100, CHISEL to 10)
        traded(FEATHER)
        traded(CHISEL)
        // Six slots are taken by sales that nothing bought.
        InventoryProductionFixtures.inventory(bot, Item(LOGS_NOTE, 60))
        repeat(6) { place(bot, OfferType.SELL, LOGS, 10, 1_000) }
        InventoryProductionFixtures.bank(bot, Item(TINDERBOX, 50))
        var now = 100 * 60 * 60_000L
        BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })
        now += 60 * 60_000L

        val visit = BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }, { 0.5 })

        assertEquals(2, visit.buys.size, "$visit")
        assertTrue(visit.sales.isEmpty(), "$visit")
    }

    @Test
    fun aBuyOrderThatWasNotAnsweredKeepsItsWantAfterTheBotIsLoadedAgain() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        offer(bot, bids(bot).single { it.itemId == LOGS })
        BotExchangeBuying.prune(bot)

        val saved = bot.attributes().save()
        val loaded = AttributeMap().apply { load(saved) }
        `when`(bot.attributes()).thenReturn(loaded)

        InventoryProductionFixtures.bank(bot, Item(LOGS, 100))
        assertEquals(1, BotExchangeBuying.endings(bot, false).size)
    }

    @Test
    fun nothingIsOfferedForAnItemWithoutASourceThatNobodySells() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        BotItemSources.use(setOf(LOGS))

        assertTrue(logs(bot).isEmpty())
        place(server.create("dear", listOf(Item(Items.LOGS_NOTE, 10))), OfferType.SELL, LOGS, 10, 1_000)
        assertTrue(logs(bot).isEmpty(), "what is on sale costs more than it pays")
        BotItemSources.reset()
        assertEquals(100, logs(bot).single().quantity, "with a source it waits for all of them")
    }

    @Test
    fun whatIsOnSaleOfAnItemWithoutASourceIsBought() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        BotItemSources.use(setOf(LOGS))
        place(server.create("sam", listOf(Item(Items.LOGS_NOTE, 10))), OfferType.SELL, LOGS, 10, 1)

        val bid = logs(bot).single()

        assertEquals(10, bid.quantity, "and no offer stays behind for the rest")
        assertEquals(10, BotExchangeBuying.stillWanted(bot, bid, minimum = 1)!!.quantity)
        place(server.create("tom", emptyList()).also { InventoryProductionFixtures.bank(it, Item(COINS, 1_000)) },
            OfferType.BUY, LOGS, 10, 40)
        assertEquals(null, BotExchangeBuying.stillWanted(bot, bid, minimum = 1), "somebody else was first")
    }

    @Test
    fun anOpenOfferForAnItemWithoutASourceIsEnded() = withScreens {
        val bot = bot()
        saved(bot, LOGS to 100)
        offer(bot, logs(bot).single())
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
        BotItemSources.use(setOf(LOGS))

        val ending = BotExchangeBuying.endings(bot, false).single()

        assertEquals("nothing gives more of it", ending.why)
        assertFalse(ending.givesUp, "it buys what somebody sells later on")
        assertEquals(null, ending.bid)
    }

    @Test
    fun aMerchantOffersForNoStockThatNobodyCanSupply() = withScreens {
        val bot = merchant()
        BotItemSources.use(setOf(LOGS))

        assertTrue(logs(bot).isEmpty())
        place(server.create("sam", listOf(Item(Items.LOGS_NOTE, 3))), OfferType.SELL, LOGS, 3, 1)
        assertEquals(3, logs(bot).single().quantity)
    }

    @Test
    fun theEquipmentPlanWaitsForTheBestPieceThatCanBeHad() = withScreens {
        val bot = bot()
        val slot = "gear:${BotEquipmentPreferences.planningPurpose(bot).name}:${Equipment.WEAPON}"
        fun plan() = BotGearDemand.record(bot, slot, IRON_SCIMITAR, listOf(IRON_SCIMITAR, BRONZE_SCIMITAR),
            equipmentBudget = 10_000)!!
        assertEquals(IRON_SCIMITAR, plan().selected)
        BotItemSources.use(setOf(IRON_SCIMITAR))

        assertEquals(BRONZE_SCIMITAR, plan().selected)
        assertEquals(listOf(IRON_SCIMITAR, BRONZE_SCIMITAR), plan().alternatives, "it takes an offered one still")

        try {
            server.service.isEnabled = false
            assertEquals(IRON_SCIMITAR, plan().selected, "a closed exchange changes nothing")
        } finally {
            server.service.isEnabled = true
        }
        place(server.create("sam", listOf(Item(IRON_SCIMITAR, 1))), OfferType.SELL, IRON_SCIMITAR, 1, 40)
        assertEquals(IRON_SCIMITAR, plan().selected, "somebody sells one now")
    }

    @Test
    fun aBotDoesNotSaveForAPieceThatCannotBeHad() = withScreens {
        val bot = bot(coins = 20_000)
        weapon(bot, BotGearDemand.equipmentAllowance(bot) * 2L)
        assertTrue(BotGearDemand.needsFunding(bot))

        BotItemSources.use(setOf(IRON_SCIMITAR))

        assertFalse(BotGearDemand.needsFunding(bot))
    }

    @Test
    fun aPieceWithoutASourceThatAReachableShopHoldsIsChosen() = withScreens {
        val bot = bot()
        val slot = "gear:${BotEquipmentPreferences.planningPurpose(bot).name}:${Equipment.WEAPON}"
        BotItemSources.use(setOf(IRON_SCIMITAR))
        stock(IRON_SCIMITAR, 1, general = true)

        val need = BotGearDemand.record(bot, slot, IRON_SCIMITAR, listOf(IRON_SCIMITAR, BRONZE_SCIMITAR),
            equipmentBudget = 10_000)!!

        assertEquals(IRON_SCIMITAR, need.selected)
    }

    @Test
    fun theGearReviewAimsForAPieceThatCanBeHad() = withScreens {
        val bot = bot()
        val slot = "gear:${BotEquipmentPreferences.planningPurpose(bot).name}:${Equipment.WEAPON}"
        var tick = 0L
        fun aspiration(): Int {
            `when`(server.world.currentTick).thenReturn(++tick)
            BotEquipmentPreferences.progressionCandidates(bot)
            return BotGearDemand.current(bot).single { it.key == slot }.aspiration
        }
        val best = aspiration()
        BotItemSources.use(setOf(best))

        assertNotEquals(best, aspiration())
    }

    @Test
    fun gapsAreFilledWithPiecesThatCanBeHad() = withScreens {
        val bot = bot()
        val personality = mock(BotPersonality::class.java)
        `when`(personality.intelligence).thenReturn(1.0)
        `when`(bot.personality).thenReturn(personality)
        val best = BotEquipmentPreferences.completionCandidates(bot)
        assertTrue(best.isNotEmpty())
        BotItemSources.use(best.toSet())

        val next = BotEquipmentPreferences.completionCandidates(bot)

        assertTrue(next.isNotEmpty())
        assertTrue(next.none { it in best }, "$best $next")
    }
}
