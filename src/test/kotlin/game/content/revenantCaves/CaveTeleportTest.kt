package game.content.revenantCaves

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.revenants.Revenants
import game.content.revenantCaves.CaveTeleport.Companion.submitTeleport
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.action.Action
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.state.CombatContext
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks the wait before a teleport out of the Revenant Caves, and who sees what a revenant makes a player lose.
 *
 * @author cbartram
 */
class CaveTeleportTest {

    companion object {

        private val CAVE = Position(3200, 10100)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private lateinit var plr: Bot
    private val teleport = mock(TeleportAction::class.java)
    private var wait: CaveTeleport? = null

    @BeforeEach
    fun prepare() {
        plr = InventoryProductionFixtures.bot()
        `when`(plr.isAlive).thenReturn(true)
        `when`(plr.position).thenReturn(CAVE)
        `when`(teleport.isAllowed()).thenReturn(true)
        attacked(fighting = true, now = false)
        doAnswer { call ->
            (call.getArgument<Action<*>>(0) as? CaveTeleport)?.let { wait = it }
            null
        }.`when`(plr).submitAction(any())
    }

    private fun attacked(fighting: Boolean, now: Boolean) {
        `when`(plr.combat.isAttackedByNpc(CombatContext.COMBAT_TIMER_TICKS)).thenReturn(fighting)
        `when`(plr.combat.isAttackedByNpc(1)).thenReturn(now)
    }

    @Test
    fun aTeleportStartsAtOnceWithoutAFight() {
        attacked(fighting = false, now = false)
        plr.submitTeleport(teleport)
        verify(plr).submitAction(teleport)
    }

    @Test
    fun aTeleportStartsAtOnceOutsideTheCaves() {
        `when`(plr.position).thenReturn(Position(3100, 3650))
        plr.submitTeleport(teleport)
        verify(plr).submitAction(teleport)
    }

    @Test
    fun aFightHoldsItForTwoTicks() {
        plr.submitTeleport(teleport)
        assertFalse(wait!!.run())
        verify(plr, never()).submitAction(teleport)
        assertTrue(wait!!.run())
        verify(plr).submitAction(teleport)
    }

    @Test
    fun anotherAttackStartsTheWaitAgain() {
        plr.submitTeleport(teleport)
        assertFalse(wait!!.run())
        attacked(fighting = true, now = true)
        assertFalse(wait!!.run())
        attacked(fighting = true, now = false)
        assertFalse(wait!!.run())
        assertTrue(wait!!.run())
        verify(plr).submitAction(teleport)
    }

    @Test
    fun aStepGivesItUp() {
        plr.submitTeleport(teleport)
        `when`(plr.position).thenReturn(CAVE.translate(1, 0))
        assertTrue(wait!!.run())
        verify(plr, never()).submitAction(teleport)
    }

    @Test
    fun aForbiddenTeleportDoesNotWait() {
        `when`(teleport.isAllowed()).thenReturn(false)
        plr.submitTeleport(teleport)
        verify(plr, never()).submitAction(any())
    }

    @Test
    fun everybodySeesWhatARevenantMakesAPlayerLose() {
        fun lastHitBy(id: Int) {
            val npc = mock(Npc::class.java)
            `when`(npc.id).thenReturn(id)
            `when`(plr.combat.lastDamageReceived?.attacker).thenReturn(npc)
        }
        // No player did any damage, so the death has no source.
        lastHitBy(Revenants.IDS.first())
        assertTrue(RevenantCaves.losesToAll(plr, null))
        assertFalse(RevenantCaves.losesToAll(plr, InventoryProductionFixtures.bot()))
        lastHitBy(47)
        assertFalse(RevenantCaves.losesToAll(plr, null))
        lastHitBy(Revenants.IDS.first())
        `when`(plr.position).thenReturn(Position(3100, 3650))
        assertFalse(RevenantCaves.losesToAll(plr, null))
    }
}
