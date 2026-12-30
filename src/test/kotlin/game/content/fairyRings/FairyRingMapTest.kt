package game.content.fairyRings

import api.bot.webwalk.TestCache
import api.bot.webwalk.data.WebWalkLoader
import com.google.common.collect.ImmutableList
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.`object`.ObjectType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks the rings against the map of the cache and the rings that the bots know against those of the game.
 *
 * @author cbartram
 */
class FairyRingMapTest {

    /**
     * The objects without name or options with which the 377 map marks the places of rings.
     */
    private val markers = setOf(12128, 14067, 14097, 14115, 14130)

    @Test
    fun everyRingStandsOnAFreeWalkableTile() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val decoded = ImmutableList.builder<GameObjectDefinition>()
        ObjectDefinitionDecoder().decode(cache, decoded)
        val definitions = decoded.build()
        val table = cache.mapIndexTable
        val rings = definitions.filter { it.name == "Fairy ring" && "Configure" in it.actions }.map { it.id() }.toSet()
        val placed = table.objectSet.filter { it.type == ObjectType.DEFAULT }.groupBy { it.position }
        cache.close()

        assertTrue(rings.isNotEmpty())
        for (site in FairyRingSite.entries) {
            val tile = table.getTile(site.ring)
            assertTrue(tile.underlay != 0 || tile.overlay != 0, "$site has no floor")
            assertFalse(tile.isBlocked, "$site is on a blocked floor")
            val others = placed[site.ring].orEmpty().map { it.objectId }.filterNot { it in rings || it in markers }
            assertEquals(emptyList<Int>(), others, "$site is taken")
        }
        val mapRings = table.objectSet.filter { it.objectId in rings }.map { it.position }
        assertTrue(mapRings.all { FairyRingSite.at(it) != null }, "a ring of the map has no code: $mapRings")
    }

    @Test
    fun theBotsKnowTheRingsThatLeadSomewhere() {
        val graph = WebWalkLoader.fromSources(mapOf(WebWalkLoader.FAIRY_RINGS to
            Files.readString(Path.of("data/game/bots/webwalk/fairy_rings.json"))))
        // The Abyssal Area has nothing but its ring, and bots carry the staff that leads back out.
        val expected = FairyRingSite.entries.filter { (!it.ringOnly || it == FairyRingSite.ALR) && it.quest == null }
        assertEquals(expected.map { it.code }.toSet(), graph.fairyRings.map { it.code }.toSet())
        for (ring in graph.fairyRings) {
            // A ring cannot be walked onto, so a bot clicks it from a tile beside it.
            val site = FairyRingSite.of(ring.code)!!
            assertEquals(1, Math.abs(ring.position.x - site.ring.x) + Math.abs(ring.position.y - site.ring.y), ring.code)
        }
    }
}
