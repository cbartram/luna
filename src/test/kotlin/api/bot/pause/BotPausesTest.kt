package api.bot.pause

import api.bot.action.BotInteractionActionHandler
import api.bot.script.ZonedBotScript
import engine.bot.coordinator.skill.ScriptFixtures
import io.luna.Luna
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.BotPauseSettings
import io.luna.game.model.mob.bot.brain.BotAttention
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.model.`object`.GameObject
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.util.concurrent.CompletableFuture
import kotlin.random.Random

/**
 * Tests for [BotPauses].
 *
 * @author cbartram
 */
class BotPausesTest {

    companion object {

        @BeforeAll
        @JvmStatic
        fun setUp() = ScriptFixtures.initialize()

        /**
         * The id of a normal tree.
         */
        private const val TREE = 1276
    }

    private fun calmBot(): Bot {
        val bot = mock(Bot::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.health).thenReturn(50)
        `when`(bot.skill(io.luna.game.model.mob.Skill.HITPOINTS).staticLevel).thenReturn(60)
        `when`(bot.combat.target).thenReturn(null)
        `when`(bot.controllers.primary).thenReturn(PlayerController(bot))
        `when`(bot.dynamicMap).thenReturn(null)
        `when`(bot.localHumans.iterator()).thenReturn(mutableListOf<Player>().iterator())
        `when`(bot.position).thenReturn(Position(3200, 3200))
        return bot
    }

    @Test
    fun `clumsy bots pause more often than dextrous ones`() {
        assertEquals(1.5, BotPauses.rate(0.0))
        assertEquals(0.5, BotPauses.rate(1.0))
        val dextrous = BotPauses.ticksUntilBreak(30, 1.0, Random(1))
        val clumsy = BotPauses.ticksUntilBreak(30, 0.0, Random(1))
        assertTrue(dextrous > clumsy)
    }

    @Test
    fun `breaks stay within their bounds and are short on average`() {
        val random = Random(7)
        val lengths = List(10_000) { BotPauses.breakSeconds(0.15, random) }
        assertTrue(lengths.all { it in 5..30 || it in 60..180 })
        assertTrue(lengths.average() in 25.0..45.0, "average=${lengths.average()}")
        val waits = List(1_000) { BotPauses.ticksUntilBreak(30, 0.5, random) }
        assertTrue(waits.all { it in 1500..4500 })
    }

    @Test
    fun `a bot that nothing needs may pause`() {
        assertTrue(BotPauses.mayPause(calmBot()))
    }

    @Test
    fun `no pause in a fight, hurt, under special rules or while a player waits`() {
        val fighting = calmBot()
        `when`(fighting.combat.inCombat()).thenReturn(true)
        val hurt = calmBot()
        `when`(hurt.health).thenReturn(29)
        val elsewhere = calmBot()
        `when`(elsewhere.controllers.primary).thenReturn(object : PlayerController(elsewhere) {})
        val followed = calmBot()
        val player = mock(Player::class.java)
        `when`(player.interactingWith).thenReturn(followed)
        `when`(followed.localHumans.iterator()).thenAnswer { mutableListOf(player).iterator() }
        val spokenTo = calmBot()
        `when`(spokenTo.attention.isWaiting(BotAttention.Notice.QUESTION)).thenReturn(true)
        val window = calmBot()
        `when`(window.overlays.hasWindow()).thenReturn(true)
        val person = calmBot()
        `when`(person.isBot).thenReturn(false)

        for (bot in listOf(fighting, hurt, elsewhere, followed, spokenTo, window, person)) {
            assertFalse(BotPauses.mayPause(bot))
        }
    }

    @Test
    fun `only trees and rocks are clicked wrong, and only with the switch on`() = runTest {
        val bot = calmBot()
        val interactions = mock(BotInteractionActionHandler::class.java)
        val always = BotPauseSettings(true, 30, 0.15, 1.0)
        val tree = mock(GameObject::class.java)
        `when`(tree.id).thenReturn(TREE)
        val booth = mock(GameObject::class.java)
        `when`(booth.id).thenReturn(2213)

        assertFalse(BotPauses.misclick(bot, interactions, 1, booth, always, Random(1)))
        assertFalse(BotPauses.misclick(bot, interactions, 2, tree, always, Random(1)))
        assertFalse(BotPauses.misclick(bot, interactions, 1, tree, BotPauseSettings(false, 30, 0.15, 1.0),
            Random(1)))
        verifyNoInteractions(interactions)
    }

    @Test
    fun `a misclick at a tree comes before the real click`() = runTest {
        val bot = calmBot()
        `when`(bot.personality.dexterity).thenReturn(0.0)
        `when`(bot.scriptStack.current()).thenReturn(mock(ZonedBotScript::class.java))
        `when`(bot.navigator.navigate(org.mockito.ArgumentMatchers.any(Position::class.java) ?: Position(0, 0),
            org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(CompletableFuture.completedFuture(null))
        val tree = mock(GameObject::class.java)
        `when`(tree.id).thenReturn(TREE)
        `when`(tree.position).thenReturn(Position(3202, 3200))

        assertTrue(BotPauses.misclick(bot, mock(BotInteractionActionHandler::class.java), 1, tree,
            BotPauseSettings(true, 30, 0.15, 1.0), Random(1)))
    }

    @Test
    fun `the shipped settings switch pauses on`() {
        val pauses = Luna.settings().bots().pauses()
        assertTrue(pauses.enabled())
        assertEquals(30, pauses.breakEveryMinutes())
        assertEquals(0.02, pauses.misclickChance())
    }
}
