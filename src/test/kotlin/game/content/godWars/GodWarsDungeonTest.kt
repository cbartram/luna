package game.content.godWars

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.combat.npcHooks.godWars.GodWarsArmies.God
import game.content.dwarfMulticannon.DwarfMulticannon
import game.content.godWars.GodWarsDungeon.Rock
import game.skill.agility.AgilityAction
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.contains
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what the gates of the God Wars Dungeon ask for, and the kill counts of its armies.
 *
 * @author cbartram
 */
class GodWarsDungeonTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()

        private const val ROPE = 954
        private const val HAMMER = 2347
        private val INSIDE = Position(2880, 5310, 2)
        private val OUTSIDE = Position(2916, 3745)
        private val SOLDIERS = mapOf(God.SARADOMIN to 2213, God.ZAMORAK to 3133, God.BANDOS to 2245, God.ARMADYL to 3169)
    }

    private lateinit var plr: Bot

    @BeforeEach
    fun prepare() {
        plr = InventoryProductionFixtures.bot()
        `when`(plr.position).thenReturn(INSIDE)
        for (skill in listOf(plr.agility, plr.strength, plr.ranged, plr.hitpoints)) {
            `when`(skill.level).thenReturn(99)
            `when`(skill.staticLevel).thenReturn(99)
        }
    }

    private fun soldier(god: God, at: Position = INSIDE): Npc = mock(Npc::class.java).also {
        `when`(it.id).thenReturn(ImportedNpcs.npc(SOLDIERS.getValue(god)))
        `when`(it.position).thenReturn(at)
    }

    private fun assertPasses(passes: Boolean) =
        verify(plr, if (passes) org.mockito.Mockito.times(1) else never()).submitAction(any(AgilityAction::class.java))

    @Test
    fun everyArmyHasACountOfItsOwn() {
        God.values().forEachIndexed { index, god -> repeat(index + 1) { GodWarsDungeon.record(plr, soldier(god)) } }
        God.values().forEachIndexed { index, god -> assertEquals(index + 1, GodWarsDungeon.kills(plr, god), "$god") }
        assertEquals("Armadyl: 4\\nBandos: 3\\nSaradomin: 1\\nZamorak: 2", GodWarsOverlay.lines(plr))
    }

    @Test
    fun onlySoldiersInsideTheDungeonCount() {
        GodWarsDungeon.record(plr, soldier(God.BANDOS, Position(3030, 10130)))
        val rat = mock(Npc::class.java)
        `when`(rat.id).thenReturn(47)
        `when`(rat.position).thenReturn(INSIDE)
        GodWarsDungeon.record(plr, rat)
        assertTrue(God.values().all { GodWarsDungeon.kills(plr, it) == 0 })
    }

    @Test
    fun countsStopAtTheMost() {
        repeat(GodWarsDungeon.MOST_KILLS + 5) { GodWarsDungeon.record(plr, soldier(God.ZAMORAK)) }
        assertEquals(GodWarsDungeon.MOST_KILLS, GodWarsDungeon.kills(plr, God.ZAMORAK))
    }

    @Test
    fun aGeneralsDoorNamesTheCount() {
        repeat(3) { GodWarsDungeon.record(plr, soldier(God.ARMADYL)) }
        GodWarsDungeon.generalsDoor(plr, God.ARMADYL)
        verify(plr).sendMessage(contains("asks for ${GodWarsDungeon.KILLS_NEEDED} Armadyl kills, and you have 3"))
        assertEquals(God.values().toSet(), GodWarsDungeon.GENERALS_DOORS.values.toSet())
    }

    @Test
    fun theHoleTakesOneRopeForGood() {
        assertFalse(GodWarsDungeon.canClimbIn(plr))
        GodWarsDungeon.climbIn(plr)
        assertPasses(false)

        InventoryProductionFixtures.inventory(plr, Item(ROPE))
        GodWarsDungeon.climbIn(plr)
        assertEquals(0, plr.inventory.computeAmountForId(ROPE))
        assertTrue(GodWarsDungeon.canClimbIn(plr))
        assertPasses(true)
    }

    @Test
    fun aRockAsksForAgilityAndARope() {
        InventoryProductionFixtures.inventory(plr, Item(ROPE))
        `when`(plr.agility.level).thenReturn(69)
        GodWarsDungeon.climbRock(plr, Rock.UPPER)
        assertEquals(1, plr.inventory.computeAmountForId(ROPE))
        assertPasses(false)

        `when`(plr.agility.level).thenReturn(70)
        GodWarsDungeon.climbRock(plr, Rock.UPPER)
        assertEquals(0, plr.inventory.computeAmountForId(ROPE))
        assertPasses(true)
    }

    @Test
    fun theIceAsksForHitpoints() {
        `when`(plr.hitpoints.staticLevel).thenReturn(69)
        GodWarsDungeon.crossIce(plr)
        assertPasses(false)
        `when`(plr.hitpoints.staticLevel).thenReturn(70)
        GodWarsDungeon.crossIce(plr)
        assertPasses(true)
    }

    @Test
    fun theChasmAsksForRanged() {
        `when`(plr.ranged.level).thenReturn(69)
        GodWarsDungeon.grapple(plr)
        assertPasses(false)
        `when`(plr.ranged.level).thenReturn(70)
        GodWarsDungeon.grapple(plr)
        assertPasses(true)
    }

    @Test
    fun theDoorOfBandosAsksForAHammerOnlyOnTheWayIn() {
        `when`(plr.position).thenReturn(Position(2851, 5333, 2))
        GodWarsDungeon.bandosDoor(plr)
        assertPasses(false)
        `when`(plr.position).thenReturn(Position(2850, 5333, 2))
        GodWarsDungeon.bandosDoor(plr)
        assertPasses(true)
    }

    @Test
    fun theDoorOfBandosAsksForStrength() {
        InventoryProductionFixtures.inventory(plr, Item(HAMMER))
        `when`(plr.position).thenReturn(Position(2851, 5333, 2))
        `when`(plr.strength.level).thenReturn(69)
        GodWarsDungeon.bandosDoor(plr)
        assertPasses(false)
        `when`(plr.strength.level).thenReturn(70)
        GodWarsDungeon.bandosDoor(plr)
        assertPasses(true)
    }

    @Test
    fun noCannonStandsInTheDungeon() {
        for (floor in 0..3) assertNotNull(DwarfMulticannon.checkSetUp(Position(INSIDE.x, INSIDE.y, floor)), "floor $floor")
        assertFalse(OUTSIDE in GodWarsDungeon.AREA)
    }
}
