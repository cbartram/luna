package game.skill

import api.bot.script.InventoryProductionFixtures
import api.bot.script.ProductionRecipe
import api.predef.*
import api.predef.ext.*
import engine.bot.coordinator.skill.BotProductionPlanner
import game.skill.crafting.armorCrafting.CraftArmorActionItem
import game.skill.crafting.armorCrafting.CraftStuddedActionItem
import game.skill.crafting.armorCrafting.HideArmor
import game.skill.crafting.gemCutting.CutGemActionItem
import game.skill.crafting.gemCutting.Gem
import game.skill.crafting.glassMaking.GlassBlowingActionItem
import game.skill.crafting.glassMaking.GlassMaterial
import game.skill.crafting.glassMaking.MakeMoltenGlassActionItem
import game.skill.crafting.potteryCrafting.MakeSoftClayActionItem
import game.skill.firemaking.Firemaking
import game.skill.firemaking.LightLogAction
import game.skill.firemaking.Log
import game.skill.magic.lowHighAlch.AlchemyAction
import game.skill.magic.lowHighAlch.AlchemyType
import game.skill.magic.superheatItem.SuperheatItemAction
import game.skill.smithing.BarType
import game.skill.smithing.smeltOre.SmeltAction
import io.luna.game.action.Action
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.*

/**
 * Verifies the ticks between two items of the timed skills, and the chance to light a log.
 *
 * @author cbartram
 */
class SkillingSpeedTest {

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
        `when`(player.spellbook).thenReturn(Spellbook.REGULAR)
        for (skill in listOf(SKILL_CRAFTING, SKILL_SMITHING, SKILL_MAGIC, SKILL_FIREMAKING)) {
            `when`(player.skill(skill).level).thenReturn(99)
            `when`(player.skill(skill).staticLevel).thenReturn(99)
        }
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        actions = ActionQueue(player)
        `when`(player.actions).thenReturn(actions)
    }

    @AfterEach
    fun tearDown() {
        `when`(world.currentTick).thenReturn(0L)
    }

    private fun carry(vararg items: Item) = items.forEach { check(player.inventory.add(it)) }

    /** The ticks on which [action] takes something from the inventory, over [turns] ticks. */
    private fun consumed(action: Action<Player>, input: Int, turns: Int = 16): List<Long> {
        val ticks = mutableListOf<Long>()
        var before = player.inventory.computeAmountForId(input)
        fun observe() {
            val now = player.inventory.computeAmountForId(input)
            if (now < before) ticks += tick
            before = now
        }
        actions.submit(action)
        repeat(turns) {
            actions.process()
            actions.processAfterMovement()
            actions.normalize()
            observe()
            tick++
        }
        return ticks
    }

    private fun assertCadence(expected: Int, ticks: List<Long>) {
        assertTrue(ticks.size >= 3, "Expected three items, got $ticks.")
        assertEquals(listOf(expected.toLong(), expected.toLong()), ticks.take(3).zipWithNext { a, b -> b - a })
    }

    private fun furnace(): GameObject {
        val furnace = mock(GameObject::class.java, RETURNS_DEEP_STUBS)
        val fixtureWorld = player.world
        `when`(furnace.world).thenReturn(fixtureWorld)
        `when`(furnace.state).thenReturn(EntityState.ACTIVE)
        `when`(furnace.isVisibleTo(player)).thenReturn(true)
        `when`(world.collisionManager.reached(any(), any(), any())).thenReturn(true)
        return furnace
    }

    @Test
    fun barsTakeFourTicksAndBronzeAndGoldFive() {
        for (bar in BarType.entries) {
            val expected = if (bar == BarType.BRONZE || bar == BarType.GOLD) 5 else 4
            player.inventory.clear()
            clearInvocations(player)
            repeat(3) { bar.oreList.forEach { ore -> carry(ore) } }
            val start = tick
            val ticks = consumed(SmeltAction(player, bar, 3, furnace()), bar.oreList.first().id)
            assertCadence(expected, ticks)
            assertEquals(start, ticks.first(), "The first bar of $bar is smelted at once.")
            // A four tick bar stops its animation so that the next one can start it again.
            verify(player, if (expected == 4) atLeast(2) else never()).animation(Animation.CANCEL)
        }
    }

    @Test
    fun gemsTakeTwoTicks() {
        carry(Item(Gem.CHISEL), Item(Gem.SAPPHIRE.uncut), Item(Gem.SAPPHIRE.uncut), Item(Gem.SAPPHIRE.uncut))
        assertCadence(2, consumed(CutGemActionItem(player, Gem.SAPPHIRE, 3), Gem.SAPPHIRE.uncut))
    }

    @Test
    fun leatherTakesThreeTicksAndTheHardLeatherBodyTwo() {
        for ((armor, expected) in listOf(HideArmor.LEATHER_GLOVES to 3, HideArmor.GREEN_DHIDE_BODY to 3,
                                         HideArmor.HARD_LEATHER_BODY to 2)) {
            player.inventory.clear()
            val hides = armor.hidesItem!!
            carry(Item(CraftArmorActionItem.NEEDLE_ID), Item(CraftArmorActionItem.THREAD_ID, 5))
            repeat(3 * hides.amount) { carry(Item(hides.id)) }
            assertCadence(expected, consumed(CraftArmorActionItem(player, armor, 3), hides.id))
        }
    }

    @Test
    fun studdedLeatherTakesThreeTicks() {
        val body = HideArmor.LEATHER_BODY.id
        repeat(3) { carry(Item(body), Item(CraftStuddedActionItem.STUDS)) }
        assertCadence(3, consumed(CraftStuddedActionItem(player, HideArmor.STUDDED_BODY, body), body))
    }

    @Test
    fun softClayAndMoltenGlassTakeTwoTicksAndGlassBlowingThree() {
        repeat(3) { carry(Item(434), Item(1929)) }
        assertCadence(2, consumed(MakeSoftClayActionItem(player), 434))

        player.inventory.clear()
        repeat(3) { carry(Item(1781), Item(1783)) }
        assertCadence(2, consumed(MakeMoltenGlassActionItem(player, 3), 1781))

        player.inventory.clear()
        repeat(3) { carry(Item(1775)) }
        assertCadence(3, consumed(GlassBlowingActionItem(player, GlassMaterial.VIAL, 3), 1775))
    }

    /** Clicks a spell on every tick, so that each cast happens as soon as its delay allows. */
    private fun casts(count: () -> Int, cast: () -> Action<Player>): List<Long> {
        val ticks = mutableListOf<Long>()
        repeat(20) {
            val before = count()
            actions.submit(cast())
            actions.process()
            actions.normalize()
            if (count() > before) ticks += tick
            tick++
        }
        return ticks
    }

    @Test
    fun lowAlchemyTakesThreeTicksAndHighAlchemyFive() {
        val value = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        val definition = ItemDefinition.ALL.retrieve(1333)
        val original = value.getInt(definition)
        value.setInt(definition, 1000)
        try {
            for ((type, expected) in listOf(AlchemyType.LOW to 3, AlchemyType.HIGH to 5)) {
                player.inventory.clear()
                `when`(player.attributes()).thenReturn(AttributeMap())
                carry(Item(561, 100), Item(554, 500))
                repeat(20) { carry(Item(1333)) }
                val slot = { player.inventory.computeIndexForId(1333) }
                assertCadence(expected, casts({ 20 - player.inventory.computeAmountForId(1333) }) {
                    AlchemyAction(player, type, slot(), player.inventory[slot()]!!)
                })
            }
        } finally {
            value.setInt(definition, original)
        }
    }

    @Test
    fun superheatTakesThreeTicks() {
        carry(Item(561, 100), Item(554, 500), Item(440))
        var casts = 0
        doAnswer { casts++ }.`when`(player).lock()
        assertCadence(3, casts({ casts }) { SuperheatItemAction(player, 2, player.inventory[2]!!) })
    }

    @Test
    fun plannerCountsTheSameTicks() {
        fun ticks(key: String): Double {
            val recipe = mock(ProductionRecipe::class.java)
            `when`(recipe.key).thenReturn(key)
            return BotProductionPlanner.processingTicks(recipe)
        }
        assertEquals(5.0, ticks("smelt:BRONZE"))
        assertEquals(4.0, ticks("smelt:IRON_FORGING"))
        assertEquals(2.0, ticks("gem:SAPPHIRE"))
        assertEquals(3.0, ticks("hide:STUDDED_BODY"))
        assertEquals(2.0, ticks("hide:HARD_LEATHER_BODY"))
        assertEquals(2.0, ticks("molten-glass:x"))
        assertEquals(2.0, ticks("soft-clay:x"))
        assertEquals(3.0, ticks("glass:VIAL"))
        assertEquals(3.0, ticks("superheat:IRON"))
    }

    @Test
    fun oneChanceLightsEveryLogAndIsCertainFromLevelFortyThree() {
        fun rate(level: Int) = Skills.successRate(Firemaking.LIGHT_CHANCE.first, Firemaking.LIGHT_CHANCE.second, level)
        assertEquals(66.0 / 256.0, rate(1))
        assertTrue((1..42).all { rate(it) < 1.0 })
        assertTrue((43..99).all { rate(it) >= 1.0 })
        assertTrue((2..99).all { rate(it) >= rate(it - 1) })

        `when`(player.skill(SKILL_FIREMAKING).level).thenReturn(43)
        repeat(200) { assertEquals(1, Firemaking.computeLightDelay(player)) }
        `when`(player.skill(SKILL_FIREMAKING).level).thenReturn(1)
        assertTrue((1..200).any { Firemaking.computeLightDelay(player) > 1 })
        repeat(200) {
            assertEquals(1, LightLogAction(player, Log.NORMAL, true, alwaysLights = true).originalDelayTicks)
        }
    }

    @Test
    fun aLogThatLightsOnItsFirstTickStillShowsTheStrike() {
        carry(Item(Firemaking.TINDERBOX), Item(Log.MAGIC.id))
        actions.submit(LightLogAction(player, Log.MAGIC, true))
        val strike = ArgumentCaptor.forClass(Animation::class.java)
        verify(player).animation(strike.capture())
        assertEquals(733, strike.value.id)
    }
}
