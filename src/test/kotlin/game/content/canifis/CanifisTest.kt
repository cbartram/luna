package game.content.canifis

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import api.bot.zone.Zone
import engine.combat.drops.StaticNpcDropTable
import engine.spawn.NewerMap
import game.combat.npcHooks.Werewolves
import game.obj.crossings.ImportedObjects
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.util.GsonUtils
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the town of the newer map: that what scripts name by tile still stands there, and that its named citizens are
 * the werewolves that the 377 citizens were.
 *
 * @author cbartram
 */
class CanifisTest {

    private val citizens = (2613..2632).map { ImportedNpcs.npc(it) }

    @Test
    fun scriptedObjectsStandOnTheirTiles() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val placed = cache.mapIndexTable.objectSet.filter { it.position.x / 64 == 54 && it.position.y / 64 == 54 }
            .map { it.objectId to it.position }.toSet()
        cache.close()

        assertTrue(5055 to Position(3495, 3464) in placed, "the trapdoor of the inn")
        // The houses stand on bridged tiles, so their objects are stored one level up.
        for (crate in listOf(Position(3509, 3497, 1), Position(3498, 3507, 1))) {
            assertTrue(ImportedObjects.number(24344) to crate in placed, "the crate of a clue at $crate")
        }
    }

    @Test
    fun peopleCanStandWhereScriptsPutThem() {
        TestCache.require377()
        val map = NewerMap(setOf(54 to 54))
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        val tiles = listOf(
            Position(3495, 3465), // The way out of the basement of the inn
            Position(3500, 3476, 1), Position(3501, 3477), // The stairs of the inn
            SubZone.CANIFIS_MAIN.inside, SubZone.CANIFIS_MARKETPLACE.inside, Zone.CANIFIS.anchor
        )
        assertEquals(emptyList<Position>(), tiles.filter { map.flags(it.x, it.y, it.z) and solid != 0 })
    }

    @Test
    fun everyNamedCitizenIsAWerewolfWithTheDropsOfOne() {
        assertEquals((1030..1035).toSet(), Werewolves.FORMS.values.toSet())
        assertTrue(Werewolves.FORMS.keys.containsAll(citizens))
        val drops = GsonUtils.readAsType(Path.of("data/game/def/npcs/drops/w1_102_canifis.jsonc"),
                                         Array<StaticNpcDropTable>::class.java)
        assertEquals(citizens.toSet(), drops.flatMap { it.ids }.toSet())
    }
}
