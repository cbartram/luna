package game.content.giantLairs

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.script.InventoryProductionFixtures
import api.collectionlog.CollectionLog
import api.drops.DropTableHandler
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import game.content.obor.OborLair
import game.content.privateLair.LairCopy
import game.content.privateLair.LairWorld
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`

/**
 * Unlocks the gate of a giant's lair, kills the giant and opens its chest, with and without a key.
 *
 * @author cbartram
 */
class GiantLairTest {

    private companion object {

        /** A number that no NPC of the game and no other test uses. */
        const val GIANT = NpcDefinition.SIZE - 43
        const val KEY = OborLair.GIANT_KEY
        const val LOOT = 1319 // Rune 2h sword

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initialize()
            DropTableHandler.createNpcChest(GIANT) { table { LOOT x 1 chance 1.0 } }
        }
    }

    private inner class Lair : GiantLair() {
        override val southWest = OborLair.southWest
        override val northEast = OborLair.northEast
        override val arrival = OborLair.arrival
        override val outside = OborLair.outside
        override val boss = CountedBoss.OBOR
        override val npc = GIANT
        override val spawn = OborLair.spawn
        override val key = KEY
        override val chestMessage = "Steps."
        override var Player.gateUnlocked by Attr.boolean()
        override fun isSafe(real: Position) = OborLair.isSafe(real)
        override fun arrived(copy: LairCopy, giant: Npc) { giants += giant }
        override fun createGiant(copy: LairCopy): Npc = giant()
        fun isOpenTo(player: Player) = player.gateUnlocked
    }

    private val lairs = LairWorld()
    private val giants = ArrayList<Npc>()
    private val chest = mock(GameObject::class.java, RETURNS_DEEP_STUBS)
    private lateinit var lair: Lair

    @BeforeEach
    fun open() {
        lair = Lair()
    }

    private fun giant(): Npc = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.isAlive).thenReturn(true)
        `when`(it.state).thenReturn(EntityState.ACTIVE)
        `when`(it.combat.target).thenReturn(null)
    }

    private fun player(vararg items: Item): Player = lairs.player().also {
        val inventory = Inventory(it)
        `when`(it.inventory).thenReturn(inventory)
        items.forEach(inventory::add)
        // Bots go through the gate without a question.
        `when`(it.isBot).thenReturn(true)
    }

    private fun Player.keys() = inventory.computeAmountForId(KEY)
    private fun Player.messages() = mockingDetails(this).invocations.filter { it.method.name == "sendMessage" }
        .map { it.arguments.first().toString() }

    /** What lies on the ground. */
    private fun dropped(): List<Int> = mockingDetails(lairs.world.items).invocations
        .filter { it.method.name == "register" }.map { (it.arguments.first() as GroundItem).id }

    private fun kill(giant: Npc) = `when`(giant.isAlive).thenReturn(false)

    @Test
    fun `the gate is shut without a key, and a key opens it for good`() {
        val player = player()
        lair.knock(player)
        assertNull(LairCopy.of(player))
        assertEquals(listOf("The gate is locked shut."), player.messages())
        player.inventory.add(Item(KEY))
        lair.knock(player)
        assertEquals(1, player.keys())
        assertTrue(lair.isOpenTo(player))
        lair.exit(player)
        assertEquals(lair.outside, player.position)
        player.inventory.remove(Item(KEY))
        lair.knock(player)
        assertEquals(lair.arrival, LairCopy.of(player)!!.real(player.position))
    }

    @Test
    fun `the chest stays shut while the giant lives`() {
        val player = player(Item(KEY, 3))
        lair.knock(player)
        lair.search(player, chest)
        assertEquals(3, player.keys())
        assertEquals("You can't loot the chest whilst Obor is still attacking you!", player.messages().last())
        lairs.tick(GiantLair.RETURN_TICKS)
        assertEquals(1, giants.size)
    }

    @Test
    fun `a key opens the chest once for each kill, and counts it`() {
        val player = player(Item(KEY, 3))
        lair.knock(player)
        kill(giants.single())
        val copy = LairCopy.of(player)!!
        assertTrue(lair.isChestReady(copy))
        lair.search(player, chest)
        assertEquals(2, player.keys())
        assertEquals(listOf(LOOT), dropped())
        assertEquals(1, KillCounts.get(player, CountedBoss.OBOR))
        lair.search(player, chest)
        assertEquals("The chest is empty.", player.messages().last())
        assertEquals(2, player.keys())
        assertEquals(1, KillCounts.get(player, CountedBoss.OBOR))
        // The second click did not call a second giant.
        lairs.tick(GiantLair.RETURN_TICKS - 1)
        assertEquals(1, giants.size)
        lairs.tick(1)
        assertEquals(2, giants.size)
        assertSame(giants.last(), lair.giantIn(copy))
        assertFalse(lair.isChestReady(copy))
        kill(giants.last())
        lair.search(player, chest)
        assertEquals(1, player.keys())
        assertEquals(listOf(LOOT, LOOT), dropped())
        assertEquals(2, KillCounts.get(player, CountedBoss.OBOR))
    }

    @Test
    fun `without a key the chest stays shut, but calls the giant back`() {
        val player = player(Item(KEY))
        lair.knock(player)
        player.inventory.remove(Item(KEY))
        kill(giants.single())
        lair.search(player, chest)
        assertTrue(player.messages().last().endsWith("to open this chest."))
        assertTrue(dropped().isEmpty())
        assertEquals(0, KillCounts.get(player, CountedBoss.OBOR))
        // The key may still come from the floor before the giant is back.
        player.inventory.add(Item(KEY))
        lair.search(player, chest)
        assertEquals(0, player.keys())
        assertEquals(listOf(LOOT), dropped())
        lairs.tick(GiantLair.RETURN_TICKS)
        assertEquals(2, giants.size)
    }

    @Test
    fun `no giant comes back to a lair that is empty, and a new visit has a new one`() {
        val player = player(Item(KEY))
        lair.knock(player)
        kill(giants.single())
        lair.search(player, chest)
        val first = LairCopy.of(player)!!
        lair.exit(player)
        lairs.tick(GiantLair.RETURN_TICKS + 1)
        assertEquals(1, giants.size)
        assertTrue(lairs.pool.instances.isEmpty())
        lair.knock(player)
        assertEquals(2, giants.size)
        assertNotSame(first, LairCopy.of(player))
    }

    @Test
    fun `the giant goes after a player in the pit and leaves them alone on the ledge`() {
        val player = player(Item(KEY))
        lair.knock(player)
        val copy = LairCopy.of(player)!!
        val giant = giants.single()
        fun attacks() = mockingDetails(giant.combat).invocations.count { it.method.name == "attack" }
        player.controllers.process()
        assertEquals(0, attacks())
        assertFalse(lair.canFight(giant, player))
        assertFalse(player.controllers.checkCombat(giant))
        player.move(copy.inside(Position(3091, OborLair.BOTTOM)))
        player.controllers.process()
        assertEquals(1, attacks())
        assertTrue(lair.canFight(giant, player))
        assertTrue(player.controllers.checkCombat(giant))
        repeat(GiantLair.INTEREST_TICKS) { player.controllers.process() }
        val before = attacks()
        player.controllers.process()
        assertEquals(before, attacks())
        player.move(Position(3222, 3222))
        assertFalse(lair.canFight(giant, player))
    }

    @Test
    fun `the club and the key are in the collection log`() {
        val player = player()
        CollectionLog.received(player, CountedBoss.OBOR, Item(OborLair.CLUB))
        CollectionLog.received(player, CountedBoss.OBOR, Item(LOOT))
        assertEquals(1, CollectionLog.count(player, OborLair.CLUB))
        assertEquals(0, CollectionLog.count(player, LOOT))
    }
}
