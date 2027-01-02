package game.combat

import api.bot.script.InventoryProductionFixtures
import game.combat.specialAttacks.VoidwakerSpecialAttack
import game.content.feroxEnclave.VoidwakerAssembly
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatStance
import io.luna.game.model.mob.combat.CombatStyle
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.game.model.mob.combat.damage.CombatDamageType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyDouble
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

/**
 * Checks the special attack and the assembly of the Voidwaker.
 *
 * @author cbartram
 */
class VoidwakerTest {

    private companion object {
        const val COINS = 995

        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var player: Bot
    private lateinit var victim: Npc

    @BeforeEach
    fun setUp() {
        player = InventoryProductionFixtures.bot()
        // A level 99 player with a Strength bonus of 80 and the aggressive style has a maximum hit of 25.
        val equipment = mock(Equipment::class.java)
        `when`(equipment.getBonus(EquipmentBonus.STRENGTH)).thenReturn(80)
        `when`(player.equipment).thenReturn(equipment)
        `when`(player.skills.getSkill(Skill.STRENGTH).level).thenReturn(99)
        `when`(player.combat.stance).thenReturn(CombatStance.AGGRESSIVE)
        `when`(player.combat.styleDef).thenReturn(CombatStyleDefinition.ALL.getValue(CombatStyle.SCIMITAR_SLASH))
        victim = mock(Npc::class.java, RETURNS_DEEP_STUBS)
    }

    @Test
    fun `the special attack takes half of the energy once`() {
        assertEquals(SpecialAttackType.VOIDWAKER, SpecialAttackType.IDS[VoidwakerAssembly.VOIDWAKER])
        assertEquals(50, VoidwakerSpecialAttack.ENERGY_COST)
        val bar = player.combat.specialBar
        val attack = VoidwakerSpecialAttack(player, victim)

        assertNull(attack.onAttack(attack.calculateDamage(victim)))
        verify(bar, never()).drain(anyInt(), anyBoolean())

        `when`(bar.checkEnergy(50)).thenReturn(true)
        assertNotNull(attack.onAttack(attack.calculateDamage(victim)))
        verify(bar).drain(50, true)
    }

    @Test
    fun `the special attack always hits with magic between half and one and a half maximum hits`() {
        val attack = VoidwakerSpecialAttack(player, victim)
        val hits = List(3_000) { attack.calculateDamage(victim) }

        assertTrue(hits.all { it.isAccurate })
        assertTrue(hits.all { it.type == CombatDamageType.MAGIC })
        assertEquals(12, hits.minOf { it.rawAmount })
        assertEquals(37, hits.maxOf { it.rawAmount })
    }

    @Test
    fun `the special attack gives Magic experience and no melee experience`() {
        val attack = VoidwakerSpecialAttack(player, victim)
        val hit = attack.calculateDamage(victim)
        attack.awardDamageExperience(hit)

        verify(player.skill(Skill.MAGIC)).addExperience(hit.rawAmount * 2.0)
        for (skill in listOf(Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE)) {
            verify(player.skill(skill), never()).addExperience(anyDouble())
        }
    }

    @Test
    fun `the three pieces and the fee make the sword`() {
        VoidwakerAssembly.PIECES.forEach { player.inventory.add(Item(it)) }
        player.inventory.add(Item(COINS, VoidwakerAssembly.FEE + 1))

        assertTrue(VoidwakerAssembly.assemble(player))
        assertTrue(player.inventory.contains(VoidwakerAssembly.VOIDWAKER))
        assertTrue(VoidwakerAssembly.PIECES.none { player.inventory.contains(it) })
        assertEquals(1, player.inventory.computeAmountForId(COINS))
    }

    @Test
    fun `nothing is taken when a piece is missing`() {
        player.inventory.add(Item(VoidwakerAssembly.BLADE))
        player.inventory.add(Item(VoidwakerAssembly.HILT))
        player.inventory.add(Item(COINS, VoidwakerAssembly.FEE))

        assertFalse(VoidwakerAssembly.assemble(player))
        assertTrue(player.inventory.contains(VoidwakerAssembly.BLADE))
        assertTrue(player.inventory.contains(VoidwakerAssembly.HILT))
        assertEquals(VoidwakerAssembly.FEE, player.inventory.computeAmountForId(COINS))
        assertFalse(player.inventory.contains(VoidwakerAssembly.VOIDWAKER))
    }

    @Test
    fun `nothing is taken when the coins are short`() {
        VoidwakerAssembly.PIECES.forEach { player.inventory.add(Item(it)) }
        player.inventory.add(Item(COINS, VoidwakerAssembly.FEE - 1))

        assertFalse(VoidwakerAssembly.assemble(player))
        assertTrue(VoidwakerAssembly.PIECES.all { player.inventory.contains(it) })
        assertEquals(VoidwakerAssembly.FEE - 1, player.inventory.computeAmountForId(COINS))
        assertFalse(player.inventory.contains(VoidwakerAssembly.VOIDWAKER))
    }
}
