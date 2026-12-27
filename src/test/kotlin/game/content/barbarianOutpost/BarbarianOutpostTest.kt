package game.content.barbarianOutpost

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import engine.spawn.NewerMap
import game.content.dwarfCannon.DwarfCannon
import game.obj.entrances.WaterfallApproach
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.util.parser.AreaFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the outpost and the falls of the newer map: that what scripts name by tile still stands there, that players can
 * stand where scripts put them and that every fishing spot is in the water within reach.
 *
 * @author cbartram
 */
class BarbarianOutpostTest {

    private val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK

    private val spawns = AreaFiles.read(Path.of("data/game/world/npc_spawns.jsonc")).map { it.asJsonObject }
    private val spots = AreaFiles.read(Path.of("data/game/world/npc_spawns/w2_106_barbarian_outpost.jsonc"))
        .map { it.asJsonObject }

    private fun position(spawn: com.google.gson.JsonObject) = spawn.getAsJsonObject("position")
        .let { Position(it["x"].asInt, it["y"].asInt, it["z"].asInt) }

    private fun inside(position: Position) = position.x / 64 == 39 && position.y / 64 in 54..55

    @Test
    fun scriptedObjectsStandOnTheirTiles() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val placed = cache.mapIndexTable.objectSet.filter { inside(it.position) }.map { it.objectId to it.position }
            .toSet()
        cache.close()

        val expected = listOf(
            // The agility course and its entrance
            2282 to Position(2551, 3550), 2294 to Position(2550, 3546), 2284 to Position(2538, 3545),
            2302 to Position(2535, 3547, 1), 3205 to Position(2532, 3545, 1), 1747 to Position(2532, 3545),
            1948 to Position(2536, 3553), 1948 to Position(2539, 3553), 1948 to Position(2542, 3553),
            2287 to Position(2552, 3559),
            // The way into the waterfall
            WaterfallApproach.RAFT to WaterfallApproach.RAFT_OBJECT,
            WaterfallApproach.ROCK to WaterfallApproach.ROCK_OBJECT,
            WaterfallApproach.TREE to WaterfallApproach.TREE_OBJECT,
            WaterfallApproach.BARREL to WaterfallApproach.BARREL_OBJECT, 2010 to Position(2511, 3464))
        assertEquals(emptyList<Pair<Int, Position>>(), expected.filter { it !in placed })

        val railings = DwarfCannon.railings.values.filter(::inside)
        assertEquals(emptyList<Position>(), railings.filter { tile -> placed.none { it.second == tile } })
    }

    @Test
    fun peopleCanStandWhereScriptsPutThem() {
        TestCache.require377()
        val map = NewerMap(setOf(39 to 54, 39 to 55))
        val tiles = listOf(
            // The agility course
            Position(2551, 3554), Position(2551, 3549), Position(2551, 3546), Position(2541, 3546),
            Position(2539, 3546), Position(2537, 3546, 1), Position(2536, 3547, 1), Position(2532, 3547, 1),
            Position(2532, 3546, 1), Position(2532, 3546), Position(2552, 3558), Position(2552, 3561),
            // The way into the waterfall
            WaterfallApproach.RAFT_FROM, WaterfallApproach.ISLAND, WaterfallApproach.ROCK_FROM,
            WaterfallApproach.ROCK_LANDING, WaterfallApproach.TREE_FROM, WaterfallApproach.LEDGE,
            SubZone.BARBARIAN_OUTPOST_AGILITY.inside, SubZone.GNOME_STRONGHOLD_EAST_YEW.inside)
        assertEquals(emptyList<Position>(), tiles.filter { map.flags(it.x, it.y, it.z) and solid != 0 })
        // Fishing spots, which are NPC 331 here, stand in the water.
        assertEquals(emptyList<Position>(), spawns.filter { it.has("id") && it["id"].asInt != 331 }.map(::position)
            .filter(::inside)
            .filter { map.flags(it.x, it.y, it.z) and solid != 0 })
    }

    @Test
    fun everyFishingSpotIsInWaterBesideATileToStandOn() {
        TestCache.require377()
        val map = NewerMap(setOf(39 to 54))
        val sides = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        val wrong = spots.map(::position).filterNot { spot ->
            map.isWater(spot.x, spot.y, spot.z) && sides.any { (dx, dy) ->
                map.flags(spot.x + dx, spot.y + dy, spot.z) and solid == 0
            }
        }
        assertEquals(5, spots.size)
        assertEquals(emptyList<Position>(), wrong)
    }
}
