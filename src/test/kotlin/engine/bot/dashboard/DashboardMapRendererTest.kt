package engine.bot.dashboard

import api.bot.webwalk.visualize.WebWalkSprites
import api.bot.webwalk.visualize.WebWalkTerrain
import com.google.gson.Gson
import io.luna.game.cache.map.MapObject
import io.luna.game.model.Position
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * Tests the images of the dashboard's map and the listing that says where tiles are on them.
 *
 * @author cbartram
 */
class DashboardMapRendererTest {

    private companion object {

        const val EMPTY = 0

        val COURTYARD = Position(3222, 3218, 0)
    }

    @TempDir
    lateinit var folder: Path

    private fun write(world: SmallWorld) =
        DashboardMapRenderer.write(world.table, SmallWorld.FLOORS, folder, SmallWorld.SYMBOLS)

    /**
     * Draws a world and reads one of its tiles on the ground floor, which has to be of one colour.
     */
    private fun colourOn(world: SmallWorld, floors: List<WebWalkTerrain.Floor>, tile: Position = COURTYARD): Int =
        DashboardMapRenderer.write(world.table, floors, folder).images.first { it.plane == 0 }
            .tile(tile.x, tile.y).distinct().single()

    private fun files() = Files.list(folder).use { files -> files.map { it.fileName.toString() }.sorted().toList() }

    private fun DashboardMapImage.bounds() = listOf(minX, minY, maxX, maxY)

    /**
     * Reads the pixels of a tile the way [DashboardMapImage] says a page should find them.
     */
    private fun DashboardMapImage.tile(x: Int, y: Int): List<Int> {
        val image: BufferedImage = ImageIO.read(folder.resolve(file).toFile())
        val left = (x - minX) * scale
        val top = (maxY - y) * scale
        return image.getRGB(left, top, scale, scale, null, 0, scale).toList()
    }

    @Test
    fun `a tile is where the listing says`() {
        val image = write(SmallWorld(setOf(COURTYARD))).images.single()

        val colours = image.tile(COURTYARD.x, COURTYARD.y).distinct()
        assertEquals(1, colours.size)
        assertEquals(0xff, colours[0] ushr 24)
        assertTrue(colours[0] and 0xffffff != 0)
        for ((x, y) in listOf(3221 to 3218, 3223 to 3218, 3222 to 3217, 3222 to 3219)) {
            assertEquals(listOf(EMPTY), image.tile(x, y).distinct(), "$x, $y")
        }
    }

    @Test
    fun `an invisible floor is only drawn if it has a colour for maps`() {
        val world = SmallWorld(setOf(COURTYARD))
        fun imagesWith(mapRgb: Int): List<DashboardMapImage> {
            val floor = WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0, mapRgb)
            return DashboardMapRenderer.write(world.table, listOf(floor), folder).images
        }

        val colour = imagesWith(0x646464).single().tile(COURTYARD.x, COURTYARD.y).distinct().single()
        assertEquals(0xff555555.toInt(), colour)
        assertTrue(imagesWith(-1).isEmpty())
        assertTrue(imagesWith(0xff00ff).isEmpty())
    }

    @Test
    fun `a floor that shows from below is drawn on the plane under it`() {
        val above = Position(COURTYARD.x, COURTYARD.y, 1)
        fun groundWith(flags: Map<Position, Int>) =
            write(SmallWorld(setOf(above), flags = flags)).images.firstOrNull { it.plane == 0 }

        val colour = groundWith(mapOf(above to 0x8))!!.tile(COURTYARD.x, COURTYARD.y).distinct().single()
        assertTrue(colour and 0xffffff != 0)
        assertEquals(null, groundWith(emptyMap()))
    }

    @Test
    fun `a wall that shows from below is drawn on the plane under it`() {
        val above = Position(COURTYARD.x, COURTYARD.y, 1)
        val world = SmallWorld(setOf(COURTYARD), walls = setOf(above), flags = mapOf(above to 0x8))
        val ground = write(world).images.first { it.plane == 0 }

        val tile = ground.tile(COURTYARD.x, COURTYARD.y)
        assertNotEquals(tile.last(), tile.first())
    }

    @Test
    fun `the crown of a tree is not drawn`() {
        SmallWorld.defineTree()
        val above = Position(COURTYARD.x, COURTYARD.y, 1)
        val shown = mapOf(above to 0x8)
        fun groundWith(painted: Set<Position>, trees: Set<Position>) =
            write(SmallWorld(painted, flags = shown, trees = trees)).images.first { it.plane == 0 }
                .tile(COURTYARD.x, COURTYARD.y)

        val bare = groundWith(setOf(COURTYARD), emptySet())
        assertEquals(bare, groundWith(setOf(COURTYARD), setOf(above)))
        assertNotEquals(bare, groundWith(setOf(COURTYARD), setOf(COURTYARD)))
        // A tree on a floor that shows from below is not a crown.
        assertNotEquals(bare, groundWith(setOf(COURTYARD, above), setOf(above)))
    }

    @Test
    fun `a tree on a floor that is not painted is not drawn`() {
        SmallWorld.defineTree()
        val above = Position(COURTYARD.x, COURTYARD.y, 1)
        fun groundWith(upper: WebWalkTerrain.Floor, trees: Set<Position>): List<Int> {
            val world = SmallWorld(setOf(COURTYARD), flags = mapOf(above to 0x8), trees = trees, floors = mapOf(above to 2))
            return DashboardMapRenderer.write(world.table, SmallWorld.FLOORS + upper, folder, SmallWorld.SYMBOLS)
                .images.first { it.plane == 0 }.tile(COURTYARD.x, COURTYARD.y)
        }

        val invisible = WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0)
        assertEquals(groundWith(invisible, emptySet()), groundWith(invisible, setOf(above)))
        val onlyOnMaps = WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0, 0x646464)
        assertNotEquals(groundWith(onlyOnMaps, emptySet()), groundWith(onlyOnMaps, setOf(above)))
    }

    @Test
    fun `the water of swamps has a colour of its own`() {
        // Its floor in the cache only has a texture.
        val swamp = 7
        val floors = List(swamp + 1) { WebWalkTerrain.Floor(0, 25, 0, 0, 1, 0) }
        fun colourOf(floor: Int) = colourOn(SmallWorld(setOf(COURTYARD), floor = floor), floors)

        assertEquals(0xff2a5d49.toInt(), colourOf(swamp))
        assertNotEquals(colourOf(swamp), colourOf(swamp + 1))
    }

    @Test
    fun `a floor has its colour for maps or that of its texture`() {
        fun colourOf(floor: WebWalkTerrain.Floor) = colourOn(SmallWorld(setOf(COURTYARD)), listOf(floor))

        assertEquals(0xff555555.toInt(), colourOf(WebWalkTerrain.Floor(0x404040, -1, 0, 0, 1, 0, mapRgb = 0x646464)))
        assertEquals(0xff555555.toInt(), colourOf(WebWalkTerrain.Floor(0, 3, 0, 0, 1, 0, textureRgb = 0x646464)))
        assertEquals(0xff555555.toInt(), colourOf(WebWalkTerrain.Floor(0x646464, 3, 0, 0, 1, 0, textureRgb = 0x404040)))
    }

    @Test
    fun `a black floor is not see-through`() {
        assertEquals(0xff, colourOn(SmallWorld(setOf(COURTYARD)), listOf(WebWalkTerrain.Floor(0, -1, 0, 0, 1, 0))) ushr 24)
    }

    @Test
    fun `piers are drawn where an invisible floor is near water`() {
        val floors = List(5) { WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0) } +
                List(2) { WebWalkTerrain.Floor(0, 1, 0, 0, 1, 0) }
        fun pierAt(pier: Position, water: Int, distance: Int): Int {
            val shore = Position(pier.x + distance, pier.y, 0)
            return colourOn(SmallWorld(setOf(pier, shore), floors = mapOf(shore to water)), floors, pier)
        }

        for (water in listOf(6, 7)) {
            assertEquals(0xff3e310f.toInt(), pierAt(COURTYARD, water, 3))
            assertEquals(EMPTY, pierAt(COURTYARD, water, 20))
            // In a dungeon it is the rock between rooms.
            assertEquals(EMPTY, pierAt(Position(3222, 9618, 0), water, 3))
        }
    }

    @Test
    fun `the surface has ground where a tile is not painted`() {
        val floors = listOf(WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0), WebWalkTerrain.Floor(0x808080, -1, 0, 128, 1, 0))
        fun gapAt(gap: Position, painted: Set<Position>): List<Int> {
            val around = (-5..5).flatMap { x -> (-5..5).map { y -> Position(gap.x + x, gap.y + y, 0) } } - gap
            val world = SmallWorld(painted + around, floors = around.associateWith { 0 }, ground = around.associateWith { 2 })
            return listOf(colourOn(world, floors, gap), colourOn(world, floors, around.first()),
                          colourOn(world, floors, Position(gap.x + 7, gap.y, 0)))
        }

        for (painted in listOf(setOf(COURTYARD), emptySet())) {
            val (gap, ground, outside) = gapAt(COURTYARD, painted)
            assertNotEquals(EMPTY, ground)
            assertEquals(ground, gap)
            assertEquals(EMPTY, outside)
        }
        // In a dungeon it is the rock between rooms.
        val room = Position(3222, 9618, 0)
        assertEquals(EMPTY, gapAt(room, setOf(room)).first())
        assertEquals(EMPTY, gapAt(room, emptySet()).first())
    }

    @Test
    fun `lava that is an object gives a floor without a colour that of lava`() {
        val lavaFloor = 152
        val floors = List(lavaFloor - 1) { WebWalkTerrain.Floor(0x040404, -1, 0, 0, 1, 0) } +
                WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0, 0x646464)
        val lava = MapObject(14427, COURTYARD, ObjectType.DEFAULT, ObjectDirection.WEST)

        assertEquals(0xff555555.toInt(), colourOn(SmallWorld(setOf(COURTYARD), objects = listOf(lava)), floors))
        assertEquals(0xff030303.toInt(), colourOn(SmallWorld(setOf(COURTYARD)), floors))
    }

    @Test
    fun `an object is drawn with its symbol and not as a wall`() {
        SmallWorld.defineRock()
        fun tileWith(type: ObjectType, symbols: List<WebWalkSprites.Symbol>): List<Int> {
            val rock = MapObject(SmallWorld.ROCK, COURTYARD, type, ObjectDirection.WEST)
            val world = SmallWorld(setOf(COURTYARD), objects = listOf(rock))
            return DashboardMapRenderer.write(world.table, SmallWorld.FLOORS, folder, symbols).images.single()
                .tile(COURTYARD.x, COURTYARD.y)
        }

        val bare = write(SmallWorld(setOf(COURTYARD))).images.single().tile(COURTYARD.x, COURTYARD.y)
        for (type in listOf(ObjectType.DEFAULT, ObjectType.GROUND_DECORATION, ObjectType.STRAIGHT_WALL)) {
            assertEquals(listOf(SmallWorld.RED), tileWith(type, SmallWorld.SYMBOLS).distinct(), type.name)
            assertEquals(bare, tileWith(type, emptyList()), type.name)
        }
    }

    @Test
    fun `the sea is under an object in a region without a floor`() {
        SmallWorld.defineRock()
        val upstairs = Position(3330, 3218, 1)
        val rock = MapObject(SmallWorld.ROCK, Position(3330, 3218, 0), ObjectType.DEFAULT, ObjectDirection.WEST)
        val ground = write(SmallWorld(setOf(COURTYARD, upstairs), objects = listOf(rock))).images.first { it.plane == 0 }

        val water = 0xff shl 24 or WebWalkTerrain.PAINTED_WATER
        assertEquals(listOf(water), ground.tile(3335, 3218).distinct())
        assertEquals(listOf(SmallWorld.RED), ground.tile(3330, 3218).distinct())
    }

    @Test
    fun `lava that has a colour for maps is drawn in it`() {
        // The invisible floor under the lava of the Wilderness.
        val lava = 152
        val floors = List(lava) { WebWalkTerrain.Floor(0xff00ff, -1, 0, 0, 1, 0, 0x646464) }
        val image = DashboardMapRenderer.write(SmallWorld(setOf(COURTYARD), floor = lava).table, floors, folder)
            .images.single()

        assertEquals(listOf(0xff555555.toInt()), image.tile(COURTYARD.x, COURTYARD.y).distinct())
    }

    @Test
    fun `an image covers whole regions`() {
        val image = write(SmallWorld(setOf(Position(3200, 9600, 0), Position(3330, 9663, 0)))).images.single()

        assertEquals(listOf(3200, 9600, 3391, 9663), image.bounds())
        val png = ImageIO.read(folder.resolve(image.file).toFile())
        assertEquals(192 * image.scale, png.width)
        assertEquals(64 * image.scale, png.height)
    }

    @Test
    fun `the surface is a square around its regions`() {
        val wide = write(SmallWorld(setOf(Position(3200, 3200, 0), Position(3330, 3263, 0)))).images.single()
        assertEquals(listOf(3200, 3136, 3391, 3327), wide.bounds())
        val png = ImageIO.read(folder.resolve(wide.file).toFile())
        assertEquals(192 * wide.scale, png.width)
        assertEquals(png.width, png.height)

        val high = write(SmallWorld(setOf(Position(3200, 3200, 0), Position(3200, 3330, 0)))).images.single()
        assertEquals(listOf(3136, 3200, 3327, 3391), high.bounds())
    }

    @Test
    fun `the square of the surface does not reach into another band`() {
        val north = write(SmallWorld(setOf(Position(3200, 4040, 0), Position(3500, 4040, 0)))).images.single()

        assertEquals(listOf(3200, 3776, 3519, 4095), north.bounds())
        assertEquals(DashboardMapBand.SURFACE.tiles.last, north.maxY)
    }

    @Test
    fun `the sea covers regions of the surface with nothing in them`() {
        val world = SmallWorld(setOf(COURTYARD, Position(3330, 3218, 0), Position(3222, 3218, 1)))
        val (ground, above) = write(world).images

        val water = 0xff shl 24 or WebWalkTerrain.PAINTED_WATER
        for ((x, y) in listOf(3264 to 3200, 3327 to 3263, 3200 to 3136, 3391 to 3327)) {
            assertEquals(listOf(water), ground.tile(x, y).distinct(), "$x, $y")
            assertEquals(listOf(EMPTY), above.tile(x, y).distinct(), "$x, $y")
        }
        // The rest of a region with something in it stays as the cache has it.
        assertEquals(listOf(EMPTY), ground.tile(3200, 3200).distinct())
        assertEquals(listOf(EMPTY), ground.tile(3391, 3263).distinct())
    }

    @Test
    fun `there is no sea in the other bands`() {
        val image = write(SmallWorld(setOf(Position(3200, 9600, 0), Position(3330, 9600, 0)))).images.single()

        assertEquals(listOf(EMPTY), image.tile(3270, 9600).distinct())
    }

    @Test
    fun `every band and plane with terrain gets an image`() {
        val map = write(SmallWorld(setOf(COURTYARD, Position(3222, 3218, 2), Position(2400, 4450, 0),
                                         Position(3222, 9618, 1))))

        assertEquals(listOf("SURFACE" to 0, "SURFACE" to 2, "SPECIAL" to 0, "DUNGEONS" to 1),
                     map.images.map { it.band to it.plane })
        for (image in map.images) {
            val tiles = DashboardMapBand.valueOf(image.band).tiles
            assertTrue(image.minY in tiles && image.maxY in tiles, image.toString())
        }
    }

    @Test
    fun `walls are drawn along the side of their tile`() {
        val image = write(SmallWorld(setOf(COURTYARD), setOf(COURTYARD))).images.single()

        val (northWest, northEast, southWest, southEast) = image.tile(COURTYARD.x, COURTYARD.y)
        assertEquals(listOf(-1, -1), listOf(northWest, southWest))
        assertNotEquals(-1, northEast)
        assertNotEquals(-1, southEast)
    }

    @Test
    fun `the listing is what the page reads`() {
        val map = write(SmallWorld(setOf(COURTYARD)))

        val json = Files.readString(folder.resolve(DashboardMapRenderer.LISTING))
        assertEquals(map, Gson().fromJson(json, DashboardMap::class.java))
        assertTrue(json.contains("\"minX\":3200"), json)
    }

    @Test
    fun `new images replace the old ones under new names`() {
        val first = write(SmallWorld(setOf(COURTYARD, Position(3222, 9618, 0)))).images
        assertEquals(first, write(SmallWorld(setOf(COURTYARD, Position(3222, 9618, 0)))).images)

        val second = write(SmallWorld(setOf(COURTYARD, Position(3230, 3218, 0)))).images.single()

        assertNotEquals(first[0].file, second.file)
        assertEquals(listOf(DashboardMapRenderer.LISTING, second.file), files())
    }
}
