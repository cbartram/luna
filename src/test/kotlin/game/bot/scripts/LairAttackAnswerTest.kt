package game.bot.scripts

import api.bot.action.BotCombatActionHandler
import api.bot.action.BotLootActionHandler
import api.bot.boss.BossTarget
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import game.bot.scripts.combat.CombatBotScript
import game.combat.npcHooks.venenatis.Spindel
import game.skill.magic.teleOther.TeleOtherInterface
import io.luna.game.model.Position
import io.luna.game.model.item.GroundItem
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotReflex
import java.util.function.Predicate
import kotlin.time.Duration.Companion.minutes
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what the script of a lair fight answers by itself, and that loot does not keep a bot there once the boss is
 * back.
 *
 * @author cbartram
 */
class LairAttackAnswerTest {

    private companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val den = SubZone.SPINDEL_LAIR

    private fun bot(position: Position = BossTarget.SPINDEL.zone.inside): Bot =
        InventoryProductionFixtures.bot().also {
            `when`(it.position).thenReturn(position)
            `when`(it.world.locator.findNpcs(any(Position::class.java), anyInt(), anyBoolean(), any()))
                .thenReturn(emptySet())
            `when`(it.asPlr()).thenReturn(it)
        }

    private fun npc(id: Int): Npc = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.id).thenReturn(id)
        `when`(it.isAlive).thenReturn(true)
    }

    private fun script(bot: Bot) = NpcCombatScript(bot, 10.minutes, mutableListOf(den))

    @Test
    fun `the script answers its boss and the helpers in the den`() {
        val script = script(bot())
        assertTrue(script.answersAttacker(npc(Spindel.ID)))
        assertTrue(script.answersAttacker(npc(Spindel.SPIDERLING)))
        assertFalse(script.answersAttacker(npc(1)))
        assertFalse(script.answersAttacker(mock(Player::class.java)))
        assertFalse(script(bot(Position(3222, 3218))).answersAttacker(npc(Spindel.ID)))
    }

    @Test
    fun `the combat reflex leaves the boss to the script`() {
        val bot = bot()
        val script = script(bot)
        val boss = npc(Spindel.ID)
        `when`(bot.scriptStack.current()).thenReturn(script)
        `when`(bot.combat.inCombat()).thenReturn(true)
        `when`(bot.actionHandler.combat.opponent()).thenReturn(boss)
        `when`(bot.overlays.getOverlay(TeleOtherInterface::class.java)).thenReturn(null)

        mockStatic(BotCombatActionHandler::class.java).use {
            assertTrue(BotReflex().process(bot))
            verify(bot.scriptStack, never()).pushHead(any())

            val other = npc(1)
            `when`(bot.actionHandler.combat.opponent()).thenReturn(other)
            `when`(bot.combat.target).thenReturn(other)
            `when`(bot.emotions.getCombatResponse(other)).thenReturn(CombatBotScript.InitialState.ATTACK)
            assertFalse(BotReflex().process(bot))
            verify(bot.scriptStack).pushHead(any())
        }
    }

    @Test
    fun `loot keeps a short bot only while the boss is away`() {
        val bot = bot()
        val item = mock(GroundItem::class.java, RETURNS_DEEP_STUBS)
        `when`(item.npcLootRecipient).thenReturn(bot)
        `when`(item.isVisibleTo(bot)).thenReturn(true)
        `when`(bot.world.locator.findViewableItems(any(), any<Predicate<GroundItem>>())).thenReturn(hashSetOf(item))
        `when`(bot.actionHandler.loot.canPickup(item, BotLootActionHandler.Purpose.NPC_COMBAT)).thenReturn(true)
        val script = object : NpcCombatScript(bot, 10.minutes, mutableListOf(den)) {
            override fun isLoot(item: GroundItem) = true
        }
        NpcCombatScript::class.java.getDeclaredField("killedSinceBank").apply { isAccessible = true }
            .setBoolean(script, true)
        val waits = NpcCombatScript::class.java.getDeclaredMethod("waitsForLoot").apply { isAccessible = true }

        assertTrue(waits.invoke(script) as Boolean)
        assertFalse(script.holdsBackLootReflex())

        val boss = npc(Spindel.ID)
        `when`(bot.world.locator.findNpcs(any(Position::class.java), anyInt(), anyBoolean(), any()))
            .thenReturn(hashSetOf(boss))
        assertFalse(waits.invoke(script) as Boolean)
        assertTrue(script.holdsBackLootReflex())
    }
}
