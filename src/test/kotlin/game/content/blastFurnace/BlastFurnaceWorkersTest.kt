package game.content.blastFurnace

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import com.google.gson.JsonObject
import game.bot.scripts.BlastFurnaceBotScript
import game.skill.smithing.BarType
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * The dwarf workers, the coffer and the stock limits of the Blast Furnace.
 *
 * @author cbartram
 */
class BlastFurnaceWorkersTest {

    companion object {
        private const val COINS = 995
        private const val IRON = 440
        private const val COAL = 453

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initialize()
            for (id in 543..549) if (VarpDefinition.ALL.get(id).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(id, 0))
            }
        }
    }

    @BeforeEach
    fun emptyRoom() {
        BlastFurnace.machine(world).apply { players.clear(); loaded.clear(); temperature = 0; fuel = 0 }
    }

    private fun smelter(at: io.luna.game.model.Position): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.position).thenReturn(at)
        for (id in listOf(SKILL_SMITHING, SKILL_STRENGTH)) {
            `when`(bot.skill(id).staticLevel).thenReturn(99)
            `when`(bot.skill(id).level).thenReturn(99)
        }
        return bot
    }

    private fun coins(bot: Bot) = bot.inventory.computeAmountForId(COINS)

    private fun atCoffer() = smelter(BlastFurnace.COFFER)

    /** Loads ore at the belt with [coffer] coins already paid in. */
    private fun loaded(coffer: Int, iron: Int, coal: Int): Bot {
        val bot = smelter(BlastFurnace.BELT)
        BlastFurnace.stock(bot).coffer = coffer
        InventoryProductionFixtures.inventory(bot, *List(iron) { Item(IRON) }.toTypedArray())
        InventoryProductionFixtures.inventory(bot, *List(coal) { Item(COAL) }.toTypedArray())
        BlastFurnace.deposit(bot)
        return bot
    }

    private fun steps(count: Int) = repeat(count) { BlastFurnace.step(world) }

    @Test
    fun `coins move into the coffer and back without loss`() {
        val bot = atCoffer()
        InventoryProductionFixtures.inventory(bot, Item(COINS, 5_000))

        assertEquals(3_000, BlastFurnace.addCoins(bot, 3_000))
        assertEquals(2_000, coins(bot))
        assertEquals(2_000, BlastFurnace.addCoins(bot, 9_999))
        assertEquals(0, BlastFurnace.addCoins(bot, 1))
        assertEquals(5_000, BlastFurnace.coffer(bot))
        assertEquals(5_000, BlastFurnace.takeCoins(bot, Int.MAX_VALUE))
        assertEquals(5_000, coins(bot))
        assertEquals(0, BlastFurnace.coffer(bot))
    }

    @Test
    fun `coins stay in the coffer when the inventory has no room`() {
        val bot = atCoffer()
        BlastFurnace.stock(bot).coffer = 100
        InventoryProductionFixtures.inventory(bot, *List(28) { Item(IRON) }.toTypedArray())

        assertEquals(0, BlastFurnace.takeCoins(bot, 100))
        assertEquals(100, BlastFurnace.coffer(bot))
    }

    @Test
    fun `the dwarves smelt a whole load at once and take their pay`() {
        val bot = loaded(1_000, 13, 13)

        steps(BlastFurnace.BELT_TICKS)

        assertEquals(13, BlastFurnace.barCount(bot, BarType.STEEL))
        assertEquals(0, BlastFurnace.totalOre(bot))
        assertEquals(1_000 - BlastFurnace.BELT_TICKS * BlastFurnace.COFFER_PER_TICK, BlastFurnace.coffer(bot))
        assertEquals(0, BlastFurnace.fuel(bot))
    }

    @Test
    fun `an empty coffer leaves the ore to the hand operated machinery`() {
        val bot = loaded(0, 13, 13)

        steps(10)

        assertEquals(0, BlastFurnace.totalBars(bot))
        assertEquals(26, BlastFurnace.beltCount(bot))
    }

    @Test
    fun `the coffer never goes below nothing`() {
        val bot = loaded(5, 1, 1)

        steps(3)

        assertEquals(0, BlastFurnace.coffer(bot))
        assertEquals(2, BlastFurnace.totalOre(bot))
    }

    @Test
    fun `waiting bars count against the primary ore limit`() {
        val bot = smelter(BlastFurnace.BELT)
        BlastFurnace.stock(bot).bars[BarType.STEEL.ordinal] = 20
        InventoryProductionFixtures.inventory(bot, *List(28) { Item(IRON) }.toTypedArray())

        assertEquals(8, BlastFurnace.deposit(bot))
        assertEquals(20, bot.inventory.computeAmountForId(IRON))
        assertEquals(0, BlastFurnace.deposit(bot))
    }

    @Test
    fun `a bot brings the coins for the coffer with its ore`() {
        val bot = smelter(BlastFurnace.ENTRY)
        InventoryProductionFixtures.bank(bot, Item(IRON, 100), Item(COAL, 100), Item(COINS, 50_000))

        val supplies = BlastFurnaceBotScript.supplies(bot, BarType.STEEL, visitMillis = 600_000L)!!

        assertEquals(1_000 * BlastFurnace.COFFER_PER_TICK, supplies.first { it.id == COINS }.amount)
    }

    @Test
    fun `a bot without coffer money does not start a load`() {
        val bot = smelter(BlastFurnace.ENTRY)
        InventoryProductionFixtures.bank(bot, Item(IRON, 100), Item(COAL, 100), Item(COINS, 100))

        assertEquals(null, BlastFurnaceBotScript.supplies(bot, BarType.STEEL))
    }

    @Test
    fun `a saved visit for a furnace job of the dwarves ends`() {
        val data = BlastFurnaceBotScript.FurnaceData()
        val saved = JsonObject()
        data.deadline = Long.MAX_VALUE
        data.save(saved)
        saved.addProperty("role", "PUMP")

        data.load(saved)

        assertEquals(0L, data.deadline)
    }
}
