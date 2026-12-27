package game.item.teleport

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.skill.magic.teleportSpells.TeleportAction
import game.skill.magic.teleportSpells.TeleportSpell
import io.luna.Luna
import io.luna.game.action.Action
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Answers
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.argThat
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what breaking a teleport tablet and making one take, give and refuse.
 *
 * @author cbartram
 */
class TeleportTabletTest {

    companion object {
        private const val SOFT_CLAY = MakeTeleportTabletAction.SOFT_CLAY
        private const val AIR = 556
        private const val FIRE = 554
        private const val LAW = 563

        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val submitted = ArrayList<Action<*>>()
    private lateinit var bot: Bot

    @BeforeEach
    fun bot() {
        bot = InventoryProductionFixtures.bot()
        `when`(bot.isAlive).thenReturn(true)
        // Beta mode, which the settings file may have on, spares everyone but bots the runes and levels.
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.position).thenReturn(Position(3100, 3200))
        `when`(bot.controllers.checkTeleport(any())).thenReturn(true)
        `when`(bot.magic.level).thenReturn(1)
        // A bot with a script gathers for profit, which would stop the making of tablets.
        `when`(bot.scriptStack.current()).thenReturn(null)
        doAnswer {
            val action = it.getArgument<Action<*>>(0)
            submitted += action
            bot.actions.submit(action)
        }.`when`(bot).submitAction(any())
    }

    private fun ticks(amount: Int) = repeat(amount) { bot.actions.process() }

    private fun amount(id: Int) = bot.inventory.computeAmountForId(id)

    private fun breakTablet(tablet: TeleportTablet, index: Int = 0) =
        TeleportTabletBreak.breakTablet(bot, index, tablet)

    @Test
    fun everyTabletUsesOneAndLandsWhereItsSpellLeadsAfterThreeTicks() {
        for (tablet in TeleportTablet.entries) {
            bot()
            bot.inventory[0] = Item(tablet.id, 3)
            breakTablet(tablet)
            assertEquals(2, amount(tablet.id), "$tablet")
            ticks(3)
            verify(bot, never()).move(any())
            ticks(1)
            val landing = ArgumentCaptor.forClass(Position::class.java)
            verify(bot).move(landing.capture())
            assertTrue(landing.value.isWithinDistance(tablet.spell.destination, TeleportSpell.LANDING_RADIUS),
                       "$tablet lands at ${landing.value}")
            assertEquals(2, amount(tablet.id), "$tablet")
        }
    }

    @Test
    fun theBreakAndTheSinkingPlayInTurn() {
        bot.inventory[0] = Item(TeleportTablet.VARROCK.id)
        breakTablet(TeleportTablet.VARROCK)
        ticks(1)
        verify(bot).animation(argThat { it != null && it.id == ImportedNpcs.animation(4069) })
        ticks(1)
        verify(bot).animation(argThat { it != null && it.id == ImportedNpcs.animation(4071) })
        verify(bot).graphic(argThat { it != null && it.id == ImportedNpcs.graphic(678) })
    }

    @Test
    fun theLastTabletLeavesTheSlotEmpty() {
        bot.inventory[4] = Item(TeleportTablet.FALADOR.id)
        breakTablet(TeleportTablet.FALADOR, 4)
        assertEquals(0, amount(TeleportTablet.FALADOR.id))
    }

    @Test
    fun aTeleblockOrTheAreaKeepsTheTablet() {
        bot.inventory[0] = Item(TeleportTablet.VARROCK.id)
        `when`(bot.status.isTeleBlocked()).thenReturn(true)
        breakTablet(TeleportTablet.VARROCK)
        `when`(bot.status.isTeleBlocked()).thenReturn(false)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(false)
        breakTablet(TeleportTablet.VARROCK)
        ticks(5)
        assertEquals(1, amount(TeleportTablet.VARROCK.id))
        verify(bot, never()).move(any())
        verify(bot, never()).lock()
    }

    @Test
    fun aTabletReachesAsDeepIntoTheWildernessAsItsSpell() {
        bot.inventory[0] = Item(TeleportTablet.VARROCK.id)
        breakTablet(TeleportTablet.VARROCK)
        assertEquals(TeleportAction.MAX_WILDERNESS_LEVEL, (submitted.single() as TeleportAction).maxWildernessLevel)
    }

    @Test
    fun aSlotThatNoLongerHoldsTheTabletDoesNothing() {
        bot.inventory[1] = Item(TeleportTablet.VARROCK.id)
        breakTablet(TeleportTablet.VARROCK, 0)
        ticks(5)
        assertEquals(1, amount(TeleportTablet.VARROCK.id))
        verify(bot, never()).move(any())
    }

    @Test
    fun ardougneAsksForPlagueCityOnlyWhenQuestsAreGated() {
        bot.inventory[0] = Item(TeleportTablet.ARDOUGNE.id)
        mockStatic(Luna::class.java, Answers.RETURNS_DEEP_STUBS).use { luna ->
            luna.`when`<Boolean> { Luna.settings().quests().gated() }.thenReturn(true)
            breakTablet(TeleportTablet.ARDOUGNE)
        }
        assertEquals(1, amount(TeleportTablet.ARDOUGNE.id))
        assertTrue(submitted.isEmpty())
    }

    private fun make(amount: Int) {
        bot.actions.submit(MakeTeleportTabletAction(bot, TeleportTablet.VARROCK, amount))
        ticks(amount * MakeTeleportTabletAction.TICKS + 1)
    }

    @Test
    fun aTabletTakesTheRunesAndSoftClayAndGivesTheSpellsExperience() {
        `when`(bot.magic.level).thenReturn(25)
        bot.inventory.add(Item(AIR, 7))
        bot.inventory.add(Item(FIRE, 5))
        bot.inventory.add(Item(LAW, 5))
        bot.inventory.add(Item(SOFT_CLAY))
        bot.inventory.add(Item(SOFT_CLAY))
        bot.inventory.add(Item(SOFT_CLAY))
        make(5)
        // Air runes run out after two tablets.
        assertEquals(2, amount(TeleportTablet.VARROCK.id))
        assertEquals(1, amount(AIR))
        assertEquals(3, amount(FIRE))
        assertEquals(3, amount(LAW))
        assertEquals(1, amount(SOFT_CLAY))
        verify(bot.magic, org.mockito.Mockito.times(2)).addExperience(35.0)
    }

    @Test
    fun aTabletNeedsTheSpellsMagicLevel() {
        `when`(bot.magic.level).thenReturn(24)
        bot.inventory.add(Item(AIR, 3))
        bot.inventory.add(Item(FIRE, 1))
        bot.inventory.add(Item(LAW, 1))
        bot.inventory.add(Item(SOFT_CLAY))
        make(1)
        assertEquals(0, amount(TeleportTablet.VARROCK.id))
        assertEquals(1, amount(SOFT_CLAY))
        assertEquals(1, amount(LAW))
    }

    @Test
    fun noSoftClayTakesNoRunes() {
        `when`(bot.magic.level).thenReturn(99)
        bot.inventory.add(Item(AIR, 3))
        bot.inventory.add(Item(FIRE, 1))
        bot.inventory.add(Item(LAW, 1))
        make(1)
        assertFalse(bot.inventory.contains(TeleportTablet.VARROCK.id))
        assertEquals(1, amount(LAW))
    }
}
