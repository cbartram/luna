package game.skill.mining

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import engine.spawn.NewerMap
import game.content.dwarfMulticannon.DwarfMulticannon
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Checks the rocks of the Mining Guild, with its rooms behind the southern doors, by the names under which [Ore] finds
 * imported rocks.
 *
 * @author cbartram
 */
class MiningGuildRocksTest {

    private val rocks by lazy {
        TestCache.require377()
        NewerMap(setOf(46 to 151, 47 to 151, 47 to 152)).placedObjects
            .filter { SubZone.MINING_GUILD.area.contains(it.position) || it.position.y < 9728 }
            .map { it to it.def() }
    }

    @Test
    fun theGuildHasTheRocksOfTheNewerMap() {
        val minable = rocks.filter { (_, def) -> "Mine" in def.actions }
        assertEquals(mapOf("Coal rocks" to 55, "Mithril rocks" to 15, "Iron rocks" to 12,
                           "Adamantite rocks" to 10, "Runite rocks" to 2),
                     minable.groupingBy { (_, def) -> def.name }.eachCount())
        assertEquals(emptyList<Any>(),
                     minable.map { it.first.position }.filterNot { SubZone.MINING_GUILD.area.contains(it) })
    }

    @Test
    fun amethystOnlyStandsThere() {
        val amethyst = rocks.filter { (_, def) -> def.name == "Amethyst crystals" }
        assertEquals(62, amethyst.size)
        assertEquals(emptyList<Any>(), amethyst.filter { (_, def) -> "Mine" in def.actions })
    }

    @Test
    fun noCannonStandsInTheSouthernRooms() {
        val refusal = "The dwarves won't be happy if you set up a cannon here."
        assertEquals(refusal, DwarfMulticannon.checkSetUp(Position(3030, 9715)))
        assertEquals(refusal, DwarfMulticannon.checkSetUp(Position(3001, 9705)))
    }
}
