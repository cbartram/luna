package game.combat.npcHooks.abyssalDemon

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.abyssalDemon.TeleportAnchoring.teleportAnchored
import io.luna.game.model.Position
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.combat.damage.CombatDamage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.OptionalInt
import java.util.Random

/**
 * Tests that the Teleport anchoring scroll stops the teleport attack of abyssal demons, and nothing else.
 *
 * @author cbartram
 */
class TeleportAnchoringTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initialize()
    }

    /** Rolls the teleport of the player, which is a miss of one in six and then a hit of one in three. */
    private val pull = object : Random() {
        override fun nextInt(bound: Int) = if (bound == 6) 1 else 0
    }

    private val player = mock(Player::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.attributes()).thenReturn(AttributeMap())
        `when`(it.isAlive).thenReturn(true)
        `when`(it.position).thenReturn(Position(3420, 3560, 2))
        val inventory = Inventory(it)
        `when`(it.inventory).thenReturn(inventory)
    }

    private val demon = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.isAlive).thenReturn(true)
        `when`(it.position).thenReturn(Position(3426, 3560, 2))
        `when`(it.combat.target).thenReturn(player)
        `when`(it.world.collisionManager.traversable(any(), any(), any(), anyInt(), anyBoolean())).thenReturn(true)
    }

    private fun hit() {
        val damage = mock(CombatDamage::class.java, RETURNS_DEEP_STUBS)
        `when`(damage.victim).thenReturn(demon)
        `when`(damage.attacker).thenReturn(player)
        `when`(damage.amount).thenReturn(OptionalInt.of(5))
        `when`(damage.rawAmount).thenReturn(5)
        AbyssalDemons.afterHit(demon, damage, pull)
    }

    @Test
    fun `a demon teleports a player who has not read the scroll`() {
        hit()
        verify(player).move(any())
    }

    @Test
    fun `a demon cannot teleport a player who has read it`() {
        player.teleportAnchored = true
        repeat(20) { hit() }
        verify(player, never()).move(any())
    }

    @Test
    fun `reading uses up one scroll and never a second one`() {
        check(player.inventory.add(Item(TeleportAnchoring.SCROLL)))
        check(player.inventory.add(Item(TeleportAnchoring.SCROLL)))
        assertFalse(player.teleportAnchored)
        TeleportAnchoring.read(player, 0)
        assertTrue(player.teleportAnchored)
        TeleportAnchoring.read(player, 1)
        assertEquals(1, player.inventory.computeAmountForId(TeleportAnchoring.SCROLL))
    }
}
