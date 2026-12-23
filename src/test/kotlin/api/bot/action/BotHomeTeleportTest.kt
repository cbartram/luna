package api.bot.action

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.controllers.WildernessLocatableController.wildernessLevel
import game.skill.magic.teleportSpells.HomeTeleport
import game.skill.magic.teleportSpells.HomeTeleportRitual.Companion.CAST_TICKS
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.action.Action
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.function.Predicate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks that a bot gets clear of danger and then sits out the long cast of Home Teleport, and what becomes of the cast when
 * something comes in between.
 *
 * @author cbartram
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BotHomeTeleportTest {

    companion object {
        private val START = Position(3100, 3500)

        /**
         * Runs a scheduled task as the world does on a tick.
         */
        private val RUN_TASK = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }

        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val tasks = ArrayList<Task>()
    private var teleports = 0
    private lateinit var bot: Bot

    @BeforeEach
    fun bot() {
        bot = InventoryProductionFixtures.bot()
        doAnswer { tasks.add(it.getArgument(0)); null }.`when`(world).schedule(any(Task::class.java))
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.position).thenReturn(START)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(true)
        `when`(bot.scriptStack.current()).thenReturn(null)
        val output = bot.output
        doAnswer { HomeTeleport.cast(bot); true }.`when`(output).clickButton(HomeTeleport.BUTTON)
        doAnswer {
            val action = it.getArgument<Action<*>>(0)
            if (action is TeleportAction) {
                teleports++
                action.onTeleport()
                `when`(bot.position).thenReturn(HomeTeleport.DESTINATION)
            } else {
                bot.actions.submit(action)
            }
        }.`when`(bot).submitAction(any())
    }

    @AfterEach
    fun reset() {
        doNothing().`when`(world).schedule(any(Task::class.java))
        hunted(null)
    }

    private fun TestScope.cast() = async(start = CoroutineStart.UNDISPATCHED) { BotHomeTeleport.cast(bot) }

    private fun TestScope.ticks(amount: Int) = repeat(amount) {
        tasks.toList().forEach { RUN_TASK.invoke(it) }
        bot.actions.process()
        advanceTimeBy(600)
        runCurrent()
    }

    @Test
    fun aBotWaitsForTheWholeCast() = runTest {
        val cast = cast()
        ticks(CAST_TICKS)
        assertFalse(cast.isCompleted)
        ticks(5)
        assertTrue(cast.await())
        assertEquals(1, teleports)
    }

    @Test
    fun anAttackedBotGivesUpForAWhile() = runTest {
        val cast = cast()
        ticks(10)
        `when`(bot.combat.inCombat()).thenReturn(true)
        ticks(3)
        assertFalse(cast.await())
        `when`(bot.combat.inCombat()).thenReturn(false)
        assertFalse(BotHomeTeleport.available(bot))
        assertEquals(0, teleports)
    }

    @Test
    fun aBotIsNotTakenAwayAfterItsScriptWasStopped() = runTest {
        val cast = cast()
        ticks(10)
        assertTrue(HomeTeleport.isCasting(bot))
        cast.cancelAndJoin()
        assertFalse(HomeTeleport.isCasting(bot))
        ticks(CAST_TICKS)
        assertEquals(0, teleports)
        assertFalse(BotHomeTeleport.available(bot))
    }

    /**
     * Has a player hunt the bot from now on, or nobody.
     */
    private fun hunted(by: Player?) {
        `when`(world.locator.findViewablePlayers(any(), any<Predicate<Player>>())).thenReturn(setOfNotNull(by))
    }

    @Test
    fun aBotThatFleesFromTheWildernessKeepsRunningWhileItIsHunted() {
        `when`(bot.actionHandler.combat.isFleeingWilderness).thenReturn(true)
        hunted(mock(Player::class.java))
        assertFalse(BotHomeTeleport.available(bot))
        hunted(null)
        assertTrue(BotHomeTeleport.available(bot))
    }

    @Test
    fun aBotInAFightCastsOnceItIsClear() = runTest {
        val hunter = mock(Player::class.java)
        val combat = bot.actionHandler.combat
        val reflex = bot.reflex
        hunted(hunter)
        `when`(bot.combat.inCombat()).thenReturn(true)
        `when`(bot.walking.isEmpty).thenReturn(true)
        `when`(combat.runFrom(hunter)).thenReturn(START.translate(18, 0))
        val cast = cast()
        ticks(5)
        verify(combat, atLeastOnce()).runFrom(hunter)
        // The bot would turn round and fight otherwise.
        verify(reflex, atLeastOnce()).isDisableCombatReflex = true
        verify(reflex, never()).isDisableCombatReflex = false
        hunted(null)
        ticks(5)
        assertFalse(HomeTeleport.isCasting(bot))
        `when`(bot.combat.inCombat()).thenReturn(false)
        ticks(3)
        assertTrue(HomeTeleport.isCasting(bot))
        verify(reflex).isDisableCombatReflex = false
        ticks(CAST_TICKS + 5)
        assertTrue(cast.await())
    }

    @Test
    fun aBotTooDeepInTheWildernessDoesNotEvenTry() = runTest {
        hunted(mock(Player::class.java))
        bot.wildernessLevel = TeleportAction.MAX_WILDERNESS_LEVEL + 1
        assertFalse(BotHomeTeleport.cast(bot))
        assertEquals(0L, currentTime)
    }

    @Test
    fun aBotThatIsStillHuntedAfterHalfAMinuteGivesUp() = runTest {
        val output = bot.output
        val reflex = bot.reflex
        hunted(mock(Player::class.java))
        assertFalse(BotHomeTeleport.cast(bot))
        assertEquals(30_000L, currentTime)
        verify(reflex).isDisableCombatReflex = false
        verify(output, never()).clickButton(HomeTeleport.BUTTON)
        assertFalse(BotHomeTeleport.available(bot))
    }

    @Test
    fun aBotThatCannotGetClearDoesNotCast() = runTest {
        val output = bot.output
        val combat = bot.actionHandler.combat
        val hunter = mock(Player::class.java)
        hunted(hunter)
        `when`(bot.walking.isEmpty).thenReturn(true)
        `when`(combat.runFrom(hunter)).thenReturn(null)
        assertFalse(BotHomeTeleport.cast(bot))
        verify(output, never()).clickButton(HomeTeleport.BUTTON)
        assertFalse(BotHomeTeleport.available(bot))
    }
}
