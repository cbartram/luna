package game.combat

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.revenants.Revenants
import game.combat.spells.CrumbleUndead
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.damage.CombatDamageType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks what the salve amulet adds to an attack, and that revenants are undead.
 *
 * @author cbartram
 */
class SalveAmuletTest {

    companion object {

        private const val SKELETON = 90
        private const val GOBLIN = 100

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initializeCombat()
    }

    private fun npc(id: Int): Npc = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }

    private fun boost(victim: Int, type: CombatDamageType = CombatDamageType.MELEE, amulet: Int? = SalveAmulet.ID): Int {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.equipment[Equipment.AMULET]).thenReturn(amulet?.let { Item(it) })
        return SalveAmulet.boost(60, plr, npc(victim), type)
    }

    @Test
    fun itAddsASixthAgainstTheUndead() {
        assertEquals(70, boost(SKELETON))
        for (revenant in Revenants.IDS) assertEquals(70, boost(revenant), "$revenant")
    }

    @Test
    fun itAddsNothingElsewhere() {
        assertEquals(60, boost(GOBLIN))
        assertEquals(60, boost(SKELETON, CombatDamageType.RANGED))
        assertEquals(60, boost(SKELETON, CombatDamageType.MAGIC))
        assertEquals(60, boost(SKELETON, amulet = null))
        assertEquals(60, SalveAmulet.boost(60, npc(SKELETON), npc(SKELETON), CombatDamageType.MELEE))
    }

    @Test
    fun crumbleUndeadWorksOnRevenants() {
        assertEquals(11, Revenants.IDS.size)
        assertTrue(Revenants.IDS.all { CrumbleUndead.eligibleTarget(npc(it)) })
        assertFalse(CrumbleUndead.eligibleTarget(npc(GOBLIN)))
    }
}
