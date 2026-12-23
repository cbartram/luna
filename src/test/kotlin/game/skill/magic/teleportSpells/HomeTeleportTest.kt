package game.skill.magic.teleportSpells

import api.bot.script.InventoryProductionFixtures
import engine.ButtonScripts
import engine.ButtonScripts.click
import game.item.greegree.GreegreeController
import game.skill.magic.teleportSpells.HomeTeleportRitual.Companion.CAST_TICKS
import io.luna.game.action.Action
import io.luna.game.action.ActionType
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.model.Position
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.contains
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what Home Teleport asks for, where it leads, how long the cast takes and what ends it, and how long a player waits
 * for the next one.
 *
 * @author cbartram
 */
class HomeTeleportTest {

    companion object {
        private val CIRCLE = Position(3100, 3530)

        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val buttons = ButtonScripts.load("game.skill.magic.teleportSpells.HandleTeleportClick", HomeTeleport.BUTTON)
    private val submitted = ArrayList<Action<*>>()
    private lateinit var bot: Bot

    /**
     * A bot whose actions run as in the game, a tick for each [ticks].
     */
    @BeforeEach
    fun bot() {
        bot = InventoryProductionFixtures.bot()
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.position).thenReturn(CIRCLE)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(true)
        `when`(bot.scriptStack.current()).thenReturn(null)
        doAnswer {
            val action = it.getArgument<Action<*>>(0)
            submitted += action
            bot.actions.submit(action)
        }.`when`(bot).submitAction(any())
    }

    private fun click() = buttons.click(bot, HomeTeleport.BUTTON)

    private fun ticks(amount: Int) = repeat(amount) { bot.actions.process() }

    /**
     * The teleport at the end of a whole cast.
     */
    private fun cast(): TeleportAction {
        click()
        ticks(CAST_TICKS)
        return submitted.last() as TeleportAction
    }

    /**
     * Checks that the cast is over without a teleport, and that it can be tried again.
     */
    private fun assertInterrupted() {
        assertFalse(HomeTeleport.isCasting(bot))
        ticks(CAST_TICKS)
        assertTrue(submitted.none { it is TeleportAction }, "$submitted")
        assertEquals(0L, HomeTeleport.cooldown(bot))
        verify(bot).sendMessage(contains("interrupted"))
        verify(bot).animation(Animation.CANCEL)
        verify(bot).graphic(Graphic.NULL)
    }

    @Test
    fun theSpellIsFreeForEveryLevelAndLeadsToLumbridge() {
        val spell = cast()
        assertEquals(0, spell.level)
        assertEquals(0.0, spell.xp)
        assertTrue(spell.requirements.isEmpty())
        assertTrue(spell.destination.isWithinDistance(Position(3222, 3219), 2), "lands at ${spell.destination}")
        assertEquals(TeleportAction.MAX_WILDERNESS_LEVEL, spell.maxWildernessLevel)
    }

    @Test
    fun theAncientSpellbookHasItToo() {
        `when`(bot.spellbook).thenReturn(Spellbook.ANCIENT)
        assertTrue(cast().destination.isWithinDistance(HomeTeleport.DESTINATION, 2))
    }

    @Test
    fun theTeleportComesOnlyAfterTheWholeCast() {
        click()
        ticks(CAST_TICKS - 1)
        assertTrue(HomeTeleport.isCasting(bot))
        assertTrue(submitted.single() is HomeTeleportRitual)
        verify(bot, never()).lock()
        ticks(1)
        assertFalse(HomeTeleport.isCasting(bot))
        val spell = submitted.last() as TeleportAction
        verify(bot).lock()
        verify(bot, never()).move(any())
        ticks(1)
        verify(bot).move(spell.destination)
        assertTrue(spell.isFinished)
        verify(bot, never()).sendMessage(contains("interrupted"))
    }

    @Test
    fun theCasterDrawsSitsDownReadsAndLeaves() {
        cast()
        val shown = ArgumentCaptor.forClass(Animation::class.java)
        verify(bot, times(5)).animation(shown.capture())
        assertEquals(listOf(4847, 4850, 4853, 4855, 4857).map(ImportedNpcs::animation), shown.allValues.map { it.id })
        val graphics = ArgumentCaptor.forClass(Graphic::class.java)
        verify(bot, times(4)).graphic(graphics.capture())
        assertEquals(listOf(800, 802, 803, 804).map(ImportedNpcs::graphic), graphics.allValues.map { it.id })
    }

    @Test
    fun theWaitStartsOnlyOnceTheTeleportDoes() {
        click()
        ticks(CAST_TICKS - 1)
        assertEquals(0L, HomeTeleport.cooldown(bot))
        ticks(1)
        assertTrue(HomeTeleport.cooldown(bot) in HomeTeleport.COOLDOWN - 5_000..HomeTeleport.COOLDOWN)

        val before = submitted.size
        HomeTeleport.cast(bot)
        assertEquals(before, submitted.size)
        verify(bot).sendMessage(contains("You can teleport home again in"))
    }

    @Test
    fun itCannotBeCastInAFight() {
        `when`(bot.combat.inCombat()).thenReturn(true)
        click()
        assertTrue(submitted.isEmpty())
        verify(bot).sendMessage(contains("during combat"))
    }

    @Test
    fun anAttackEndsTheCastUpToItsLastTick() {
        click()
        ticks(CAST_TICKS - 1)
        `when`(bot.combat.inCombat()).thenReturn(true)
        ticks(1)
        `when`(bot.combat.inCombat()).thenReturn(false)
        assertInterrupted()
    }

    @Test
    fun movingEndsTheCast() {
        click()
        ticks(5)
        `when`(bot.position).thenReturn(CIRCLE.translate(1, 0))
        ticks(1)
        assertInterrupted()
    }

    @Test
    fun whatEndsOtherWorkEndsTheCast() {
        click()
        ticks(5)
        bot.actions.interruptWeak()
        assertInterrupted()
    }

    @Test
    fun aFasterTeleportTakesOverFromTheCast() {
        click()
        ticks(5)
        bot.actions.submit(object : Action<Bot>(bot, ActionType.STRONG) {
            override fun run() = true
        })
        ticks(1)
        assertInterrupted()
    }

    @Test
    fun theCasterStopsWhatTheyWereDoing() {
        click()
        verify(bot.overlays).closeWindows()
        verify(bot.walking).clear()
    }

    @Test
    fun aTeleportThatIsRefusedAtTheEndDoesNotUseUpTheSpell() {
        click()
        ticks(CAST_TICKS - 1)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(false)
        ticks(1)
        assertTrue(submitted.last() is TeleportAction)
        assertFalse(HomeTeleport.isCasting(bot))
        assertEquals(0L, HomeTeleport.cooldown(bot))
        verify(bot, never()).lock()
        verify(bot).animation(Animation.CANCEL)
    }

    @Test
    fun anotherClickDoesNotStartTheCastAgain() {
        click()
        ticks(5)
        HomeTeleport.cast(bot)
        assertEquals(1, submitted.size)
        assertTrue(HomeTeleport.isCasting(bot))
    }

    @Test
    fun aPlaceThatForbidsTeleportsRefusesItAtOnce() {
        `when`(bot.controllers.checkTeleport(any())).thenReturn(false)
        click()
        assertTrue(submitted.isEmpty())
    }

    @Test
    fun aPlayerWithoutAWaitIsToldNothing() {
        assertFalse(HomeTeleport.mustWait(bot))
        verify(bot, never()).sendMessage(contains("again"))
    }

    @Test
    fun aMonkeyCannotCastIt() {
        assertFalse(GreegreeController(bot).event(ButtonClickEvent(bot, HomeTeleport.BUTTON)))
    }
}
