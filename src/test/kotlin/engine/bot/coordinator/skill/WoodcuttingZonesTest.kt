package engine.bot.coordinator.skill

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import game.skill.woodcutting.cutTree.Tree
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.util.EnumSet

/**
 * Checks which hardwoods a bot is sent to: the grove for its fee, or those of the imported areas for nothing.
 *
 * @author cbartram
 */
class WoodcuttingZonesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()

        private val GROVE = SubZone.TAI_BWO_WANNAI_HARDWOOD_GROVE
    }

    private fun bot(level: Int, coins: Int): Bot = InventoryProductionFixtures.bot().also {
        doReturn(EnumSet.noneOf(SubZone::class.java)).`when`(it).subZones
        `when`(it.position).thenReturn(Position(3222, 3218))
        `when`(it.combatLevel).thenReturn(level)
        if (coins > 0) InventoryProductionFixtures.bank(it, Item(995, coins))
    }

    @Test
    fun weakBotsOnlyHaveTheGrove() {
        assertEquals(emptyList<SubZone>(), WoodcuttingScriptFactory.openZones(bot(3, 1_000), Tree.TEAK) { false })
        assertEquals(listOf(GROVE), WoodcuttingScriptFactory.openZones(bot(3, 1_000), Tree.TEAK) { true })
    }

    @Test
    fun theDesertNeedsThePriceOfAPass() {
        assertEquals(listOf(SubZone.PRIFDDINAS_TEAKS), WoodcuttingScriptFactory.openZones(bot(60, 0), Tree.TEAK) { false })
        assertEquals(setOf(SubZone.PRIFDDINAS_TEAKS, SubZone.NECROPOLIS_TEAKS, SubZone.DESERT_COAST_TEAKS),
                     WoodcuttingScriptFactory.openZones(bot(60, 1_000), Tree.TEAK) { false }.toSet())
    }

    @Test
    fun theGroveIsNeverMixedWithFreeWoods() {
        val chosen = (1..200).map { WoodcuttingScriptFactory.openZones(bot(60, 1_000), Tree.MAHOGANY) { true } }.toSet()
        assertEquals(2, chosen.size)
        assertTrue(listOf(GROVE) in chosen)
        assertTrue(chosen.all { it == listOf(GROVE) || GROVE !in it })
    }
}
