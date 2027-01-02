package game.combat.npcHooks.vetion

import com.google.gson.JsonObject
import engine.bot.coordinator.skill.ScriptFixtures
import game.combat.npcHooks.vetion.VetionFight.Hounds
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.MobList
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageStack
import io.luna.game.model.mob.combat.state.NpcCombatContext
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * Tests the two lives of Vet'ion: when his hounds come, what hurts him, and when he turns back.
 *
 * @author cbartram
 */
class VetionFightTest {

    private companion object {
        const val FULL = 255

        @JvmStatic
        @BeforeAll
        fun fixtures() = ScriptFixtures.initialize()
    }

    private val stats = Vetion.STATS
    private val players = ArrayList<Player>()

    /** The players whom the rules of the area keep out of his fight. */
    private val strangers = HashSet<Player>()
    private var health = FULL
    private var life = 1
    private var id = stats.first
    private val damage = mock(CombatDamageStack::class.java)

    private val boss = mock(Npc::class.java).also { boss ->
        val world = mock(World::class.java)
        @Suppress("UNCHECKED_CAST")
        val list = mock(MobList::class.java) as MobList<Player>
        `when`(list.iterator()).thenAnswer { players.iterator() }
        `when`(world.players).thenReturn(list)
        @Suppress("UNCHECKED_CAST")
        `when`(world.npcs).thenReturn(mock(MobList::class.java) as MobList<Npc>)
        val combat = mock(NpcCombatContext::class.java)
        `when`(combat.damageStack).thenReturn(damage)
        `when`(combat.checkMultiCombat(any())).thenAnswer { it.getArgument<Player>(0) !in strangers }
        `when`(boss.combat).thenReturn(combat)
        `when`(boss.world).thenReturn(world)
        `when`(boss.position).thenReturn(Position(3294, 10201, 1))
        `when`(boss.basePosition).thenReturn(Position(3294, 10201, 1))
        `when`(boss.state).thenReturn(EntityState.ACTIVE)
        `when`(boss.index).thenReturn(1)
        `when`(boss.totalHealth).thenReturn(FULL)
        `when`(boss.isAlive).thenAnswer { health > 0 }
        `when`(boss.health).thenAnswer { health }
        `when`(boss.setHealth(anyInt())).thenAnswer { health = it.getArgument(0); null }
        `when`(boss.spawnCount).thenAnswer { life }
        `when`(boss.id).thenAnswer { id }
        `when`(boss.transform(anyInt())).thenAnswer { id = it.getArgument(0); null }
    }

    private fun enter() {
        players += mock(Player::class.java).also {
            `when`(it.isAlive).thenReturn(true)
            `when`(it.state).thenReturn(EntityState.ACTIVE)
            `when`(it.position).thenReturn(Position(3290, 10200, 1))
        }
    }

    @Test
    fun `only living players in his den count`() {
        enter()
        val fight = VetionFight(boss, stats)
        val player = players.single()
        assertEquals(EntityState.ACTIVE, player.state)
        assertTrue(player.isAlive)
        assertTrue(player.position in stats.area)
        assertEquals(players, fight.players())
        `when`(player.position).thenReturn(Position(3294, 10190, 0))
        assertEquals(emptyList<Player>(), fight.players())
    }

    @Test
    fun `he only hurts players whom he may fight, but everybody keeps his den from being empty`() {
        enter()
        enter()
        strangers += players.last()
        val fight = VetionFight(boss, stats)
        assertEquals(listOf(players.first()), fight.foes())
        assertEquals(players, fight.players())
    }

    @Test
    fun `a tenth of the damage hurts him below half until his hounds are there`() {
        enter()
        val fight = VetionFight(boss, stats)
        assertEquals(40, fight.soften(40))
        health = 128
        assertEquals(40, fight.soften(40))
        health = 127
        assertEquals(4, fight.soften(40))
        assertTrue(fight.process())
        assertEquals(Hounds.CALLED, fight.hounds)
        assertEquals(4, fight.soften(40))
    }

    @Test
    fun `his second form is at full health, keeps the damage for the loot, and waits for hounds again`() {
        enter()
        val record = mapOf(1L to FULL)
        `when`(damage.copy()).thenReturn(record)
        val fight = VetionFight(boss, stats)
        health = 0
        assertTrue(fight.process())
        fight.enrage()
        assertEquals(stats.second, id)
        assertEquals(FULL, health)
        assertTrue(fight.isEnraged)
        assertEquals(Hounds.WAITING, fight.hounds)
        verify(boss.combat).attackDelay = VetionFight.APPEAR_TICKS
        verify(damage).restore(record)
        verify(damage, never()).clear()
    }

    @Test
    fun `nothing hurts him while hounds live, and a new form sends them away`() {
        enter()
        val hound = mock(Npc::class.java)
        val world = boss.world
        `when`(hound.isAlive).thenReturn(true)
        `when`(hound.state).thenReturn(EntityState.ACTIVE)
        `when`(hound.world).thenReturn(world)
        val fight = VetionFight(boss, stats)
        fight.guard(listOf(hound))
        assertEquals(0, fight.soften(40))
        assertTrue(fight.process())
        assertEquals(Hounds.GUARDING, fight.hounds)
        fight.enrage()
        val npcs = world.npcs
        verify(npcs).remove(hound)
        assertEquals(40, fight.soften(40))
    }

    @Test
    fun `he goes on by himself once his hounds are dead`() {
        enter()
        val hound = mock(Npc::class.java)
        val fight = VetionFight(boss, stats)
        fight.guard(listOf(hound))
        assertTrue(fight.process())
        assertEquals(Hounds.DEAD, fight.hounds)
        health = 50
        assertEquals(40, fight.soften(40))
    }

    @Test
    fun `he turns back five minutes after his rebirth`() {
        enter()
        val fight = VetionFight(boss, stats)
        fight.enrage()
        health = 200
        repeat(499) { assertTrue(fight.process()) }
        assertFalse(fight.process())
        assertEquals(stats.first, id)
        assertEquals(FULL, health)
        verify(damage).clear()
    }

    @Test
    fun `he recovers once everybody has left`() {
        enter()
        val fight = VetionFight(boss, stats)
        fight.enrage()
        players.clear()
        repeat(VetionFight.EMPTY_TICKS - 1) { assertTrue(fight.process()) }
        assertFalse(fight.process())
        assertEquals(stats.first, id)
        assertEquals(FULL, health)
    }

    @Test
    fun `only the strongest of several bolts hurts a player`() {
        val place = Position(3290, 10200, 1)
        val beside = place.translate(1, 0)
        val behind = place.translate(-1, -1)
        for (hits in listOf(stats.calm, stats.enraged)) {
            assertEquals(hits.bolt, hits.lightning(listOf(beside, place, behind), place))
            assertEquals(hits.edge, hits.lightning(listOf(beside, behind), place))
            assertNull(hits.lightning(listOf(place.translate(2, 0)), place))
            assertNull(hits.lightning(emptyList(), place))
            // No volley takes more than the wiki's highest hit.
            assertTrue(hits.bolt <= 44)
        }
    }

    @Test
    fun `his next life is another fight`() {
        enter()
        val fight = VetionFight(boss, stats)
        life++
        assertTrue(fight.isOver())
        assertFalse(fight.process())
    }

    @Test
    fun `only the second form has drops, at the rates of the wiki`() {
        val table = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", "w8_vetion.jsonc"),
                                         Array<JsonObject>::class.java).single()
        assertEquals(listOf(6612), table["old_school_ids"].asJsonArray.map { it.asInt })
        val drops = table["drops"].asJsonArray.map { it.asJsonObject }
        fun rates(number: Int) = drops.filter { it["table"].asInt == number }
            .associate { it["id"].asInt to it["rarity"].asDouble }
        // Oak planks and the teleport to the crabs, 8 of 126, are missing.
        val main = drops.filter { it["table"].asInt == 1 && it["rarity"].asDouble < 1 }.sumOf { it["rarity"].asDouble }
        assertEquals(118.0 / 126, main, 1e-6)
        assertEquals(6.0 / 18, rates(2).values.sum(), 1e-6)
        val uniques = mapOf(8155 to 196, 7158 to 256, 7963 to 256, 8166 to 360, 8160 to 512)
        assertEquals(uniques.keys, rates(3).keys)
        uniques.forEach { (item, oneIn) -> assertEquals(1.0 / oneIn, rates(3).getValue(item), 1e-6) }
    }
}
