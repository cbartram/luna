package game.skill.fletching.crossbow

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import com.google.gson.JsonObject
import game.content.knightsSword.KnightsSword
import game.skill.crafting.textileCrafting.Textile
import game.skill.fletching.cutLog.Log
import game.skill.smithing.Smithing
import game.skill.smithing.blurite.Blurite
import game.skill.smithing.limbs.Limbs
import io.luna.game.action.Action
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.varp.PersistentVarp
import io.luna.util.GsonUtils
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.nio.file.Path

/**
 * Makes crossbows from their logs, and checks the recipes against each other.
 *
 * @author cbartram
 */
class CrossbowFletchingTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private var tick = 0L
    private val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
    private lateinit var actions: ActionQueue

    @BeforeEach
    fun setUp() {
        val fixtureWorld = world
        `when`(fixtureWorld.currentTick).thenAnswer { tick }
        `when`(player.world).thenReturn(fixtureWorld)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.health).thenReturn(99)
        `when`(player.position).thenReturn(Position(3200, 3200))
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        actions = ActionQueue(player)
        `when`(player.actions).thenReturn(actions)
        level(99)
    }

    @AfterEach
    fun tearDown() {
        `when`(world.currentTick).thenReturn(0L)
    }

    private fun level(level: Int) {
        `when`(player.skill(SKILL_FLETCHING).level).thenReturn(level)
        `when`(player.skill(SKILL_FLETCHING).staticLevel).thenReturn(level)
    }

    private fun carry(vararg ids: Int) = ids.forEach { check(player.inventory.add(Item(it))) }

    private fun amount(id: Int) = player.inventory.computeAmountForId(id)

    private fun run(action: Action<*>, ticks: Int = 12) {
        actions.submit(action)
        repeat(ticks) {
            actions.process()
            actions.processAfterMovement()
            actions.normalize()
            tick++
        }
    }

    @Test
    fun `a log becomes a crossbow in three steps`() {
        for (crossbow in Crossbow.entries - Crossbow.BLURITE) {
            player.inventory.clear()
            clearInvocations(player.skill(SKILL_FLETCHING))
            level(crossbow.level)
            carry(Log.KNIFE, Smithing.HAMMER, crossbow.log, crossbow.limbs.id, Crossbow.STRING)
            run(CutStockAction(player, crossbow, 1))
            assertEquals(1, amount(crossbow.stock), "stock of $crossbow")
            assertEquals(0, amount(crossbow.log))
            run(JoinCrossbowAction(player, crossbow, 1))
            assertEquals(1, amount(crossbow.unstrung), "unstrung $crossbow")
            assertEquals(0, amount(crossbow.stock) + amount(crossbow.limbs.id))
            run(StringCrossbowAction(player, crossbow, 1))
            assertEquals(1, amount(crossbow.strung), "strung $crossbow")
            assertEquals(0, amount(crossbow.unstrung) + amount(Crossbow.STRING))
            assertEquals(1, amount(Smithing.HAMMER))
            val skill = player.skill(SKILL_FLETCHING)
            val given = mockingDetails(skill).invocations.filter { it.method.name == "addExperience" }
                .map { it.getArgument<Double>(0) }
            assertEquals(listOf(crossbow.stockExp, crossbow.joinExp, crossbow.stringExp), given)
        }
    }

    @Test
    fun `nothing is used up below the level or without a hammer`() {
        for (crossbow in Crossbow.entries) {
            player.inventory.clear()
            level(crossbow.level - 1)
            carry(Smithing.HAMMER, crossbow.log, crossbow.stock, crossbow.limbs.id, crossbow.unstrung, Crossbow.STRING)
            run(CutStockAction(player, crossbow, 1))
            run(JoinCrossbowAction(player, crossbow, 1))
            run(StringCrossbowAction(player, crossbow, 1))
            level(crossbow.level)
            player.inventory.remove(Item(Smithing.HAMMER))
            run(JoinCrossbowAction(player, crossbow, 1))
            assertEquals(5, player.inventory.size(), "$crossbow")
            assertEquals(0, amount(crossbow.strung))
        }
    }

    @Test
    fun `blurite needs the Knight's Sword`() {
        carry(Smithing.HAMMER, Crossbow.BLURITE.stock, Limbs.BLURITE.id)
        run(JoinCrossbowAction(player, Crossbow.BLURITE, 1))
        assertEquals(0, amount(Crossbow.BLURITE.unstrung))
        assertEquals(1, amount(Limbs.BLURITE.id))
        `when`(player.varpManager.getValue(PersistentVarp.KNIGHTS_SWORD)).thenReturn(KnightsSword.COMPLETE)
        run(JoinCrossbowAction(player, Crossbow.BLURITE, 1))
        assertEquals(1, amount(Crossbow.BLURITE.unstrung))
        assertEquals(0, amount(Limbs.BLURITE.id))
    }

    @Test
    fun `every part has the name of its crossbow, and the total experience is that of the wiki`() {
        val names = mapOf(Crossbow.ADAMANT to "Adamantite", Crossbow.RUNE to "Runite")
        for (crossbow in Crossbow.entries) {
            val metal = crossbow.name.lowercase().replaceFirstChar(Char::uppercase)
            val long = names[crossbow] ?: metal
            assertEquals("$metal crossbow", name(crossbow.strung))
            assertEquals("${if (crossbow == Crossbow.RUNE) long else metal} crossbow (u)", name(crossbow.unstrung))
            assertEquals("$long limbs", name(crossbow.limbs.id))
            val wood = name(crossbow.log).removeSuffix(" logs").takeIf { it != "Logs" } ?: "Wooden"
            assertEquals("$wood stock", name(crossbow.stock))
            assertTrue(ImportedNpcs.animation(crossbow.joinAnimation) > 0)
            assertTrue(ImportedNpcs.animation(crossbow.stringAnimation) > 0)
        }
        assertEquals(listOf(24.0, 64.0, 88.0, 108.0, 128.0, 164.0, 200.0),
            Crossbow.entries.map { it.stockExp + it.joinExp + it.stringExp })
    }

    @Test
    fun `limbs take one bar of their metal and give its experience`() {
        assertEquals(listOf(6, 13, 23, 36, 56, 76, 91), Limbs.entries.map { it.level })
        assertEquals(listOf(12.5, 17.5, 25.0, 37.5, 50.0, 62.5, 75.0), Limbs.entries.map { it.exp })
        assertEquals(listOf("Bronze bar", "Blurite bar", "Iron bar", "Steel bar", "Mithril bar", "Adamantite bar",
            "Runite bar"), Limbs.entries.map { name(it.bar) })
        assertEquals("Blurite ore", name(Blurite.ORE))
    }

    @Test
    fun `strings are spun from sinew and roots, and bots leave them alone`() {
        val strings = Textile.PROCESSED_IDS_TO_TEXTILES.getValue(Crossbow.STRING)
        assertEquals(listOf("Sinew", "Oak roots", "Willow roots", "Maple roots", "Yew roots", "Magic roots"),
            strings.map { name(it.rawItem.id) })
        assertEquals(setOf(10 to 15.0), strings.map { it.level to it.exp }.toSet())
        assertEquals("Crossbow string", name(Crossbow.STRING))
        assertTrue(Textile.BOT_TEXTILES.none { it in strings })
        assertEquals(1, Textile.SPINNING_WHEEL_PROCESSED_IDS.count { it == Crossbow.STRING })
        assertEquals(listOf("Ball of wool", "Bow string", "Magic string", "Crossbow string", "Rope"),
            Textile.SPINNING_WHEEL_PROCESSED_IDS.map { name(it) })
        assertEquals(5, Textile.SPINNING_WHEEL_LABELS.size)
    }

    @Test
    fun `everything but blurite can be traded`() {
        val listed = GsonUtils.readAsType(Path.of("data", "game", "def", "items", "exchange.jsonc"),
            Array<JsonObject>::class.java).map { it["id"].asInt }.toSet()
        for (crossbow in Crossbow.entries) {
            for (id in listOf(crossbow.limbs.id, crossbow.unstrung, crossbow.strung)) {
                assertEquals(crossbow != Crossbow.BLURITE, id in listed, name(id))
            }
            assertTrue(crossbow.stock in listed)
        }
    }

    private fun name(id: Int) = ItemDefinition.ALL.retrieve(id).name
}
