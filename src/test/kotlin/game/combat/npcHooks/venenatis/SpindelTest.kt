package game.combat.npcHooks.venenatis

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.CombatCompanion
import game.combat.npcHooks.venenatis.VenenatisFight.Kind
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.MobReferenceFixtures
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.SkillSet
import io.luna.game.model.mob.combat.damage.CombatDamageType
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
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.Mockito.withSettings

/**
 * Tests the attacks of Spindel, what they deal, her spiderlings, her web and who she leaves alone.
 *
 * @author cbartram
 */
class SpindelTest {

    private companion object {

        /**
         * A tile in the Web Chasm.
         */
        val DEN_TILE = Position(1632, 11545, 2)

        val DEN: Area = Area.of(1600, 11520, 1663, 11583, 2)

        val STATS = VenenatisStats(bossId = 1, spiderlingId = 2, meleeMax = 14, rangedMax = 31, magicMax = 24,
                                   den = DEN, arena = DEN)

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val world = mock(World::class.java, RETURNS_DEEP_STUBS)
    private var slot = 1

    @Test
    fun `eight ranged and eight magic attacks take turns`() {
        val round = List(8) { Kind.RANGED } + List(8) { Kind.MAGIC }
        assertEquals(round + round, (0 until 32).map { VenenatisFight.styleAt(it) })
    }

    @Test
    fun `the first ranged attack summons and the third magic attack spins`() {
        assertEquals(listOf(0, 16), (0 until 32).filter { VenenatisFight.summonsAt(it) })
        assertEquals(listOf(10, 26), (0 until 32).filter { VenenatisFight.websAt(it) })
    }

    @Test
    fun `she bites only a target next to her`() {
        val boss = npc(DEN_TILE)
        `when`(boss.size()).thenReturn(4)
        val fight = VenenatisFight(boss, STATS)
        val target = player(DEN_TILE.translate(4, 0))
        `when`(target.size()).thenReturn(1)
        assertEquals(Kind.MELEE, fight.choose(target))
        `when`(target.position).thenReturn(DEN_TILE.translate(5, 0))
        assertEquals(Kind.RANGED, fight.choose(target))
    }

    @Test
    fun `protection prayers stop her until a spiderling lives`() {
        val styles = listOf(CombatDamageType.MELEE, CombatDamageType.RANGED, CombatDamageType.MAGIC)
        assertEquals(listOf(14, 31, 24), styles.map { STATS.maxHit(it, praying = false, spiderlings = false) })
        assertEquals(listOf(0, 0, 0), styles.map { STATS.maxHit(it, praying = true, spiderlings = false) })
        assertEquals(listOf(16, 37, 28), styles.map { STATS.maxHit(it, praying = false, spiderlings = true) })
        assertEquals(listOf(4, 9, 7), styles.map { STATS.maxHit(it, praying = true, spiderlings = true) })
    }

    @Test
    fun `no more than ten spiderlings live at once`() {
        assertEquals(2, VenenatisFight.summonCount(0))
        assertEquals(1, VenenatisFight.summonCount(9))
        assertEquals(0, VenenatisFight.summonCount(10))
    }

    @Test
    fun `the web is seven tiles wide and five deep`() {
        val tiles = VenenatisFight.webTiles(DEN_TILE)
        assertEquals(35, tiles.size)
        assertTrue(DEN_TILE.translate(3, 2) in tiles && DEN_TILE.translate(-3, -2) in tiles)
        assertFalse(DEN_TILE.translate(4, 0) in tiles || DEN_TILE.translate(0, 3) in tiles)
    }

    @Test
    fun `the web hurts after it has spread and then ends`() {
        val hurting = (0..100).filter { VenenatisFight.webHurts(it) }
        assertEquals(VenenatisFight.WEB_HURTS_AT, hurting.first())
        assertEquals(VenenatisFight.WEB_TICKS, hurting.size)
    }

    @Test
    fun `a tick in the web takes prayer and run energy`() {
        val bot = InventoryProductionFixtures.bot()
        val prayer = SkillSet(bot).also { it.isFiringEvents = false }.getSkill(Skill.PRAYER)
        prayer.level = 5
        `when`(bot.skill(Skill.PRAYER)).thenReturn(prayer)
        VenenatisFight.drainInWeb(bot)
        assertEquals(2, prayer.level)
        VenenatisFight.drainInWeb(bot)
        assertEquals(0, prayer.level)
        verify(bot, times(2)).increaseRunEnergy(-10.0)
    }

    @Test
    fun `she leaves a player alone who another player has taken over`() {
        val boss = npc(DEN_TILE)
        val victim = player(DEN_TILE)
        fight(victim, boss)
        assertTrue(VenenatisFight.mayHit(boss, victim, DEN))

        fight(player(DEN_TILE), victim)
        assertFalse(VenenatisFight.mayHit(boss, victim, DEN))
    }

    @Test
    fun `she leaves a player alone who is outside the den`() {
        assertFalse(VenenatisFight.mayHit(npc(DEN_TILE), player(Position(1632, 11545)), DEN))
    }

    @Test
    fun `her spiderlings and she count as one opponent`() {
        val boss = npc(DEN_TILE)
        val spiderling = spiderling(boss)
        val victim = player(DEN_TILE)
        fight(victim, boss)
        assertTrue(spiderling.combat.checkMultiCombat(victim))
        assertTrue(victim.combat.checkMultiCombat(spiderling))

        fight(victim, spiderling)
        assertTrue(boss.combat.checkMultiCombat(victim))
        assertFalse(npc(DEN_TILE).combat.checkMultiCombat(victim))

        fight(player(DEN_TILE), victim)
        assertFalse(spiderling.combat.checkMultiCombat(victim))
    }

    /**
     * Makes two mobs each other's current opponent, as a committed attack does.
     */
    private fun fight(first: Mob, second: Mob) {
        first.combat.setLastCombatWith(second)
        first.combat.resetCombatTimer()
        second.combat.setLastCombatWith(first)
        second.combat.resetCombatTimer()
    }

    private fun player(position: Position): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        place(player, position)
        doReturn(PlayerCombatContext(player)).`when`(player).combat
        return player
    }

    private fun npc(position: Position): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        place(npc, position)
        doReturn(NpcCombatContext(npc)).`when`(npc).combat
        return npc
    }

    private fun spiderling(leader: Npc): Npc {
        val npc = mock(Npc::class.java, withSettings().extraInterfaces(CombatCompanion::class.java)
            .defaultAnswer(RETURNS_DEEP_STUBS))
        place(npc, DEN_TILE)
        doReturn(NpcCombatContext(npc)).`when`(npc).combat
        doReturn(leader).`when`(npc as CombatCompanion).leader
        return npc
    }

    private fun place(mob: Mob, position: Position) {
        `when`(mob.world).thenReturn(world)
        `when`(mob.position).thenReturn(position)
        `when`(mob.isAlive).thenReturn(true)
        `when`(mob.state).thenReturn(EntityState.ACTIVE)
        MobReferenceFixtures.register(mob, slot++)
    }
}
