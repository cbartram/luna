package api.combat.npc

import api.bot.script.InventoryProductionFixtures
import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.CombatSpell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests what a monster may set apart from the common rules of combat: spells that it is weak to, and poison that gets past
 * what protects it.
 *
 * @author cbartram
 */
class NpcCombatExceptionsTest {

    private companion object {

        /** Numbers that no NPC of the game and no other test uses. */
        const val SHIELDED = NpcDefinition.SIZE - 51
        const val ORDINARY = NpcDefinition.SIZE - 52

        @JvmStatic
        @BeforeAll
        fun register() {
            InventoryProductionFixtures.initialize()
            combat(SHIELDED) {
                softenIndirectDamage = { _, _ -> 0 }
                softensPoison = false
                spellWeakness = mapOf(CombatSpell.FIRE_BLAST to 0.5)
            }
            combat(ORDINARY) { softenIndirectDamage = { _, amount -> amount / 2 } }
        }
    }

    private fun npc(id: Int): Npc = mock(Npc::class.java).also {
        `when`(it.id).thenReturn(id)
        `when`(it.health).thenReturn(50)
    }

    @Test
    fun `poison gets past a shield that stops recoil`() {
        assertEquals(0, NpcCombatHandler.capIndirectDamage(npc(SHIELDED), 8))
        assertEquals(8, NpcCombatHandler.capPoisonDamage(npc(SHIELDED), 8))
    }

    @Test
    fun `poison is softened like recoil elsewhere`() {
        assertEquals(4, NpcCombatHandler.capIndirectDamage(npc(ORDINARY), 8))
        assertEquals(4, NpcCombatHandler.capPoisonDamage(npc(ORDINARY), 8))
    }

    @Test
    fun `only the spells of its weakness hurt a monster more`() {
        assertEquals(0.5, NpcCombatHandler.spellWeakness(npc(SHIELDED), CombatSpell.FIRE_BLAST))
        assertEquals(0.0, NpcCombatHandler.spellWeakness(npc(SHIELDED), CombatSpell.WIND_BLAST))
        assertEquals(0.0, NpcCombatHandler.spellWeakness(npc(ORDINARY), CombatSpell.FIRE_BLAST))
        assertEquals(0.0, NpcCombatHandler.spellWeakness(mock(Player::class.java), CombatSpell.FIRE_BLAST))
    }
}
