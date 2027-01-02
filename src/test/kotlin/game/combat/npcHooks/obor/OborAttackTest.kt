package game.combat.npcHooks.obor

import api.bot.script.InventoryProductionFixtures
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.obor.OborAttack.Kind
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Random

/**
 * Checks which attacks Obor chooses, how hard they hit through which prayer, and where his rocks fall.
 *
 * @author cbartram
 */
class OborAttackTest {

    private companion object {

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val obor = mock(Npc::class.java, RETURNS_DEEP_STUBS)

    private fun player(prayer: CombatPrayer? = null): Player = mock(Player::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.asPlr()).thenReturn(it)
        if (prayer != null) `when`(it.combat.prayers.isActive(prayer)).thenReturn(true)
    }

    private fun share(beside: Boolean, blocksMelee: Boolean): Double {
        val random = Random(7)
        return (1..30_000).count { OborAttack.choose(beside, blocksMelee, random) == Kind.STAMP } / 30_000.0
    }

    private fun range(roll: () -> CombatDamage): IntRange = List(4000) { roll().rawAmount }.let { it.min()..it.max() }

    @Test
    fun `he only swings his club at somebody beside him`() {
        assertEquals(1.0, share(beside = false, blocksMelee = false))
        assertEquals(1.0, share(beside = false, blocksMelee = true))
        assertEquals(1.0 / 3, share(beside = true, blocksMelee = false), 0.01)
        assertEquals(0.5, share(beside = true, blocksMelee = true), 0.01)
    }

    @Test
    fun `his club deals up to 22, and nothing through Protect from Melee`() {
        assertEquals(0..22, range { OborAttack.swing(obor, player(), 1.0) })
        assertEquals(0..22, range { OborAttack.swing(obor, player(CombatPrayer.PROTECT_FROM_MISSILES), 1.0) })
        assertEquals(0..0, range { OborAttack.swing(obor, player(CombatPrayer.PROTECT_FROM_MELEE), 1.0) })
    }

    @Test
    fun `his rocks deal up to 26, and half of that through Protect from Missiles`() {
        assertEquals(0..26, range { OborAttack.rocks(obor, player(), 1.0) })
        assertEquals(0..26, range { OborAttack.rocks(obor, player(CombatPrayer.PROTECT_FROM_MELEE), 1.0) })
        assertEquals(0..13, range { OborAttack.rocks(obor, player(CombatPrayer.PROTECT_FROM_MISSILES), 1.0) })
    }

    @Test
    fun `the rocks fall from his feet to his target`() {
        val feet = Position(3092, 9799)
        assertEquals((3094..3098).map { Position(it, 9799) }, OborAttack.line(feet, 2, Position(3098, 9799)))
        assertEquals((1..3).map { Position(3093 + it, 9800 + it) }, OborAttack.line(feet, 2, Position(3096, 9803)))
        val slanted = OborAttack.line(feet, 2, Position(3086, 9802))
        assertEquals(6, slanted.size)
        assertEquals(Position(3086, 9802), slanted.last())
        assertTrue(slanted.zipWithNext().all { (a, b) -> a.isWithinDistance(b, 1) })
        assertTrue(OborAttack.line(feet, 2, Position(3093, 9800)).isEmpty())
        assertEquals(listOf(2, 2, 3, 4), listOf(1, 4, 5, 10).map(OborAttack::hitTicks))
    }
}
