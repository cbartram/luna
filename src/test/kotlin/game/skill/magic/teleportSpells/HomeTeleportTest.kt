package game.skill.magic.teleportSpells

import api.bot.script.InventoryProductionFixtures
import engine.ButtonScripts
import engine.ButtonScripts.click
import game.item.greegree.GreegreeController
import io.luna.game.action.Action
import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.model.Position
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.contains
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what Home Teleport asks for, where it leads, and how long a player waits for the next one.
 *
 * @author cbartram
 */
class HomeTeleportTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val buttons = ButtonScripts.load("game.skill.magic.teleportSpells.HandleTeleportClick", HomeTeleport.BUTTON)
    private lateinit var bot: Bot

    @BeforeEach
    fun bot() {
        bot = InventoryProductionFixtures.bot()
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
    }

    /**
     * The teleport that a click on the spell submits.
     */
    private fun click(): TeleportAction {
        buttons.click(bot, HomeTeleport.BUTTON)
        val action = ArgumentCaptor.forClass(Action::class.java)
        verify(bot).submitAction(action.capture())
        return action.value as TeleportAction
    }

    @Test
    fun theSpellIsFreeForEveryLevelAndLeadsToLumbridge() {
        val spell = click()
        assertEquals(0, spell.level)
        assertEquals(0.0, spell.xp)
        assertTrue(spell.requirements.isEmpty())
        assertTrue(spell.destination.isWithinDistance(Position(3222, 3219), 2), "lands at ${spell.destination}")
        assertEquals(TeleportAction.MAX_WILDERNESS_LEVEL, spell.maxWildernessLevel)
        assertEquals(TeleportStyle.REGULAR, spell.style)
    }

    @Test
    fun theAncientSpellbookHasItToo() {
        `when`(bot.spellbook).thenReturn(Spellbook.ANCIENT)
        assertEquals(TeleportStyle.ANCIENT, click().style)
    }

    @Test
    fun theWaitStartsOnlyOnceTheTeleportDoes() {
        val spell = click()
        assertEquals(0L, HomeTeleport.cooldown(bot))
        spell.onTeleport()
        assertTrue(HomeTeleport.cooldown(bot) in HomeTeleport.COOLDOWN - 5_000..HomeTeleport.COOLDOWN)

        HomeTeleport.cast(bot)
        verify(bot, times(1)).submitAction(any())
        verify(bot).sendMessage(contains("You can teleport home again in"))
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
