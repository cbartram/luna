package game.skill.fletching

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.bot.coordinator.skill.ProductionCatalogue
import game.skill.fletching.cutLog.CutLogActionItem
import game.skill.fletching.cutLog.Log
import game.skill.fletching.stringBow.Bow
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies arrow shafts cut from each kind of log, and that bots only cut them from normal logs.
 *
 * @author cbartram
 */
class ArrowShaftTest {

    companion object {
        private const val ARROW_SHAFT = 52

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

    private fun carry(id: Int) = check(player.inventory.add(Item(id)))

    private fun cut(log: Log, times: Int = 1) {
        actions.submit(CutLogActionItem(player, log, Bow.ARROW_SHAFT, times))
        repeat(3 + 3 * times) {
            actions.process()
            actions.processAfterMovement()
            actions.normalize()
            tick++
        }
    }

    @Test
    fun eachLogGivesItsShaftsAndExperienceFromAFullInventory() {
        val expected = mapOf(Log.NORMAL to (15 to 5.0), Log.OAK to (30 to 10.0), Log.WILLOW to (45 to 15.0),
            Log.MAPLE to (60 to 20.0), Log.YEW to (75 to 25.0), Log.MAGIC to (90 to 30.0))
        for (log in Log.entries) {
            val (amount, exp) = expected.getValue(log)
            player.inventory.clear()
            clearInvocations(player.skill(SKILL_FLETCHING))
            repeat(player.inventory.capacity() - 1) { carry(Log.KNIFE) }
            carry(log.id)
            cut(log)
            assertEquals(amount, player.inventory.computeAmountForId(ARROW_SHAFT), "Shafts from $log")
            assertEquals(0, player.inventory.computeAmountForId(log.id), "$log used up")
            verify(player.skill(SKILL_FLETCHING)).addExperience(exp)
        }
    }

    @Test
    fun oneActionUsesOneLogAndStacksTheShafts() {
        repeat(3) { carry(Log.MAGIC.id) }
        cut(Log.MAGIC, 2)
        assertEquals(1, player.inventory.computeAmountForId(Log.MAGIC.id))
        assertEquals(180, player.inventory.computeAmountForId(ARROW_SHAFT))
    }

    @Test
    fun aLevelBelowTheLogCutsNothing() {
        val levels = mapOf(Log.OAK to 15, Log.WILLOW to 30, Log.MAPLE to 45, Log.YEW to 60, Log.MAGIC to 75)
        for ((log, required) in levels) {
            player.inventory.clear()
            level(required - 1)
            carry(log.id)
            cut(log)
            assertEquals(1, player.inventory.computeAmountForId(log.id), "$log kept below level $required")
            level(required)
            cut(log)
            assertEquals(0, player.inventory.computeAmountForId(log.id), "$log cut at level $required")
        }
    }

    @Test
    fun theMenuOffersShaftsFirstForEveryLog() {
        for (log in Log.entries) {
            assertEquals(3, log.menu.size)
            assertEquals(Bow.ARROW_SHAFT, log.menu.first())
            assertArrayEquals(log.menu.map { it.unstrung }.toIntArray(), log.unstrungIds)
            assertEquals("${log.shaftAmount} Arrow Shafts", log.labels.first())
        }
    }

    @Test
    fun botsOnlyCutShaftsFromNormalLogs() {
        assertEquals(listOf(Log.NORMAL), Log.entries.filter { Bow.ARROW_SHAFT in it.bows })
        assertEquals(listOf(setOf(Log.NORMAL.id)),
            ProductionCatalogue.byOutput.getValue(ARROW_SHAFT).map { it.inputs.toSet() })
    }
}
