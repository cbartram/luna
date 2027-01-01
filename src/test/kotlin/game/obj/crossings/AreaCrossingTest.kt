package game.obj.crossings

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.generate.AreaPassageSpec
import api.bot.webwalk.plan.BotConditions
import api.predef.agility
import api.predef.ext.*
import game.npc.spawn.shantayPass.ShantayPass
import engine.controllers.ResourceArea
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks which way a click leads through the crossings of the imported areas, and what they ask for.
 *
 * @author cbartram
 */
class AreaCrossingTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun clicksLeadFromTheNearerEndToTheOther() {
        val gates = AreaCrossing.PRIFDDINAS_GATES
        assertEquals(Position(2239, 3269) to Position(2239, 3272), gates.nearest(Position(2239, 3267)))
        assertEquals(Position(2239, 3272) to Position(2239, 3269), gates.nearest(Position(2239, 3273)))
        assertNull(gates.nearest(Position(2239, 3269, 1)))
        assertNull(gates.nearest(Position(2239, 3300)))
    }

    @Test
    fun theGatesOfPrifddinasLeadInAndOutOnEverySide() {
        val gates = AreaCrossing.PRIFDDINAS_GATES
        val sides = mapOf("south" to (Position(2240, 3268) to Position(2240, 3273)),
            "north" to (Position(2240, 3387) to Position(2240, 3382)),
            "west" to (Position(2180, 3328) to Position(2185, 3328)),
            "east" to (Position(2299, 3328) to Position(2294, 3328)))
        for ((side, ends) in sides) {
            val (outside, inside) = ends
            val (from, to) = requireNotNull(gates.nearest(outside)) { side }
            assertEquals(1, from.computeLongestDistance(outside), side)
            assertEquals(1, to.computeLongestDistance(inside), side)
            assertEquals(to to from, gates.nearest(inside), side)
        }
    }

    @Test
    fun endsOfEveryLaneAreWithinReachOfTheirObjects() {
        for (crossing in AreaCrossing.values()) {
            for (lane in crossing.lanes) {
                assertEquals(lane.outside to lane.inside, crossing.nearest(lane.outside), "$crossing")
                assertEquals(lane.inside to lane.outside, crossing.nearest(lane.inside), "$crossing")
            }
        }
    }

    @Test
    fun shantayPassIsUsedUpOnTheWayIntoTheDesertOnly() {
        val player = InventoryProductionFixtures.bot()
        val rule = AreaCrossing.UNKAH_PASSES.rule
        assertFalse(rule.admit(player, true))
        assertTrue(rule.admit(player, false))
        player.inventory.add(Item(ShantayPass.PASS))
        assertTrue(rule.admit(player, false))
        assertTrue(player.inventory.contains(ShantayPass.PASS))
        assertTrue(rule.admit(player, true))
        assertFalse(player.inventory.contains(ShantayPass.PASS))
        player.inventory.add(Item(995, 9))
        assertFalse(rule.admit(player, true), "the guard sells passes, not the gate")
        assertEquals(9, player.inventory.computeAmountForId(995))
    }

    @Test
    fun askingWhetherSomebodyMayCrossTakesNoToll() {
        val player = InventoryProductionFixtures.bot()
        val rule = AreaCrossing.UNKAH_PASSES.rule
        assertFalse(rule.allows(player, true))
        assertTrue(rule.allows(player, false))
        player.inventory.add(Item(995, CrossingRule.PASS_PRICE))
        assertFalse(rule.allows(player, true), "the guard sells passes, not the gate")
        player.inventory.add(Item(ShantayPass.PASS))
        assertTrue(rule.allows(player, true))
        assertTrue(rule.allows(player, true))
        assertTrue(player.inventory.contains(ShantayPass.PASS))
    }

    @Test
    fun theWarriorsGuildAsksForAttackAndStrengthOnTheWayIn() {
        val player = InventoryProductionFixtures.bot()
        val rule = AreaCrossing.WARRIORS_GUILD_DOORS.rule
        fun allows(attack: Int, strength: Int): Boolean {
            `when`(player.skill(Skill.ATTACK).staticLevel).thenReturn(attack)
            `when`(player.skill(Skill.STRENGTH).staticLevel).thenReturn(strength)
            return rule.allows(player, true)
        }
        assertFalse(allows(65, 64))
        assertTrue(allows(65, 65))
        assertFalse(allows(98, 1))
        assertTrue(allows(99, 1))
        assertTrue(allows(1, 99))
        assertTrue(rule.allows(player, false))
    }

    @Test
    fun theCyclopsRoomsAreOpenToEverybodyInTheGuild() {
        val player = InventoryProductionFixtures.bot()
        for (crossing in listOf(AreaCrossing.WARRIORS_GUILD_CYCLOPES, AreaCrossing.WARRIORS_GUILD_BASEMENT)) {
            assertTrue(crossing.rule.admit(player, true))
            assertTrue(crossing.rule.admit(player, false))
        }
        val topFloor = AreaCrossing.WARRIORS_GUILD_CYCLOPES
        assertEquals(Position(2846, 3541, 2) to Position(2847, 3541, 2), topFloor.nearest(Position(2845, 3541, 2)))
        // The doors of the magical animators have the same numbers.
        assertNull(topFloor.nearest(Position(2854, 3545)))
    }

    @Test
    fun levelsAreOnlyAskedForOnTheWayIn() {
        val player = InventoryProductionFixtures.bot()
        `when`(player.agility.level).thenReturn(9)
        val rule = AreaCrossing.CORSAIR_COVE_ROCKS.rule
        assertFalse(rule.allows(player, true))
        assertTrue(rule.allows(player, false))
        `when`(player.agility.level).thenReturn(10)
        assertTrue(rule.allows(player, true))
    }

    @Test
    fun shortcutsAskForTheirLevelBothWays() {
        val player = InventoryProductionFixtures.bot()
        `when`(player.agility.level).thenReturn(77)
        val rule = AreaCrossing.IORWERTH_WEST_GAP.rule
        assertFalse(rule.allows(player, true))
        assertFalse(rule.allows(player, false))
        `when`(player.agility.level).thenReturn(78)
        assertTrue(rule.allows(player, true))
        assertTrue(rule.allows(player, false))
    }

    @Test
    fun theGodWarsBoulderAsksForStrengthOnTheWayInOnly() {
        val player = InventoryProductionFixtures.bot()
        val rule = AreaCrossing.GOD_WARS_BOULDER.rule
        `when`(player.skill(Skill.STRENGTH).level).thenReturn(59)
        assertFalse(rule.allows(player, true))
        assertTrue(rule.allows(player, false))
        `when`(player.skill(Skill.STRENGTH).level).thenReturn(60)
        assertTrue(rule.allows(player, true))
    }

    @Test
    fun everyRuleOfACrossingIsAFlagThatBotsKnow() {
        for (passage in AreaPassageSpec.ALL) {
            assertTrue(BotConditions.flags.containsAll(passage.requirements.flags), "${passage.requirements.flags}")
        }
        val toll = AreaPassageSpec.ALL.filter { it.requirements.coins > 0 }
        // The guards of Unkah sell passes, and the gate of the Resource Area takes a fee.
        val gate = ResourceArea.OUTSIDE to ResourceArea.INSIDE
        assertEquals(AreaCrossing.UNKAH_PASSES.lanes.map { it.outside to it.inside }.toSet() + gate,
                     toll.map { it.from to it.to }.toSet())
    }
}
