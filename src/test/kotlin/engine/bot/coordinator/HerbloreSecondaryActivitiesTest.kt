package engine.bot.coordinator

import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradeItem
import api.bot.action.trading.BotTradePurpose
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.world
import com.google.gson.JsonParser
import engine.bot.coordinator.HerbloreSecondaryActivities.Place
import game.bot.scripts.CollectGroundItemBotScript
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.Position
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotMemory
import io.luna.game.model.mob.controller.PlayerController
import io.luna.util.parser.impl.WantedItemDefinitionFileParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

/**
 * Verifies where bots go for ingredients that grow in the world, and how much they bring home.
 *
 * @author cbartram
 */
class HerbloreSecondaryActivitiesTest {

    companion object {
        private const val COINS = 995
        private const val SNAPE_GRASS = 231

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            if (WantedItemDefinition.DEFAULT.size == 0) WantedItemDefinitionFileParser().run()
        }
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val traders = ArrayList<Pair<BotMarketplace, TradeBotScript>>()

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(75L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(75.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
    }

    @AfterEach
    fun restore() {
        traders.forEach { (market, trader) -> market.releaseTradingSpot(trader) }
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun gatherer(combat: Int = 60): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.username).thenReturn("gatherer")
        `when`(bot.combatLevel).thenReturn(combat)
        `when`(bot.position).thenReturn(BotMarketplace.VARROCK.arrival)
        `when`(bot.controllers.primary).thenReturn(PlayerController(bot))
        `when`(bot.asPlr()).thenReturn(bot)
        return bot
    }

    private fun source(id: Int) = HerbloreSecondaryActivities.sources.single { it.id == id }

    /**
     * Puts a brewer in a market who asks for [amount] snape grass.
     */
    private fun brewerAsksFor(amount: Int) {
        val market = BotMarketplace.VARROCK
        val brewer = InventoryProductionFixtures.bot()
        `when`(brewer.username).thenReturn("brewer$amount")
        `when`(brewer.position).thenReturn(market.arrival)
        InventoryProductionFixtures.inventory(brewer, Item(COINS, 100_000))
        val memory = BotMemory(brewer)
        `when`(brewer.memory).thenReturn(memory)
        BotTradeIntentions.recordStockTarget(brewer, SNAPE_GRASS, amount)
        val script = InventoryProductionFixtures.active(TradeBotScript(brewer, BotTradePurpose.BUY, market,
            purchaseTarget = Item(SNAPE_GRASS, amount), purchasePrice = 80,
            purchaseDeadline = System.currentTimeMillis() + 600_000L, asking = true))
        `when`(brewer.scriptStack.current()).thenReturn(script)
        fun set(name: String, value: Any) =
            TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)
        set("prepared", true)
        set("carriedOffer", mapOf(COINS to 100_000))
        set("expected", listOf(BotTradeItem(Item(SNAPE_GRASS, amount), 80, BotTradePurpose.BUY, brewer)))
        assertNotNull(market.reserveTradingSpot(script))
        traders += market to script
    }

    @Test
    fun everyPlaceHoldsTheSpawnsItCounts() {
        val spawns = JsonParser.parseString(Files.readString(Path.of("data/game/world/item_spawns.json"))).asJsonArray
            .map { it.asJsonObject }.filter { it.has("id") }.map { spawn ->
                val tile = spawn.getAsJsonObject("position")
                spawn.get("id").asInt to Position(tile.get("x").asInt, tile.get("y").asInt, tile.get("z").asInt)
            }
        for (source in HerbloreSecondaryActivities.sources) for (place in source.places)
            assertEquals(place.spawns, spawns.count { (id, tile) -> id == source.id && place.zone.area.contains(tile) },
                "${place.zone} for ${source.id}")
    }

    @Test
    fun weakBotsStayAwayFromMonsters() {
        val grass = source(SNAPE_GRASS)
        fun zones(combat: Int) = HerbloreSecondaryActivities.places(gatherer(combat), grass).map { it.zone }
        assertEquals(listOf(SubZone.CRAFTING_GUILD_SNAPE_GRASS), zones(3))
        assertTrue(SubZone.WATERBIRTH_SNAPE_GRASS_MIDDLE !in zones(30))
        assertEquals(grass.places.map { it.zone }, zones(60))
    }

    @Test
    fun eggsAreForThoseTheSpidersLeaveAlone() {
        fun places(combat: Int, id: Int) = HerbloreSecondaryActivities.places(gatherer(combat), source(id))
        assertTrue(places(68, 223).isEmpty())
        assertEquals(setOf(SubZone.VARROCK_SEWERS_SPIDER_EGGS, SubZone.ISAFDAR_SPIDER_NEST), places(69, 223).mapTo(HashSet()) { it.zone })
        assertEquals(listOf(SubZone.ISAFDAR_WHITE_BERRIES), places(69, 239).map { it.zone })
    }

    @Test
    fun aTripForBerriesBringsAnInventoryToo() {
        val trip = HerbloreSecondaryActivities.forBrewer(gatherer(), setOf(239), 30.minutes)!!
        assertEquals(mapOf(239 to 28), trip.stockTargets)
        assertEquals(listOf(SubZone.ISAFDAR_WHITE_BERRIES), trip.originalZones)
    }

    @Test
    fun collectorsSpreadOverThePlaces() {
        val full = Place(SubZone.WATERBIRTH_SNAPE_GRASS, 6)
        val empty = Place(SubZone.WATERBIRTH_SNAPE_GRASS_NORTH_WEST, 6)
        val chosen = (1..2_000).map {
            HerbloreSecondaryActivities.choosePlace(listOf(full, empty)) { zone -> if (zone == full.zone) 5 else 0 }
        }
        val crowded = chosen.count { it == full }
        assertTrue(crowded in 150..450, "One in seven should go to the crowded place, not $crowded of 2,000.")
        assertNull(HerbloreSecondaryActivities.choosePlace(emptyList()) { 0 })
    }

    @Test
    fun aBrewerFetchesAnInventoryOfWhatItLacks() {
        val bot = gatherer()
        InventoryProductionFixtures.bank(bot, Item(SNAPE_GRASS, 3))
        val trip = HerbloreSecondaryActivities.forBrewer(bot, setOf(SNAPE_GRASS, 227), 30.minutes)!!
        assertEquals(mapOf(SNAPE_GRASS to 31), trip.stockTargets)
        assertNull(HerbloreSecondaryActivities.forBrewer(bot, setOf(227), 30.minutes), "Vials of water grow nowhere.")

        InventoryProductionFixtures.bank(bot, Item(SNAPE_GRASS, 53))
        assertNull(HerbloreSecondaryActivities.forBrewer(bot, setOf(SNAPE_GRASS), 30.minutes), "It owns enough.")
    }

    @Test
    fun theTargetFollowsWhatBrewersAskFor() {
        val bot = gatherer()
        val quiet = HerbloreSecondaryActivities.personalTarget(bot, SNAPE_GRASS)
        brewerAsksFor(20)
        val asked = HerbloreSecondaryActivities.personalTarget(bot, SNAPE_GRASS)
        assertTrue(asked >= quiet + 20, "quiet=$quiet asked=$asked")
        brewerAsksFor(1_000)
        assertTrue(HerbloreSecondaryActivities.personalTarget(bot, SNAPE_GRASS) <= 62, "The stock limit still counts.")
    }

    @Test
    fun aKnownShortageIsReasonEnoughWithoutABuyer() {
        val trips = (1..40).mapNotNull { HerbloreSecondaryActivities.profit(gatherer(), 30.minutes) }
            .filterIsInstance<CollectGroundItemBotScript>().filter { SNAPE_GRASS in it.stockTargets }
        assertTrue(trips.isNotEmpty(), "Nobody sells snape grass, so somebody has to fetch it.")
        for (trip in trips) {
            assertEquals(28, trip.stockTargets.getValue(SNAPE_GRASS))
            assertTrue(trip.profitGathering!!.restocking)
            trip.profitGathering!!.release()
        }
    }

    @Test
    fun nobodyHoardsForAShortage() {
        val bot = gatherer()
        InventoryProductionFixtures.bank(bot, Item(SNAPE_GRASS, 56))
        repeat(40) {
            val trip = HerbloreSecondaryActivities.profit(bot, 30.minutes) as? CollectGroundItemBotScript
            assertTrue(trip == null || SNAPE_GRASS !in trip.stockTargets)
        }
    }
}
