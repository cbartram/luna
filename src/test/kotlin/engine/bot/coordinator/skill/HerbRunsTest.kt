package engine.bot.coordinator.skill

import api.bot.action.trading.BotMarketplace
import api.bot.script.BotHerbFarmer
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import com.google.gson.JsonObject
import game.bot.scripts.skills.FarmingBotScript
import game.skill.farming.Farming
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbPatchLocation.ARDOUGNE
import game.skill.farming.herb.HerbPatchLocation.CATHERBY
import game.skill.farming.herb.HerbPatchLocation.FALADOR
import game.skill.farming.herb.HerbPatchLocation.PORT_PHATASMYS
import game.skill.farming.herb.HerbSeed
import game.skill.farming.herb.HerbSeed.GUAM
import game.skill.farming.herb.HerbSeed.HARRALANDER
import game.skill.farming.herb.HerbSeed.MARRENTILL
import game.skill.farming.herb.HerbSeed.RANARR
import game.skill.farming.herb.HerbSeed.TARROMIN
import game.skill.farming.patch.CompostType
import game.skill.farming.patch.FarmingPatch
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Verifies which patches one trip visits, what it plants there and what it packs for all of them.
 *
 * @author cbartram
 */
class HerbRunsTest {

    companion object {
        private const val COMPOST = 6032
        private const val SUPERCOMPOST = 6034

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(30L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(30.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    /**
     * A gardener in Falador with an empty, weeded plot at every farm.
     */
    private fun gardener(level: Int, vararg stock: Item): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        val farming = bot.skill(Skill.FARMING)
        `when`(farming.staticLevel).thenReturn(level)
        `when`(farming.level).thenReturn(level)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.username).thenReturn("gardener")
        `when`(bot.combatLevel).thenReturn(50)
        `when`(bot.position).thenReturn(BotMarketplace.FALADOR_PARK.arrival)
        `when`(bot.preferences.canChooseActivity(any())).thenReturn(true)
        InventoryProductionFixtures.bank(bot, *stock)
        for (location in HerbPatchLocation.entries) patch(bot, location).weeds = 0
        return bot
    }

    private fun patch(bot: Bot, location: HerbPatchLocation): FarmingPatch = Farming.patches(bot).getValue(location)

    private fun sow(bot: Bot, location: HerbPatchLocation, seed: HerbSeed, stage: Int, dead: Boolean = false) {
        val patch = patch(bot, location)
        patch.plant(seed, System.currentTimeMillis())
        patch.stage = stage
        patch.dead = dead
        patch.lastUpdated = System.currentTimeMillis()
    }

    private fun visits(run: FarmingBotScript): Map<String, Int> =
        run.snapshot().visits.associate { it.location.key to it.seedId }

    private fun supplies(run: FarmingBotScript): Map<Int, Int> = run.preparationSupplies().associate { it.id to it.amount }

    @Test
    fun oneTripVisitsEveryPatchThatDoesNotGrow() {
        val bot = gardener(40, Item(RANARR.seedId, 10))
        sow(bot, FALADOR, GUAM, GUAM.stages)
        sow(bot, CATHERBY, GUAM, stage = 2, dead = true)
        sow(bot, ARDOUGNE, GUAM, stage = 1)
        val run = HerbRuns.plan(bot)!!
        assertTrue(run.herbRun)
        assertEquals(mapOf("herb_falador" to RANARR.seedId, "herb_catherby" to RANARR.seedId,
            "herb_port_phatasmys" to RANARR.seedId), visits(run))
        assertEquals(3, run.originalZones.size, "Every farm is on the way.")
    }

    @Test
    fun theTripWaitsForHerbsThatAreNearlyRipe() {
        val bot = gardener(40, Item(RANARR.seedId, 10))
        sow(bot, FALADOR, GUAM, GUAM.stages)
        sow(bot, CATHERBY, GUAM, GUAM.stages - 1)
        assertNull(HerbRuns.plan(bot))
        patch(bot, CATHERBY).stage = GUAM.stages - 2
        assertNotNull(HerbRuns.plan(bot))
    }

    @Test
    fun oneDeadPatchWaitsForTheOthersAndASickOneDoesNot() {
        val bot = gardener(40, Item(RANARR.seedId, 10))
        for (location in HerbPatchLocation.entries) sow(bot, location, GUAM, stage = 2)
        patch(bot, FALADOR).dead = true
        assertNull(HerbRuns.plan(bot))
        patch(bot, CATHERBY).diseased = true
        assertEquals(mapOf("herb_falador" to RANARR.seedId, "herb_catherby" to 0), visits(HerbRuns.plan(bot)!!))
    }

    @Test
    fun nothingToDoMeansNoTrip() {
        val bot = gardener(40)
        assertNull(HerbRuns.plan(bot), "Empty patches and no seeds.")
        for (location in HerbPatchLocation.entries) sow(bot, location, GUAM, stage = 1)
        InventoryProductionFixtures.bank(bot, Item(RANARR.seedId, 10))
        assertNull(HerbRuns.plan(bot), "Everything grows.")
        assertNull(HerbRuns.plan(gardener(8, Item(GUAM.seedId, 4))), "Guam needs level 9.")
    }

    @Test
    fun suppliesArePackedOnceForAllPatches() {
        val bot = gardener(40, Item(RANARR.seedId, 3), Item(HARRALANDER.seedId, 9), Item(SUPERCOMPOST, 3))
        sow(bot, FALADOR, GUAM, stage = 3, dead = true)
        val supplies = supplies(HerbRuns.plan(bot)!!)
        assertEquals(3, supplies[RANARR.seedId])
        assertEquals(1, supplies[HARRALANDER.seedId])
        assertEquals(1, supplies[Farming.SEED_DIBBER])
        assertEquals(1, supplies[Farming.SPADE])
        assertEquals(3, supplies[SUPERCOMPOST])
        assertEquals(1, supplies[COMPOST], "The fourth patch gets compost, although the bot has to buy it.")
    }

    @Test
    fun aTreatedPatchNeedsNoSecondDose() {
        val bot = gardener(40, Item(RANARR.seedId, 4))
        patch(bot, FALADOR).applyCompost(CompostType.COMPOST)
        assertEquals(3, supplies(HerbRuns.plan(bot)!!)[COMPOST])
    }

    @Test
    fun ranarrComesFirstAndThenWhatBrewersNeed() {
        val stock = mapOf(RANARR to 1, MARRENTILL to 5, TARROMIN to 1, HARRALANDER to 1)
        fun seeds(level: Int, count: Int, asked: (HerbSeed) -> Int = { 0 }) =
            HerbRuns.seeds(level, count, owned = { stock[it] ?: 0 }, asked = asked)
        assertEquals(listOf(RANARR, HARRALANDER, TARROMIN, MARRENTILL), seeds(99, 4))
        assertEquals(listOf(HARRALANDER, TARROMIN, MARRENTILL, MARRENTILL), seeds(31, 4))
        assertEquals(listOf(RANARR, TARROMIN), seeds(99, 2) { if (it == TARROMIN) 20 else 0 })
        assertEquals(8, HerbRuns.seeds(99, 10, owned = { stock[it] ?: 0 }, asked = { 0 }).size)
    }

    @Test
    fun aTripWithoutSuppliesIsNotRepeatedAtOnce() {
        val bot = gardener(40, Item(RANARR.seedId, 4))
        BotHerbFarmer.tripFailed(bot)
        assertNull(HerbRuns.plan(bot))
        assertFalse(BotHerbFarmer.mayStartTrip(bot))
        assertTrue(BotHerbFarmer.mayStartTrip(bot, System.currentTimeMillis() + 16 * 60_000L))
    }

    @Test
    fun nobodyTravelsOnlyToClearADeadPatch() {
        val bot = gardener(40)
        for (location in HerbPatchLocation.entries) sow(bot, location, GUAM, stage = 2, dead = true)
        assertNull(HerbRuns.plan(bot))
        sow(bot, CATHERBY, GUAM, GUAM.stages)
        assertEquals(mapOf("herb_catherby" to 0), visits(HerbRuns.plan(bot)!!), "A ripe herb is worth the way.")
    }

    @Test
    fun workWithOwnedSuppliesSpendsNoCoins() {
        val poor = gardener(40, Item(RANARR.seedId, 4), Item(995, 100_000))
        val visit = FarmingScriptFactory.aimVisit(poor, 30.minutes, acquire = false)
        assertTrue(visit == null || !visit.herbRun, "Tools and compost are missing.")

        val ready = gardener(40, Item(RANARR.seedId, 4), Item(SUPERCOMPOST, 4), Item(Farming.SEED_DIBBER, 1),
            Item(Farming.RAKE, 1), Item(Farming.SPADE, 1))
        val run = FarmingScriptFactory.aimVisit(ready, 30.minutes, acquire = false)!!
        assertTrue(run.herbRun)
        assertEquals(0L, run.snapshot().purchaseMaximumCoins)
    }

    @Test
    fun theWayLeadsFromOneFarmToTheNearest() {
        val route = HerbRuns.route(BotMarketplace.FALADOR_PARK.arrival, HerbPatchLocation.entries)
        assertEquals(listOf(FALADOR, CATHERBY, ARDOUGNE, PORT_PHATASMYS), route)
    }

    @Test
    fun theTripStartsWhereTheShoppingEnded() {
        val bot = gardener(40, Item(RANARR.seedId, 1), Item(HARRALANDER.seedId, 3))
        val run = HerbRuns.plan(bot)!!
        assertEquals(FALADOR, run.location)
        `when`(bot.position).thenReturn(FarmingBotScript.SITES.getValue(PORT_PHATASMYS).inside)
        run.startNearby()
        assertEquals(PORT_PHATASMYS, run.location)
        assertEquals(RANARR.seedId, visits(run)["herb_falador"], "Every patch keeps its seed.")
        assertEquals(4, visits(run).size)
    }

    @Test
    fun aSavedTripGoesOnWithTheSamePatches() {
        val bot = gardener(40, Item(RANARR.seedId, 4))
        val run = HerbRuns.plan(bot, 25.minutes)!!
        val saved = JsonObject().also(run.snapshot()::save)
        val restored = FarmingBotScript(bot, FarmingBotScript.Companion.FarmingData().also { it.load(saved) })
        assertTrue(restored.herbRun)
        assertEquals(visits(run), visits(restored))
        assertEquals(4, restored.originalZones.size)
    }

    @Test
    fun ripeHerbsStartTheNextTrip() {
        val bot = gardener(40, Item(RANARR.seedId, 4))
        sow(bot, FALADOR, GUAM, GUAM.stages)
        sow(bot, CATHERBY, GUAM, GUAM.stages)
        val next = FarmingScriptFactory.getReturnScript(bot, profit = false) as FarmingBotScript
        assertTrue(next.herbRun)
        assertEquals(4, next.snapshot().visits.size, "The empty patches are filled on the same trip.")
    }

    @Test
    fun herbFarmersMaySpendMoreThanOthers() {
        val names = (0..500).map { "gardener$it" }
        fun allowance(name: String): Long? {
            val bot = gardener(40, Item(RANARR.seedId, 4), Item(995, 1_000_000))
            `when`(bot.username).thenReturn(name)
            sow(bot, FALADOR, GUAM, GUAM.stages)
            return (FarmingScriptFactory.getReturnScript(bot, profit = false) as FarmingBotScript).snapshot().purchaseMaximumCoins
        }
        assertTrue(allowance(names.first { BotHerbFarmer.chosen(it, 40, likesFarming = false) })!! > 1_000L)
        assertTrue(allowance(names.first { !BotHerbFarmer.chosen(it, 40, likesFarming = false) })!! in 1L..1_000L)
    }
}
