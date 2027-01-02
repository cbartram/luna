package game.combat.npcHooks.callisto

import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import api.bot.script.InventoryProductionFixtures
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.callisto.CallistoAttack.Kind
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.MobReferenceFixtures
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.state.NpcCombatContext
import io.luna.game.model.mob.combat.state.PlayerCombatContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Random

/**
 * Tests which attacks Artio chooses, how hard she hits, how far she knocks back and when she has to stop.
 *
 * @author cbartram
 */
class ArtioTest {

    private companion object {

        /**
         * A tile in Hunter's End.
         */
        val DEN = Position(1759, 11540)

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val world = mock(World::class.java, RETURNS_DEEP_STUBS)
    private var slot = 1

    private fun bear(health: Int = 450): Npc = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.health).thenReturn(health)
        `when`(it.totalHealth).thenReturn(450)
        `when`(it.isAlive).thenReturn(true)
        `when`(it.state).thenReturn(EntityState.ACTIVE)
        place(it)
        val combat = NpcCombatContext(it)
        doReturn(combat).`when`(it).combat
    }

    private fun fight(npc: Npc = bear()) = CallistoFight(npc, CallistoStats.ARTIO)

    private fun place(mob: Mob) {
        `when`(mob.world).thenReturn(world)
        `when`(mob.position).thenReturn(DEN)
        MobReferenceFixtures.register(mob, slot++)
    }

    /** A player whose prayers can be switched on by the test. */
    private fun prayingPlayer(prayer: CombatPrayer? = null): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.asPlr()).thenReturn(player)
        if (prayer != null) `when`(player.combat.prayers.isActive(prayer)).thenReturn(true)
        return player
    }

    /** A player in the den with real combat rules. */
    private fun player(): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        place(player)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        val combat = PlayerCombatContext(player)
        doReturn(combat).`when`(player).combat
        return player
    }

    private fun engage(first: Mob, second: Mob) {
        first.combat.setLastCombatWith(second)
        first.combat.resetCombatTimer()
        second.combat.setLastCombatWith(first)
        second.combat.resetCombatTimer()
    }

    @Test
    fun `she bites in reach, throws out of reach and sends an orb every few attacks`() {
        val fight = fight()
        assertEquals(Kind.MELEE, fight.choose(true))
        assertEquals(Kind.RANGED, fight.choose(false))
        var attacks = 0
        while (fight.choose(true) != Kind.KNOCKBACK) {
            fight.count(Kind.MELEE)
            attacks++
        }
        assertTrue(attacks in CallistoFight.LEAST_ATTACKS_TO_ORB - 1 until CallistoFight.MOST_ATTACKS_TO_ORB)
        fight.count(Kind.KNOCKBACK, Random(1))
        assertEquals(Kind.MELEE, fight.choose(true))
    }

    @Test
    fun `her bite deals 15 to 35, and half of that through prayer`() {
        val fight = fight()
        val open = (1..2000).map { fight.melee(prayingPlayer(), 1.0).rawAmount }
        assertEquals(15 to 35, open.min() to open.max())
        val prayed = prayingPlayer(CombatPrayer.PROTECT_FROM_MELEE)
        val halved = (1..2000).map { fight.melee(prayed, 1.0).rawAmount }
        assertEquals(7 to 17, halved.min() to halved.max())
    }

    @Test
    fun `her rocks deal up to 17 and nothing through prayer`() {
        val fight = fight()
        val open = (1..2000).map { fight.ranged(prayingPlayer(), 1.0).rawAmount }
        assertEquals(0 to 17, open.min() to open.max())
        val prayed = prayingPlayer(CombatPrayer.PROTECT_FROM_MISSILES)
        assertTrue((1..200).all { fight.ranged(prayed, 1.0).rawAmount == 0 })
    }

    @Test
    fun `she roars at two thirds and lays traps with every attack after one third`() {
        val npc = bear(health = 297)
        val fight = fight(npc)
        assertEquals(Kind.ROAR, fight.choose(true))
        fight.count(Kind.ROAR)
        assertTrue(fight.laysTraps(Kind.ROAR))
        assertEquals(Kind.MELEE, fight.choose(true))
        assertFalse(fight.laysTraps(Kind.MELEE))

        `when`(npc.health).thenReturn(148)
        assertEquals(Kind.ROAR, fight.choose(true))
        fight.count(Kind.ROAR)
        assertTrue(fight.laysTraps(Kind.MELEE))
        assertTrue(fight.laysTraps(Kind.RANGED))
    }

    @Test
    fun `a knockback hurts more the sooner something stops it`() {
        assertEquals(listOf(50, 35, 20, 5), (0..3).map { CallistoFight.knockbackDamage(it, false) })
        assertEquals(5, CallistoFight.knockbackDamage(1, true))
        val open = CallistoFight.push(DEN, Direction.NORTH, { _, _ -> true }, emptySet())
        assertEquals(CallistoFight.Push(DEN.translate(0, 3), 3, false), open)
        val wall = CallistoFight.push(DEN, Direction.NORTH, { from, _ -> from == DEN }, emptySet())
        assertEquals(CallistoFight.Push(DEN.translate(0, 1), 1, false), wall)
        val trapped = CallistoFight.push(DEN, Direction.NORTH, { _, _ -> true }, setOf(DEN.translate(0, 2)))
        assertEquals(CallistoFight.Push(DEN.translate(0, 2), 2, true), trapped)
    }

    @Test
    fun `she stops once another player takes over the fight`() {
        val npc = bear()
        val fight = fight(npc)
        val victim = player()
        engage(npc, victim)
        assertTrue(fight.canHurt(victim))

        engage(player(), victim)
        assertFalse(fight.canHurt(victim))
    }

    @Test
    fun anEmptyDenHealsHerAndEndsTheFight() {
        val bear = bear(health = 100)
        val fight = fight(bear)
        val visitors = mutableListOf(player())
        val players = world.players
        doReturn(visitors.iterator()).`when`(players).iterator()
        assertTrue(fight.process())
        verify(bear, never()).health = 450

        doReturn(mutableListOf<Player>().iterator()).`when`(players).iterator()
        assertFalse(fight.process())
        verify(bear).health = 450
    }
}
