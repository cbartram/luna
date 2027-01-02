package game.combat.npcHooks.bryophyta

import api.bot.script.InventoryProductionFixtures
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.MobReferenceFixtures
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.state.NpcCombatContext
import io.luna.game.model.mob.combat.state.PlayerCombatContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.Random

/**
 * Tests how Bryophyta chooses her attacks, when growthlings come, and what hurts them and her.
 *
 * @author cbartram
 */
class BryophytaTest {

    private companion object {
        val LAIR_TILE = Position(3219, 9932)
        const val BRONZE_AXE = 1351
        const val BATTLEAXE = 1375
        const val SECATEURS = 5329

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    /**
     * Rolls that always call growthlings.
     */
    private class Always : Random() {
        override fun nextInt(bound: Int) = 0
    }

    private val world = mock(World::class.java, RETURNS_DEEP_STUBS)
    private var slot = 1
    private val boss = npc(LAIR_TILE, 3, 115)
    private val player = player(LAIR_TILE.translate(-1, 0))

    private fun npc(position: Position, size: Int, health: Int): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        place(npc, position, size)
        doReturn(NpcCombatContext(npc)).`when`(npc).combat
        health(npc, health)
        `when`(npc.totalHealth).thenReturn(health)
        return npc
    }

    private fun player(position: Position): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        place(player, position, 1)
        doReturn(PlayerCombatContext(player)).`when`(player).combat
        return player
    }

    private fun place(mob: Mob, position: Position, size: Int) {
        `when`(mob.world).thenReturn(world)
        `when`(mob.position).thenReturn(position)
        `when`(mob.size()).thenReturn(size)
        `when`(mob.isAlive).thenReturn(true)
        `when`(mob.state).thenReturn(EntityState.ACTIVE)
        MobReferenceFixtures.register(mob, slot++)
    }

    private fun health(npc: Npc, health: Int) {
        doReturn(health).`when`(npc).health
    }

    private fun wield(id: Int) {
        `when`(player.equipment.computeIdForIndex(3)).thenReturn(id)
    }

    @Test
    fun `she only strikes those next to her, and casts on everybody`() {
        assertTrue(BryophytaAttack.isInReach(boss, player))
        assertTrue(BryophytaAttack.isInReach(boss, player(LAIR_TILE.translate(1, 3))))
        assertFalse(BryophytaAttack.isInReach(boss, player(LAIR_TILE.translate(3, 3))), "over the corner")
        assertFalse(BryophytaAttack.isInReach(boss, player(LAIR_TILE.translate(1, 1))), "below her")
        assertFalse(BryophytaAttack.isInReach(boss, player(LAIR_TILE.translate(4, 0))))
        assertFalse(BryophytaAttack.isInReach(boss, player(LAIR_TILE.translate(-2, 0))))
        val random = Random(227)
        assertTrue((1..100).all { BryophytaAttack.choosesSpell(inReach = false, random) })
        assertEquals(500.0, (1..1000).count { BryophytaAttack.choosesSpell(inReach = true, random) }.toDouble(), 60.0)
    }

    @Test
    fun `growthlings come once a quarter of her health is gone`() {
        assertFalse(BryophytaFight.isWounded(115, 115))
        assertFalse(BryophytaFight.isWounded(87, 115))
        assertTrue(BryophytaFight.isWounded(86, 115))
    }

    @Test
    fun `growthlings appear around her and on no blocked tile`() {
        val places = BryophytaFight.places(LAIR_TILE) { it.x == LAIR_TILE.x - 1 }
        assertEquals(11, places.size)
        assertTrue(places.all { LAIR_TILE.computeFootprintDistance(it, 3, 1) == 1 })
    }

    @Test
    fun `she calls nobody while she is healthy, protected or tired`() {
        // Every tile is blocked, so that a call brings nobody and only the question for tiles shows it.
        `when`(world.collisionManager.isBlocked(any(), anyBoolean())).thenReturn(true)
        val collision = world.collisionManager
        val fight = BryophytaFight(boss, Always())
        fight.countAttack(player)
        verify(collision, never()).isBlocked(any(), anyBoolean())

        health(boss, 80)
        val growthling = npc(LAIR_TILE.translate(-1, -1), 1, 10)
        fight.protect(growthling)
        assertTrue(fight.isProtected)
        fight.countAttack(player)
        verify(collision, never()).isBlocked(any(), anyBoolean())

        `when`(growthling.isAlive).thenReturn(false)
        assertFalse(fight.isProtected)
        `when`(world.currentTick).thenReturn(100)
        fight.countAttack(player)
        verify(collision, times(16)).isBlocked(any(), anyBoolean())
        `when`(world.currentTick).thenReturn(119)
        fight.countAttack(player)
        verify(collision, times(16)).isBlocked(any(), anyBoolean())
        `when`(world.currentTick).thenReturn(120)
        fight.countAttack(player)
        verify(collision, times(32)).isBlocked(any(), anyBoolean())
    }

    @Test
    fun `growthlings go away with her`() {
        val growthling = npc(LAIR_TILE.translate(-1, -1), 1, 10)
        `when`(growthling.world).thenReturn(world)
        val fight = BryophytaFight(boss, Always())
        fight.protect(growthling)
        fight.end()
        verify(world.npcs).remove(growthling)
        assertFalse(fight.isProtected)
    }

    @Test
    fun `only woodcutting axes and secateurs finish growthlings`() {
        assertTrue(listOf(BRONZE_AXE, SECATEURS, 7409, 6739).all { it in GrowthlingCut.TOOLS })
        assertFalse(BATTLEAXE in GrowthlingCut.TOOLS)
    }

    @Test
    fun `a wielded axe kills with one hit and other weapons leave the last hitpoint`() {
        val growthling = npc(LAIR_TILE.translate(-1, -1), 1, 10)
        fun hit(amount: Int) = CombatDamageRequest.builder(player, growthling, CombatDamageType.MELEE)
            .setBaseAccuracy(1.0).setBaseMaxHit(0).setFlatBonusDamage(amount).build().resolve()
        wield(BATTLEAXE)
        assertEquals(4, GrowthlingCut.hit(player, growthling, hit(4))!!.rawAmount)
        assertEquals(9, GrowthlingCut.hit(player, growthling, hit(25))!!.rawAmount)
        health(growthling, 1)
        assertEquals(0, GrowthlingCut.hit(player, growthling, hit(25))!!.rawAmount)
        health(growthling, 10)
        wield(BRONZE_AXE)
        assertEquals(10, GrowthlingCut.hit(player, growthling, hit(1))!!.rawAmount)
    }

    @Test
    fun `an axe out of the inventory cuts a growthling down once`() {
        val growthling = npc(LAIR_TILE.translate(-1, -1), 1, 10)
        val queue = ActionQueue(player)
        var submitted = 0
        doAnswer {
            submitted++
            queue.submit(it.getArgument(0))
        }.`when`(player).submitAction(any())
        `when`(player.inventory.contains(BRONZE_AXE)).thenReturn(true)
        GrowthlingCut.cut(player, growthling, BATTLEAXE)
        assertEquals(0, submitted, "a battleaxe does not cut")
        GrowthlingCut.cut(player, growthling, BRONZE_AXE)
        assertEquals(1, submitted)
        verify(player).animation(any())
        assertTrue(growthling.combat.isExecutionPending, "the cut is on its way")
        GrowthlingCut.cut(player, growthling, BRONZE_AXE)
        assertEquals(1, submitted, "one cut at a time")
    }
}
