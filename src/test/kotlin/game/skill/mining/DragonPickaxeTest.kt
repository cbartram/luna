package game.skill.mining

import api.bot.action.PkFinisher
import api.bot.action.tools.BotTools
import api.bot.action.trading.BotTradeIntentions
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import com.google.gson.JsonObject
import engine.bot.gear.BotGearSelector.ALL_GEAR_IDS
import game.bot.scripts.skills.MineBotScript
import game.content.randomEvents.MiningRandomEvents
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.game.model.def.WeaponTypeDefinition
import io.luna.game.model.mob.combat.Weapon
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

/**
 * The Dragon pickaxe.
 *
 * @author cbartram
 */
class DragonPickaxeTest {

    companion object {
        private const val DRAGON = 7963
        private const val RUNE = 1275

        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private fun miner(level: Int, vararg items: Int): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.skill(SKILL_MINING).level).thenReturn(level)
        `when`(bot.skill(SKILL_MINING).staticLevel).thenReturn(level)
        `when`(bot.mining.level).thenReturn(level)
        `when`(bot.mining.staticLevel).thenReturn(level)
        items.forEach { InventoryProductionFixtures.inventory(bot, Item(it)) }
        return bot
    }

    @Test
    fun `it is picked over a rune pickaxe from level 61`() {
        assertEquals(Pickaxe.DRAGON, Pickaxe.computePickType(miner(61, RUNE, DRAGON)))
        assertEquals(Pickaxe.DRAGON, Pickaxe.computePickType(miner(61, DRAGON, RUNE)))
        assertEquals(Pickaxe.RUNE, Pickaxe.computePickType(miner(60, RUNE, DRAGON)))
    }

    @Test
    fun `its rolls take two or three ticks and those of the others never change`() {
        val dragon = (1..600).map { Pickaxe.DRAGON.rollDelay() }
        assertEquals(setOf(2, 3), dragon.toSet())
        assertTrue(dragon.count { it == 2 } < 200)
        for (pick in Pickaxe.BOT_TARGETS) assertEquals(pick.speed, pick.rollDelay())
    }

    @Test
    fun `its head never comes off`() {
        val bot = miner(61, DRAGON)
        assertFalse(MiningRandomEvents.loseHead(bot, Pickaxe.DRAGON))
        assertEquals(1, bot.inventory.computeAmountForId(DRAGON))
    }

    @Test
    fun `bots do not go out for it but count one they own as the best`() {
        assertFalse(DRAGON in BotTools.family(SKILL_MINING))
        assertEquals(0, BotTools.rank(miner(61, DRAGON), SKILL_MINING))
        assertTrue(BotTools.rank(miner(60, DRAGON), SKILL_MINING) > 0)

        fun tools(bot: Bot) = MineBotScript(bot, setOf(Ore.IRON), 10.minutes, mutableListOf(SubZone.DWARVEN_MINE))
            .tools().map { it.id }
        assertFalse(DRAGON in tools(miner(99, RUNE)))
        assertEquals(DRAGON, tools(miner(99, DRAGON)).first())
    }

    @Test
    fun `a bot keeps the one it mines with and never fights with its special`() {
        val bot = miner(99, DRAGON, RUNE)
        BotTradeIntentions.recordToolUpgrade(bot, Pickaxe.entries.map { it.id }.toSet(), DRAGON, retained = DRAGON)
        assertEquals(listOf(DRAGON), BotTradeIntentions.recordedToolUpgrades(bot).single().satisfying)
        assertEquals(1, BotTradeIntentions.saleSupplyTarget(bot, DRAGON))
        assertFalse(PkFinisher.canSpec(DRAGON, 100))
    }

    @Test
    fun `bots never wear it as gear`() {
        assertTrue(DRAGON in EquipmentDefinition.NOT_BOT_GEAR)
        assertFalse(DRAGON in ALL_GEAR_IDS.value)
    }

    @Test
    fun `it has a special attack on the pickaxe tab`() {
        assertEquals(SpecialAttackType.DRAGON_PICKAXE, SpecialAttackType.IDS[DRAGON])
        val special = WeaponTypeDefinition.ALL[Weapon.PICKAXE]!!.special!!
        assertEquals(7724, special.bar)
        assertEquals(7736, special.meter)
    }

    @Test
    fun `the three bosses drop it and it counts as unique`() {
        fun entries(file: String) = AreaFiles.read(Path.of("data", "game", "def", "npcs", file)).map { it.asJsonObject }
        fun of(entries: List<JsonObject>, npc: Int) =
            entries.first { entry -> entry["ids"].asJsonArray.any { it.asInt == npc } }
        val drops = entries("drops.jsonc")
        val uniques = entries("uniques.jsonc")
        for ((npc, rarity) in listOf(50 to 1.0 / 1000, 1160 to 1.0 / 400, 3200 to 1.0 / 256)) {
            val drop = of(drops, npc)["drops"].asJsonArray.map { it.asJsonObject }.single { it["id"].asInt == DRAGON }
            assertEquals(rarity, drop["rarity"].asDouble, 1e-9, "npc $npc")
            assertTrue(of(uniques, npc)["items"].asJsonArray.any { it.asInt == DRAGON }, "npc $npc")
        }
    }
}
