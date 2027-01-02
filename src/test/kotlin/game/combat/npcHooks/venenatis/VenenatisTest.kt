package game.combat.npcHooks.venenatis

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.killcount.CountedBoss
import engine.bot.coordinator.skill.SlayerScriptFactory
import game.combat.npcHooks.venenatis.VenenatisFight.Kind
import game.content.dwarfMulticannon.DwarfMulticannon
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs
import game.skill.slayer.SlayerTaskType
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests what sets Venenatis apart from Spindel: she fights everybody in the Silk Chasm at once.
 *
 * @author cbartram
 */
class VenenatisTest {

    private companion object {

        /**
         * Where she stands, on 4x4 tiles, which is where several can fight at once.
         */
        val LAIR_TILE = Position(3421, 10202, 2)

        val STATS = VenenatisStats(bossId = 1, spiderlingId = 2, meleeMax = 21, rangedMax = 35, magicMax = 30,
                                   den = WildernessLair.VENENATIS.area, arena = WildernessLair.VENENATIS.area, group = true)

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val world = mock(World::class.java, RETURNS_DEEP_STUBS)
    private val players = ArrayList<Player>()
    private val boss = npc(LAIR_TILE)
    private var slot = 1

    @BeforeEach
    fun fillWorld() {
        `when`(world.players.iterator()).thenAnswer { players.iterator() }
        // Nothing can appear and she can't move, so that only her attacks count.
        `when`(world.collisionManager.isBlocked(any(), anyBoolean())).thenReturn(true)
    }

    @Test
    fun `one attack hits everybody near her, by where they stand`() {
        val beside = player(LAIR_TILE.translate(4, 0))
        val behind = player(LAIR_TILE.translate(-1, 2))
        val away = player(LAIR_TILE.translate(8, 8))
        player(LAIR_TILE.translate(0, -17)) // Too far, next to the exit.
        player(Position(LAIR_TILE.x + 5, LAIR_TILE.y, 0)) // On another plane.
        val fight = VenenatisFight(boss, STATS)
        assertEquals(listOf(away, beside, behind), fight.victims(away))
        assertEquals(listOf(Kind.RANGED, Kind.MELEE, Kind.MELEE), fight.victims(away).map { fight.choose(it) })
    }

    @Test
    fun `alone against one player she hits nobody else`() {
        val target = player(LAIR_TILE.translate(4, 0))
        player(LAIR_TILE.translate(8, 8))
        assertEquals(listOf<Mob>(target), VenenatisFight(boss, STATS.copy(group = false)).victims(target))
    }

    @Test
    fun `bites move the round on in a group fight only`() {
        val beside = player(LAIR_TILE.translate(4, 0))
        val away = player(LAIR_TILE.translate(8, 8))
        fun afterBites(bites: Int, stats: VenenatisStats): Kind {
            val fight = VenenatisFight(boss, stats)
            repeat(bites) { fight.onAttack(Kind.MELEE, beside) }
            return fight.choose(away)
        }
        assertEquals(Kind.RANGED, afterBites(7, STATS))
        assertEquals(Kind.MAGIC, afterBites(8, STATS))
        assertEquals(Kind.RANGED, afterBites(8, STATS.copy(group = false)))
    }

    @Test
    fun `she moves sooner among more than ten players`() {
        assertEquals(listOf(4, 4, 2, 2), listOf(1, 10, 11, 50).map { VenenatisFight.attacksPerMove(it) })
    }

    @Test
    fun `her hits are those of the wiki and prayers stop them`() {
        val styles = listOf(CombatDamageType.MELEE, CombatDamageType.RANGED, CombatDamageType.MAGIC)
        val real = Venenatis.STATS
        assertEquals(listOf(21, 35, 30), styles.map { real.maxHit(it, praying = false, spiderlings = false) })
        assertEquals(listOf(0, 0, 0), styles.map { real.maxHit(it, praying = true, spiderlings = false) })
        assertTrue(styles.all { real.maxHit(it, praying = true, spiderlings = true) > 0 })
        assertTrue(real.group && !Spindel.STATS.group)
    }

    @Test
    fun `bots and players can tell her next attack by where they stand`() {
        assertEquals(CombatDamageType.MELEE, VenenatisFight.styleAgainst(boss, player(LAIR_TILE.translate(4, 0))))
        assertEquals(CombatDamageType.RANGED, VenenatisFight.styleAgainst(boss, player(LAIR_TILE.translate(8, 8))))
    }

    @Test
    fun `her lair is open and lets players in across from the exit`() {
        assertTrue(WildernessLair.VENENATIS.isOpen)
        val arrival = WildernessLairs.ENTRANCES.first { it.lair == WildernessLair.VENENATIS }.to
        assertTrue(arrival in Venenatis.STATS.arena && arrival.y > LAIR_TILE.y + boss.size())
    }

    @Test
    fun `she counts for a spider task, but no task leads a bot to her`() {
        assertTrue(Venenatis.ID in SlayerTaskType.SPIDER.npcs)
        for (wilderness in listOf(true, false)) {
            val zones = SlayerScriptFactory.ordinaryCamps(SlayerTaskType.SPIDER, wilderness).map { it.first.zone }.toList()
            assertFalse(SubZone.VENENATIS_LAIR in zones)
        }
    }

    @Test
    fun `nobody sets up a cannon in her lair`() {
        assertEquals("It doesn't seem safe to set up a cannon here.", DwarfMulticannon.checkSetUp(LAIR_TILE))
    }

    @Test
    fun `ten fighters share her loot by their damage`() {
        val loot = CountedBoss.VENENATIS.loot!!
        val fighters = List(12) { player(LAIR_TILE) }
        val shares = loot.split(fighters.withIndex().associate { (index, fighter) -> fighter to 100 - index }, 1_134)
        assertEquals(fighters.take(10), shares.map { it.player })
        assertTrue(shares.all { it.part == 0.25 }, "each of them gets a quarter at least")
    }

    private fun player(position: Position): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        place(player, position, 1)
        doReturn(PlayerCombatContext(player)).`when`(player).combat
        players += player
        return player
    }

    private fun npc(position: Position): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        place(npc, position, 4)
        doReturn(NpcCombatContext(npc)).`when`(npc).combat
        return npc
    }

    private fun place(mob: Mob, position: Position, size: Int) {
        `when`(mob.world).thenReturn(world)
        `when`(mob.position).thenReturn(position)
        `when`(mob.size()).thenReturn(size)
        `when`(mob.isAlive).thenReturn(true)
        `when`(mob.state).thenReturn(EntityState.ACTIVE)
        MobReferenceFixtures.register(mob, slot++)
    }
}
