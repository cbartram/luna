package game.content.poisonWaste

import api.bot.webwalk.TestCache
import com.google.common.collect.ImmutableList
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Poison Waste, as built into the installed cache.
 *
 * @author cbartram
 */
class PoisonWasteTest {

    @Test
    fun theIslandOfTheRingLeadsNowhereOnFoot() {
        TestCache.require377()
        val map = NewerMap(setOf(34 to 47, 34 to 48, 34 to 49))
        val ring = FairyRingSite.DLR.ring
        val arrival = Direction.WNES.map { ring.translate(1, it) }.filter { map.flags(it.x, it.y, it.z) == 0 }
        val seen = HashSet<Position>(arrival)
        val queue = ArrayDeque(arrival)
        while (queue.isNotEmpty() && seen.size < 200) {
            val from = queue.removeFirst()
            for (direction in Direction.WNES) {
                val next = from.translate(1, direction)
                if (map.canStep(from, direction) && seen.add(next)) queue.add(next)
            }
        }
        assertTrue(queue.isEmpty(), "the island is open to the rest of the map")
        // Broken Handz stands by his telescope.
        assertTrue(Position(2221, 3092) in seen)
    }

    @Test
    fun theSewerAndTheSickSpiritTreeCannotBeUsed() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val decoded = ImmutableList.builder<GameObjectDefinition>()
        ObjectDefinitionDecoder().decode(cache, decoded)
        val definitions = decoded.build()
        val placed = cache.mapIndexTable.objectSet
            .filter { it.position.x / 64 in 34..36 && it.position.y / 64 == 48 }
            .map { definitions[it.objectId] }
        cache.close()

        val quest = placed.filter { it.name == "Sewer entrance" || it.name == "Spirit Tree" }
        assertTrue(quest.isNotEmpty())
        assertEquals(emptyList<String>(), quest.flatMap { it.actions }.filterNot { it.isNullOrEmpty() || it == "null" })
    }
}
