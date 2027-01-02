package game.combat.npcHooks.callisto

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import engine.bot.coordinator.skill.SlayerScriptFactory
import engine.combat.prayer.CombatPrayer
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.MobReferenceFixtures
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.state.NpcCombatContext
import io.luna.game.model.mob.combat.state.PlayerCombatContext
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests what Callisto does otherwise than Artio: how hard he hits, whom his orb strikes, how traps stop a knockback, and
 * which prayer helps whom.
 *
 * @author cbartram
 */
class CallistoTest {

    private companion object {

        /**
         * A tile in Callisto's Den.
         */
        val DEN = Position(3359, 10330)

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val world = mock(World::class.java, RETURNS_DEEP_STUBS)
    private var slot = 1

    private fun bear(): Npc = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.health).thenReturn(1000)
        `when`(it.totalHealth).thenReturn(1000)
        `when`(it.isAlive).thenReturn(true)
        `when`(it.state).thenReturn(EntityState.ACTIVE)
        `when`(it.size()).thenReturn(5)
        place(it, DEN)
        val combat = NpcCombatContext(it)
        doReturn(combat).`when`(it).combat
    }

    private fun place(mob: Mob, at: Position) {
        `when`(mob.world).thenReturn(world)
        `when`(mob.position).thenReturn(at)
        MobReferenceFixtures.register(mob, slot++)
    }

    /** A player whose size counts for distances. */
    private fun player(at: Position): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        place(player, at)
        `when`(player.size()).thenReturn(1)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        val combat = PlayerCombatContext(player)
        doReturn(combat).`when`(player).combat
        return player
    }

    /** A player whose prayers can be switched on by the test. */
    private fun prayingPlayer(prayer: CombatPrayer? = null): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.asPlr()).thenReturn(player)
        if (prayer != null) `when`(player.combat.prayers.isActive(prayer)).thenReturn(true)
        return player
    }

    private fun fight(npc: Npc = bear()) = CallistoFight(npc, CallistoStats.CALLISTO)

    @Test
    fun `his bite deals 35 to 55, and half of that through prayer`() {
        val fight = fight()
        val open = (1..3000).map { fight.melee(prayingPlayer(), 1.0).rawAmount }
        assertEquals(35 to 55, open.min() to open.max())
        val prayed = prayingPlayer(CombatPrayer.PROTECT_FROM_MELEE)
        val halved = (1..3000).map { fight.melee(prayed, 1.0).rawAmount }
        assertEquals(17 to 27, halved.min() to halved.max())
    }

    @Test
    fun `his rocks deal up to 31 and nothing through prayer`() {
        val fight = fight()
        val open = (1..3000).map { fight.ranged(prayingPlayer(), 1.0).rawAmount }
        assertEquals(0 to 31, open.min() to open.max())
        val prayed = prayingPlayer(CombatPrayer.PROTECT_FROM_MISSILES)
        assertTrue((1..200).all { fight.ranged(prayed, 1.0).rawAmount == 0 })
    }

    @Test
    fun `a trap stops a knockback in front of it and hurts like a wall`() {
        val trap = DEN.translate(0, 2)
        val push = CallistoFight.push(DEN, Direction.NORTH, { _, _ -> true }, setOf(trap), trapsBlock = true)
        assertEquals(CallistoFight.Push(DEN.translate(0, 1), 1, false), push)
        assertEquals(35, CallistoFight.knockbackDamage(push.tiles, push.intoTrap))
        val adjacent = CallistoFight.push(DEN, Direction.NORTH, { _, _ -> true }, setOf(DEN.translate(0, 1)), true)
        assertEquals(50, CallistoFight.knockbackDamage(adjacent.tiles, adjacent.intoTrap))
    }

    @Test
    fun `his orb strikes his target and everybody next to it`() {
        val fight = fight()
        val target = player(DEN.translate(8, 0))
        val beside = player(DEN.translate(9, 1))
        val away = player(DEN.translate(10, 0))
        val players = world.players
        doReturn(mutableListOf(target, beside, away).iterator()).`when`(players).iterator()
        assertEquals(setOf(target, beside), fight.struckByOrb(target.position).toSet())
    }

    @Test
    fun `he counts for a bear task, but no task leads a bot to him`() {
        assertTrue(ImportedNpcs.npc(6609) in SlayerTaskType.BEAR.npcs)
        for (wilderness in listOf(true, false)) {
            val zones = SlayerScriptFactory.ordinaryCamps(SlayerTaskType.BEAR, wilderness).map { it.first.zone }.toList()
            assertFalse(SubZone.CALLISTO_LAIR in zones)
        }
    }

    @Test
    fun `those away from his target protect themselves from his rocks`() {
        val npc = bear()
        val fight = CallistoFight.of(npc, CallistoStats.CALLISTO)
        val target = player(DEN.translate(-1, 0))
        val beside = player(DEN.translate(-1, 1))
        val away = player(DEN.translate(-6, 0))
        npc.combat.target = target
        `when`(world.collisionManager.reached(any(), any<Mob>(), any())).thenReturn(true)
        val styles = { listOf(target, beside, away).map { CallistoFight.styleAgainst(npc, it) } }
        assertEquals(listOf(CombatDamageType.MELEE, CombatDamageType.MELEE, CombatDamageType.RANGED), styles())

        // Out of reach, but he walks up to them before his next attack.
        `when`(world.collisionManager.reached(any(), any<Mob>(), any())).thenReturn(false)
        assertEquals(CombatDamageType.MELEE, CallistoFight.styleAgainst(npc, target))

        `when`(npc.status.isHeldBySpell()).thenReturn(true)
        assertEquals(List(3) { CombatDamageType.RANGED }, styles())

        while (fight.choose(false) != CallistoAttack.Kind.KNOCKBACK) fight.count(CallistoAttack.Kind.RANGED)
        assertEquals(listOf(CombatDamageType.MAGIC, CombatDamageType.MAGIC, CombatDamageType.RANGED), styles())
    }
}
