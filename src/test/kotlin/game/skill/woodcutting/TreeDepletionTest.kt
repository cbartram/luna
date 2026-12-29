package game.skill.woodcutting

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.skill.farming.tree.TreeSapling
import game.skill.woodcutting.cutTree.Axe
import game.skill.woodcutting.cutTree.CutTreeAction
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeDepletion
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies the despawn timer of trees and how chopping uses it.
 *
 * @author cbartram
 */
class TreeDepletionTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private var tick = 0L

    @BeforeEach
    fun setUp() {
        val fixtureWorld = world
        `when`(fixtureWorld.currentTick).thenAnswer { tick }
    }

    @AfterEach
    fun tearDown() {
        val fixtureWorld = world
        `when`(fixtureWorld.currentTick).thenReturn(0L)
        reset(fixtureWorld.objects)
    }

    /** A player at level 99 with a rune axe, and their action queue. */
    private fun chopper(): Pair<Player, ActionQueue> {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val fixtureWorld = world
        `when`(player.world).thenReturn(fixtureWorld)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.position).thenReturn(Position(3200, 3200))
        `when`(player.skill(SKILL_WOODCUTTING).level).thenReturn(99)
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        inventory.add(Item(Axe.RUNE.id))
        val actions = ActionQueue(player)
        `when`(player.actions).thenReturn(actions)
        return player to actions
    }

    /** A standing tree that reports itself as gone once it was removed from the world. */
    private fun standing(id: Int): GameObject {
        val tree = mock(GameObject::class.java)
        var state = EntityState.ACTIVE
        val attributes = AttributeMap()
        `when`(tree.id).thenReturn(id)
        `when`(tree.attributes()).thenReturn(attributes)
        `when`(tree.state).thenAnswer { state }
        `when`(tree.position).thenReturn(Position(3201, 3200))
        `when`(tree.objectType).thenReturn(ObjectType.DEFAULT)
        `when`(tree.direction).thenReturn(ObjectDirection.WEST)
        val fixtureWorld = world
        `when`(fixtureWorld.objects.unregister(tree)).thenAnswer {
            state = EntityState.INACTIVE
            true
        }
        return tree
    }

    /** Runs the queues until [tree] falls, and returns the tick it fell on. */
    private fun chopUntilFallen(tree: GameObject, vararg queues: ActionQueue): Long {
        while (tree.state == EntityState.ACTIVE && tick < 1_000) {
            for (queue in queues) {
                queue.process()
                queue.processAfterMovement()
                queue.normalize()
            }
            tick++
        }
        return tick - 1
    }

    private fun logs(player: Player) = player.inventory.computeAmountForId(Tree.OAK.logId)

    @Test
    fun `an oak gives logs for 27 seconds and falls with the next one`() {
        val tree = standing(1281)
        val (player, actions) = chopper()
        actions.submit(CutTreeAction(player, Axe.RUNE, Tree.OAK, tree))

        val fell = chopUntilFallen(tree, actions)

        assertTrue(fell in 44L..48L, "The oak fell on tick $fell.")
        assertTrue(logs(player) > 8)
    }

    @Test
    fun `more choppers do not run the timer down faster`() {
        val tree = standing(1281)
        val choppers = List(3) { chopper() }
        for ((player, actions) in choppers) {
            actions.submit(CutTreeAction(player, Axe.RUNE, Tree.OAK, tree))
        }

        val fell = chopUntilFallen(tree, *choppers.map { it.second }.toTypedArray())

        assertTrue(fell in 44L..48L, "The oak fell on tick $fell.")
        // They all get their last log on the same tick, so only the first one takes it.
        val taken = choppers.map { logs(it.first) }
        assertEquals(taken[0] - 1, taken[1], "Logs taken: $taken")
        assertEquals(taken[1], taken[2], "Logs taken: $taken")
    }

    @Test
    fun `a normal tree falls with its first log and keeps no timer`() {
        val tree = standing(1276)
        val (player, actions) = chopper()
        actions.submit(CutTreeAction(player, Axe.RUNE, Tree.NORMAL, tree))

        chopUntilFallen(tree, actions)

        assertEquals(1, player.inventory.computeAmountForId(Tree.NORMAL.logId))
        assertEquals(0, tree.attributes().size())
    }

    @Test
    fun `the timer counts one tick at a time however many chop`() {
        val timer = TreeDepletion(3)
        repeat(3) { timer.chop(10) }
        assertEquals(2, timer.remaining)
        timer.chop(11)
        assertFalse(timer.expired)
        timer.chop(12)
        assertTrue(timer.expired)
        timer.chop(13)
        assertEquals(0, timer.remaining)
    }

    @Test
    fun `the timer recovers one tick for each tick nobody chops, up to full`() {
        val timer = TreeDepletion(45)
        for (now in 1L..20L) timer.chop(now)
        assertEquals(25, timer.remaining)
        // Ticks 21 to 25 are idle, then tick 26 counts again.
        timer.chop(26)
        assertEquals(29, timer.remaining)
        timer.chop(10_000_000_000L)
        assertEquals(44, timer.remaining)
    }

    @Test
    fun `tree timers and respawns are those of Old School`() {
        val expected = mapOf(Tree.NORMAL to (0 to 60..100), Tree.ACHEY to (0 to 59..98), Tree.OAK to (45 to 14..14),
                             Tree.WILLOW to (50 to 14..14), Tree.TEAK to (50 to 15..15),
                             Tree.MAPLE to (100 to 59..59), Tree.HOLLOW to (60 to 43..43),
                             Tree.MAHOGANY to (100 to 14..14), Tree.ARCTIC_PINE to (140 to 14..14),
                             Tree.YEW to (190 to 99..99),
                             Tree.MAGIC to (390 to 199..199))

        assertEquals(expected, Tree.entries.associateWith { it.despawnTicks to it.respawnTicks })
    }

    @Test
    fun `farmed trees keep their own regrowth times`() {
        assertEquals(listOf(30, 30, 120, 200, 400), TreeSapling.entries.map { it.regrowTicks })
    }
}
