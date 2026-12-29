package engine.bot.dashboard

import api.bot.webwalk.visualize.WebWalkSprites
import api.bot.webwalk.visualize.WebWalkTerrain
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableMap
import io.luna.game.cache.map.MapIndex
import io.luna.game.cache.map.MapIndexTable
import io.luna.game.cache.map.MapObject
import io.luna.game.cache.map.MapObjectSet
import io.luna.game.cache.map.MapTile
import io.luna.game.cache.map.MapTileGrid
import io.luna.game.cache.map.MapTileGridSet
import io.luna.game.model.Position
import io.luna.game.model.Region
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType
import java.awt.image.BufferedImage
import java.util.OptionalInt

/**
 * The map data of a world with a few painted tiles, for tests that draw it without the cache.
 *
 * @param painted The tiles with a floor. Everything else in their regions is empty.
 * @param walls The tiles with a wall along their west side.
 * @param flags The flags of the tiles that have any.
 * @param floor The id of the floor on the painted tiles.
 * @param trees The tiles with a [TREE] on them.
 * @param floors The ids of the floors on the tiles that have another one than [floor].
 * @param ground The ids of the underlays on the tiles that have one.
 * @param objects Other objects in the world.
 * @author cbartram
 */
class SmallWorld @JvmOverloads constructor(painted: Set<Position>, walls: Set<Position> = emptySet(),
                                           flags: Map<Position, Int> = emptyMap(), floor: Int = 1,
                                           trees: Set<Position> = emptySet(),
                                           floors: Map<Position, Int> = emptyMap(),
                                           ground: Map<Position, Int> = emptyMap(),
                                           objects: List<MapObject> = emptyList()) {

    companion object {

        /**
         * The colour of every floor, as it is in the cache. The map shows it a little darker.
         */
        const val COLOUR = 0x40c080

        /**
         * The id of the object that is a tree, which only has a definition once [defineTree] was called.
         */
        const val TREE = 14972

        /**
         * The id of an object without a name that has a symbol, which only has a definition once [defineRock] was called.
         */
        const val ROCK = 14971

        /**
         * The symbols of the client, which are all the same red square of a tile here.
         */
        val SYMBOLS = List(8) {
            val side = 4 + WebWalkSprites.MARGIN * 2
            val image = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
            for (place in 0 until 16) {
                image.setRGB(WebWalkSprites.MARGIN + place % 4, WebWalkSprites.MARGIN + place / 4, RED)
            }
            WebWalkSprites.Symbol(image)
        }

        const val RED = 0xffff0000.toInt()

        /**
         * Gives [TREE] a definition of a tree that covers one tile and has no symbol.
         */
        fun defineTree() = define(TREE, "Tropical tree", -1)

        /**
         * Gives [ROCK] a definition with the last of the [SYMBOLS].
         */
        fun defineRock() = define(ROCK, "null", SYMBOLS.lastIndex)

        private fun define(id: Int, name: String, symbol: Int) {
            if (GameObjectDefinition.ALL.get(id).isPresent) {
                return
            }
            GameObjectDefinition.ALL.storeDefinition(
                GameObjectDefinition(id, name, "fixture", 1, 1, 0, true, false, false, OptionalInt.empty(),
                                     ImmutableList.of(), false, null, symbol))
        }

        val FLOORS = listOf(WebWalkTerrain.Floor(COLOUR, -1, 0, 0, 1, 0))
    }

    val table: MapIndexTable

    init {
        val indices = ImmutableMap.builder<Region, MapIndex>()
        val grids = ImmutableMap.builder<MapIndex, MapTileGrid>()
        for (region in painted.map { it.region }.distinct()) {
            val corner = region.absPosition
            val tiles = Array(4) { plane ->
                Array(64) { x ->
                    Array(64) { y ->
                        val position = Position(corner.x + x, corner.y + y, plane)
                        val overlay = floors[position] ?: if (position in painted) floor else 0
                        MapTile(x, y, plane, 0, overlay, 0, 0, flags[position] ?: 0, ground[position] ?: 0)
                    }
                }
            }
            val index = MapIndex(region, 0, 0, false)
            indices.put(region, index)
            grids.put(index, MapTileGrid(region, tiles))
        }
        val placed = objects + walls.map { MapObject(1, it, ObjectType.STRAIGHT_WALL, ObjectDirection.WEST) } +
                trees.map { MapObject(TREE, it, ObjectType.DEFAULT, ObjectDirection.WEST) }
        table = MapIndexTable(indices.build(), MapObjectSet(ImmutableList.copyOf(placed)), MapTileGridSet(grids.build()))
    }
}
