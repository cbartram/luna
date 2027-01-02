package api.bot.boss

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.venenatis.Spindel
import game.combat.npcHooks.venenatis.Venenatis
import game.combat.npcHooks.vetion.Vetion
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

/**
 * Checks when the fights in the lairs end and stop watching the floor.
 *
 * @author cbartram
 */
class LairFightEndTest {

    private companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    /**
     * How often a fight looked for its boss.
     */
    private var looked = 0

    private val players = ArrayList<Player>()

    private fun fighter(target: BossTarget, food: Int = 20): Bot = InventoryProductionFixtures.bot().also { bot ->
        `when`(bot.position).thenReturn(target.zone.inside)
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.world.currentTick).thenReturn(0L)
        `when`(bot.combat.target).thenReturn(null)
        repeat(food) { InventoryProductionFixtures.inventory(bot, Item(385)) }
        InventoryProductionFixtures.inventory(bot, Item(2434))
    }

    private fun hunter(bot: Bot): Player = mock(Player::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.combat.target).thenReturn(bot)
    }

    private val noNpcs: ((Npc) -> Boolean) -> Collection<Npc> = {
        looked++
        emptyList()
    }

    private fun artio(bot: Bot) = LairBossFight(bot, BossTarget.ARTIO, { players }, noNpcs)

    private fun calvarion(bot: Bot) = VetionBotFight(bot, false, BossTarget.CALVARION, { players }, noNpcs)

    @Test
    fun `the floor is not watched while a player attacks the bot`() {
        val atArtio = fighter(BossTarget.ARTIO)
        val atCalvarion = fighter(BossTarget.CALVARION)
        assertTrue(artio(atArtio).watches())
        assertTrue(calvarion(atCalvarion).watches())
        players += hunter(atArtio)
        assertFalse(artio(atArtio).watches())
        players[0] = hunter(atCalvarion)
        assertFalse(calvarion(atCalvarion).watches())
    }

    @Test
    fun `the floor is not watched while the bot fights back`() {
        val bot = fighter(BossTarget.ARTIO)
        val foe = mock(Player::class.java)
        `when`(bot.combat.target).thenReturn(foe)
        assertFalse(artio(bot).watches())
    }

    @Test
    fun `the fight ends when a player attacks`() = runBlocking<Unit> {
        val bot = fighter(BossTarget.ARTIO)
        players += hunter(bot)
        assertFalse(artio(bot).react { true })
        assertEquals(0, looked)
    }

    @Test
    fun `the fight ends when the supplies are out`() = runBlocking<Unit> {
        assertFalse(artio(fighter(BossTarget.ARTIO, food = 0)).react { true })
        assertEquals(0, looked)
    }

    @Test
    fun `the fight ends when the boss is dead`() = runBlocking<Unit> {
        assertFalse(artio(fighter(BossTarget.ARTIO)).react { true })
        assertEquals(1, looked)
    }

    @Test
    fun `a kill asks once whether there is enough for another fight`() {
        val check = AfterKillCheck()
        assertFalse(check.isShort { false })
        check.killed()
        assertFalse(check.isShort { true })
        assertFalse(check.isShort { false })
        check.killed()
        assertTrue(check.isShort { false })
        assertTrue(check.isShort { false })
        check.clear()
        assertFalse(check.isShort { false })
    }

    @Test
    fun `a lair fight answers its own boss and Vet'ion's does not`() {
        fun npc(id: Int) = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }
        val spindel = LairBossFight(fighter(BossTarget.SPINDEL), BossTarget.SPINDEL, { players }, noNpcs)
        assertTrue(spindel.answers(npc(Spindel.ID)))
        assertTrue(spindel.answers(npc(Spindel.SPIDERLING)))
        assertFalse(artio(fighter(BossTarget.ARTIO)).answers(npc(Spindel.ID)))
        val vetion = VetionBotFight(fighter(BossTarget.VETION), false, BossTarget.VETION, { players }, noNpcs)
        assertFalse(vetion.answers(npc(Vetion.STATS.first)))
    }

    @Test
    fun `loot goes on beside a boss only while the bot is not hurt`() {
        val bot = fighter(BossTarget.SPINDEL)
        `when`(bot.totalHealth).thenReturn(99)
        val boss = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(boss.id).thenReturn(Spindel.ID)
        `when`(boss.isAlive).thenReturn(true)
        val fight = LairBossFight(bot, BossTarget.SPINDEL, { players }) { test -> listOf(boss).filter(test) }
        assertTrue(fight.coversLoot())
        `when`(bot.health).thenReturn(20)
        assertFalse(fight.coversLoot())
    }

    /**
     * Venenatis on her usual place, whom the bot has not fought for a while.
     */
    private fun venenatis(bot: Bot, alive: Boolean = true): LairBossFight {
        val boss = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(boss.id).thenReturn(Venenatis.ID)
        `when`(boss.isAlive).thenReturn(alive)
        `when`(boss.size()).thenReturn(4)
        `when`(boss.position).thenReturn(Position(3421, 10202, 2))
        `when`(bot.size()).thenReturn(1)
        `when`(bot.prayer.level).thenReturn(40)
        `when`(bot.world.currentTick).thenReturn(50L)
        return LairBossFight(bot, BossTarget.VENENATIS, { players }, { test -> listOf(boss).filter(test) })
    }

    @Test
    fun `a bot on its way out prays against a boss who has come back`() {
        val bot = fighter(BossTarget.VENENATIS)
        val prayers = bot.combat.prayers
        `when`(bot.position).thenReturn(Position(3423, 10190, 2))
        assertTrue(venenatis(bot).keepsGuard())
        verify(prayers).activateIfOff(CombatPrayer.PROTECT_FROM_MISSILES)

        `when`(bot.position).thenReturn(Position(3423, 10201, 2))
        assertTrue(venenatis(bot).keepsGuard())
        verify(prayers).activateIfOff(CombatPrayer.PROTECT_FROM_MELEE)
    }

    @Test
    fun `the prayers of a bot go off outside and stay off while the boss is dead`() {
        val bot = fighter(BossTarget.VENENATIS)
        val prayers = bot.combat.prayers
        assertTrue(venenatis(bot, alive = false).keepsGuard())
        verifyNoInteractions(prayers)

        `when`(bot.position).thenReturn(Position(3346, 10290, 0))
        assertFalse(venenatis(bot).keepsGuard())
        verify(prayers).deactivateAll()
    }

    @Test
    fun `the prayers of a bot that fights a player are left alone`() {
        val bot = fighter(BossTarget.VENENATIS)
        val prayers = bot.combat.prayers
        val killer = hunter(bot)
        players += killer
        fun everywhere() {
            `when`(bot.position).thenReturn(Position(3423, 10190, 2))
            assertTrue(venenatis(bot).keepsGuard())
            `when`(bot.position).thenReturn(Position(3346, 10290, 0))
            assertFalse(venenatis(bot).keepsGuard())
        }
        everywhere()

        // The player looks away for a moment, and the bot still fights back.
        `when`(killer.combat.target).thenReturn(null)
        `when`(bot.combat.target).thenReturn(killer)
        everywhere()
        verifyNoInteractions(prayers)
    }
}
