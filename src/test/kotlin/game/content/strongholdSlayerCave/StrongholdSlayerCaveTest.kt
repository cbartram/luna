package game.content.strongholdSlayerCave

import api.bot.script.InventoryProductionFixtures
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrance
import game.skill.agility.shortcut.AgilityShortcut
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the ways into, out of and through the Stronghold Slayer Cave, and its task only rule.
 *
 * @author cbartram
 */
class StrongholdSlayerCaveTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun caveAndTunnelLeadThereAndBack() {
        val entrance = Entrance.forObject(ImportedObjects.number(26709), Position(2428, 3423))!!
        val south = Entrance.forObject(ImportedObjects.number(27257), Position(2430, 9824))!!
        val north = Entrance.forObject(ImportedObjects.number(27258), Position(2430, 9825))!!
        assertEquals(Entrance.STRONGHOLD_SLAYER_CAVE_IN, entrance)
        assertEquals(Entrance.STRONGHOLD_SLAYER_CAVE_OUT_SOUTH, south)
        assertEquals(Entrance.STRONGHOLD_SLAYER_CAVE_OUT_NORTH, north)
        assertEquals(Position(2429, 9824), entrance.landing.from(Position(2430, 3424)))
        assertEquals(Position(2430, 3424), south.landing.from(Position(2429, 9824)))
        assertEquals(Position(2430, 3424), north.landing.from(Position(2429, 9825)))
    }

    @Test
    fun theShortcutNeedsItsLevelOnlyFromTheWest() {
        val tunnel = AgilityShortcut.STRONGHOLD_SLAYER_TUNNEL
        assertEquals(72, tunnel.requiredLevel(Position(2429, 9806)))
        assertEquals(0, tunnel.requiredLevel(Position(2435, 9806)))
    }

    @Test
    fun everyMonsterOfTheCaveIsTaskOnly() {
        val place = TaskOnlyAreas.PLACES.first { it.guardian == "Nieve" }
        val monsters = listOf(49, 1582, 1606, 1618) + (2517..2519).map { ImportedNpcs.npc(it) }
        monsters.forEach { assertTrue(place.holds(it, Position(2440, 9790)), "npc $it") }
        assertTrue(SlayerTaskType.ANKOU.npcs.all { it in place.npcs })
    }
}
