package api.bot.script

import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePrice
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.BotTrainingSupplies
import api.bot.script.BotHerbalist.Brew
import api.predef.ext.totalItemAmount
import api.predef.world
import io.luna.game.model.def.NotedItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.SkillSet
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.memory.BotGoalsMemory
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies who becomes a herbalist, what a herbalist aims for, and which ingredients it keeps.
 *
 * @author cbartram
 */
class BotHerbalistTest {

    companion object {
        private const val GRIMY_TARROMIN = 203
        private const val TARROMIN = 253
        private const val LIMPWURT = 225
        private const val WATER = 227
        private const val GRIMY_RANARR = 207
        private const val SNAPE_GRASS = 231
        private const val PRAYER_POTION = 139
        private const val GRIMY_IRIT = 209
        private val herbalist = (0..1_000).map { "herbalist$it" }.first(BotHerbalist::chosen)
        private val other = (0..1_000).map { "herbalist$it" }.first { !BotHerbalist.chosen(it) }
        private val notes = ArrayList<NotedItem>()

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            for (id in listOf(GRIMY_TARROMIN, LIMPWURT, GRIMY_RANARR, SNAPE_GRASS, PRAYER_POTION, GRIMY_IRIT))
                notes += NotedItem(id)
        }

        @JvmStatic
        @AfterAll
        fun removeNotes() = notes.forEach(NotedItem::close)
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val strategy = mock(BotTradePrice::class.java)

    /**
     * How many ticks the test has waited. It only grows, because a look before its time does nothing.
     */
    private var waited = 0L

    @BeforeEach
    fun prices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
        `when`(strategy.applySell(anyLong())).thenAnswer { it.getArgument<Long>(0) }
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun bot(level: Int, name: String = herbalist): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        val herblore = bot.skill(Skill.HERBLORE)
        `when`(herblore.staticLevel).thenReturn(level)
        `when`(herblore.level).thenReturn(level)
        `when`(herblore.experience).thenReturn(SkillSet.experienceForLevel(level).toDouble())
        `when`(bot.skills.getSkill(Skill.HERBLORE)).thenReturn(herblore)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.username).thenReturn(name)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.preferences.skills).thenReturn(setOf(Skill.HERBLORE))
        `when`(bot.preferences.isSkiller).thenReturn(true)
        `when`(bot.preferences.activities).thenReturn(mapOf(BotActivity.TRAINING_SKILLS to 1.0))
        `when`(bot.preferences.canChooseActivity(BotActivity.TRAINING_SKILLS)).thenReturn(true)
        return bot
    }

    /**
     * Looks at the bot's goals again after the usual wait between two looks.
     */
    private fun reviewLater(bot: Bot, looks: Int) {
        val tick = fixtureWorld.currentTick
        try {
            repeat(looks) {
                waited += 1_000L
                `when`(fixtureWorld.currentTick).thenReturn(tick + waited)
                BotGoals.review(bot, null)
            }
        } finally {
            `when`(fixtureWorld.currentTick).thenReturn(tick)
        }
    }

    private fun listed(bot: Bot): Map<Int, Int> =
        BotTradeManager.computeOfferItems(bot, strategy, BotTradePurpose.SELL, nativeTrade = true, routineSale = true)
            .associate { it.item.id to it.item.amount }

    @Test
    fun aStableShareOfTheAccountsAreHerbalists() {
        val share = (0 until 10_000).count { BotHerbalist.chosen("account$it") } / 10_000.0
        assertEquals(0.22, share, 0.02)
        assertEquals(BotHerbalist.chosen("some name"), BotHerbalist.chosen("Some_Name"))
        assertFalse(BotHerbalist.chosen(""))

        assertTrue(BotHerbalist.isHerbalist(bot(1)))
        assertFalse(BotHerbalist.isHerbalist(bot(1, other)))
        val smith = bot(1)
        `when`(smith.preferences.skills).thenReturn(setOf(Skill.SMITHING))
        assertFalse(BotHerbalist.isHerbalist(smith))
        val temporary = bot(1)
        `when`(temporary.isTemporary).thenReturn(true)
        assertFalse(BotHerbalist.isHerbalist(temporary))
    }

    @Test
    fun milestonesFollowThePotions() {
        assertEquals(listOf(8, 26, 38, 45, 55, 63, null),
            listOf(1, 8, 26, 38, 45, 62, 63).map { BotHerbalist.step(it)?.level })
        assertEquals(listOf(8, 38, 66, 69, 81, 99), listOf(1, 37, 63, 66, 78, 82).map(BotHerbalist::stockLevel))
    }

    @Test
    fun aStepNeedsAFewPotionsOfTheBestKindKnown() {
        fun brews(from: Int, to: Int) = BotHerbalist.brews(SkillSet.experienceForLevel(from).toDouble(), to, 13.0)

        assertEquals(mapOf(Brew.ATTACK to 3), brews(1, 8))
        // Grimy tarromin cannot be identified before level 11.
        assertEquals(mapOf(Brew.ATTACK to 2, Brew.STRENGTH to 12), brews(8, 26))
        assertEquals(mapOf(Brew.ENERGY to 25), brews(26, 38))
        assertEquals(emptyMap<Brew, Int>(), BotHerbalist.brews(0.0, 8, 0.0))
    }

    @Test
    fun aShortStepStillAsksForAWholeLot() {
        val basket = BotHerbalist.basket(bot(1))
        assertEquals(mapOf(249 to 5, 199 to 5, 221 to 5, WATER to 5), basket)
    }

    @Test
    fun ownedFormsAreKeptBeforeMoreIsBought() {
        val owned = mapOf(91 to 2, 249 to 3, 199 to 10)
        val forms = listOf(91, 249, 199)

        assertEquals(mapOf(91 to 2, 249 to 3, 199 to 7), BotHerbalist.cover(12, forms, forms.drop(1)) { owned[it] ?: 0 })
        assertEquals(mapOf(91 to 2, 249 to 8, 199 to 15), BotHerbalist.cover(20, forms, forms.drop(1)) { owned[it] ?: 0 })
        assertEquals(mapOf(249 to 4, 199 to 4), BotHerbalist.cover(4, forms, forms.drop(1)) { 0 })
    }

    @Test
    fun theIngredientsOfTheCurrentStepAreNotForSale() {
        val stock = arrayOf(Item(GRIMY_TARROMIN, 12), Item(LIMPWURT, 12), Item(GRIMY_IRIT, 12))
        val brewer = bot(11)
        InventoryProductionFixtures.bank(brewer, *stock)
        BotHerbalist.remember(brewer)
        assertEquals(mapOf(GRIMY_IRIT to 12), listed(brewer))

        val ordinary = bot(11, other)
        InventoryProductionFixtures.bank(ordinary, *stock)
        assertEquals(setOf(GRIMY_TARROMIN, LIMPWURT, GRIMY_IRIT), listed(ordinary).keys)
    }

    @Test
    fun moreThanTheStepNeedsIsForSale() {
        val brewer = bot(11)
        InventoryProductionFixtures.bank(brewer, Item(GRIMY_TARROMIN, 40))
        BotHerbalist.remember(brewer)

        val needed = BotHerbalist.basket(brewer).getValue(GRIMY_TARROMIN)
        assertTrue(needed in 1 until 40, "needed=$needed")
        assertEquals(mapOf(GRIMY_TARROMIN to 40 - needed), listed(brewer))
    }

    @Test
    fun ranarrAndSnapeGrassWaitForPrayerPotions() {
        val brewer = bot(11)
        InventoryProductionFixtures.bank(brewer, Item(GRIMY_RANARR, 20), Item(SNAPE_GRASS, 20))

        assertTrue(listed(brewer).isEmpty())
        assertEquals(20, BotTradeIntentions.saleSupplyTarget(brewer, GRIMY_RANARR))
    }

    @Test
    fun theHerbIsReservedOnceAndNotOncePerForm() {
        val brewer = bot(11)
        InventoryProductionFixtures.bank(brewer, Item(257, 20), Item(GRIMY_RANARR, 40))

        assertEquals(mapOf(257 to 20, GRIMY_RANARR to 8), BotHerbalist.reserves(brewer).filterKeys { it in setOf(99, 257, 207) })
        assertEquals(mapOf(GRIMY_RANARR to 32), listed(brewer))
    }

    @Test
    fun laterMilestonesKeepTheirIngredientsToo() {
        val brewer = bot(40)
        InventoryProductionFixtures.bank(brewer, Item(GRIMY_IRIT, 12), Item(GRIMY_TARROMIN, 12))

        assertEquals(mapOf(GRIMY_TARROMIN to 12), listed(brewer))
    }

    @Test
    fun aFewPrayerPotionsStayAndTheRestIsSold() {
        val brewer = bot(38)
        InventoryProductionFixtures.bank(brewer, Item(PRAYER_POTION, 20))

        assertEquals(mapOf(PRAYER_POTION to 16), listed(brewer))
    }

    @Test
    fun aHerbalistCanAffordWhatHerbMerchantsAsk() {
        assertEquals(60, BotHerbalist.highestBid(bot(11), GRIMY_TARROMIN, 40, 41))
        assertEquals(41, BotHerbalist.highestBid(bot(11), 1511, 40, 41))
        assertEquals(41, BotHerbalist.highestBid(bot(11, other), GRIMY_TARROMIN, 40, 41))
    }

    @Test
    fun aBatchDoesNotReplaceTheBasketOfTheStep() {
        val brewer = bot(11)
        BotTrainingSupplies.remember(brewer, Skill.HERBLORE, listOf(Item(TARROMIN, 1), Item(WATER, 1)))

        val stock = brewer.memory.supplies.stock(System.currentTimeMillis()).mapValues { it.value.target() }
        assertEquals(BotHerbalist.basket(brewer), stock)
        assertEquals(stock.getValue(GRIMY_TARROMIN), stock.getValue(LIMPWURT))
        assertEquals(0, brewer.totalItemAmount(LIMPWURT))
    }

    @Test
    fun aHerbalistHoldsItsAimUntilPrayerPotions() {
        val brewer = bot(8)
        val goals = brewer.memory.goals
        goals.setAim(Skill.FISHING, 40, null, 20)

        BotGoals.review(brewer, null)
        assertEquals(Skill.HERBLORE to 26, goals.aimSkill() to goals.aimTarget())

        repeat(2) { goals.stintEnded(false) }
        assertTrue(goals.stalled())
        reviewLater(brewer, 1)
        assertFalse(goals.stalled())
        assertFalse(goals.wantsStint(), "The next stint waits out the delay.")
        assertEquals(Skill.HERBLORE to 26, goals.aimSkill() to goals.aimTarget())
    }

    @Test
    fun ingredientsOfPrayerPotionsAreReasonEnoughToBrew() {
        val brewer = bot(50)
        brewer.memory.goals.setAim(Skill.FISHING, 40, null, 20)
        InventoryProductionFixtures.bank(brewer, Item(GRIMY_RANARR, 5), Item(SNAPE_GRASS, 4))
        assertFalse(BotHerbalist.plansPrayer(brewer))
        reviewLater(brewer, 1)
        assertEquals(Skill.FISHING, brewer.memory.goals.aimSkill())

        InventoryProductionFixtures.bank(brewer, Item(SNAPE_GRASS, 1))
        assertTrue(BotHerbalist.plansPrayer(brewer))
        reviewLater(brewer, 2)
        assertEquals(Skill.HERBLORE to 55, brewer.memory.goals.aimSkill() to brewer.memory.goals.aimTarget())
    }

    @Test
    fun ranarrAloneDoesNotBringBackAnAimThatWasGivenUp() {
        for (half in listOf(GRIMY_RANARR, SNAPE_GRASS)) {
            val brewer = bot(50)
            InventoryProductionFixtures.bank(brewer, Item(half, 28))
            val goals = brewer.memory.goals
            goals.setAim(Skill.HERBLORE, 55, null, 50)
            repeat(2) { goals.stintEnded(false) }
            reviewLater(brewer, 1)
            assertTrue(goals.recentlyDropped(Skill.HERBLORE), "item=$half")
            assertNotEquals(Skill.HERBLORE, goals.aimSkill(), "item=$half")

            goals.setAim(Skill.FISHING, 40, null, 20)
            reviewLater(brewer, 5)
            assertEquals(Skill.FISHING to 40, goals.aimSkill() to goals.aimTarget(), "item=$half")
        }
    }

    @Test
    fun withBothIngredientsAStalledAimIsHeldAndNotGivenUp() {
        val brewer = bot(50)
        InventoryProductionFixtures.bank(brewer, Item(GRIMY_RANARR, 5), Item(SNAPE_GRASS, 5))
        val goals = brewer.memory.goals
        goals.setAim(Skill.FISHING, 40, null, 20)
        reviewLater(brewer, 1)
        repeat(3) {
            repeat(2) { goals.stintEnded(false) }
            assertTrue(goals.stalled())
            reviewLater(brewer, 1)
            assertFalse(goals.stalled())
            assertEquals(Skill.HERBLORE to 55, goals.aimSkill() to goals.aimTarget())
            assertFalse(goals.recentlyDropped(Skill.HERBLORE))
            assertFalse(goals.wantsStint(), "The next stint waits out the delay.")
        }
    }

    @Test
    fun otherAccountsKeepTheirAim() {
        for (level in listOf(8, 50)) {
            val fisher = bot(level, other)
            InventoryProductionFixtures.bank(fisher, Item(GRIMY_RANARR, 28), Item(SNAPE_GRASS, 28))
            fisher.memory.goals.setAim(Skill.FISHING, 40, null, 20)
            reviewLater(fisher, 3)
            assertEquals(Skill.FISHING to 40, fisher.memory.goals.aimSkill() to fisher.memory.goals.aimTarget(), "level=$level")
        }
    }

    @Test
    fun otherAccountsStillGiveAStalledAimUp() {
        val fisher = bot(8, other)
        val goals = fisher.memory.goals
        goals.setAmbition(BotGoalsMemory.Kind.TOTAL, BotGoalsMemory.NO_SKILL, 500)
        goals.setAim(Skill.HERBLORE, 15, null, 8)
        repeat(2) { goals.stintEnded(false) }
        reviewLater(fisher, 1)
        assertTrue(goals.recentlyDropped(Skill.HERBLORE))
        assertNotEquals(Skill.HERBLORE, goals.aimSkill())
    }
}
