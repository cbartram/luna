package engine.bot.dashboard

import api.bot.webwalk.visualize.WebWalkMapRenderer
import api.bot.webwalk.visualize.WebWalkSprites
import api.bot.webwalk.visualize.WebWalkTerrain
import com.google.gson.Gson
import io.luna.game.cache.map.MapIndexTable
import io.luna.game.model.Region
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import javax.imageio.ImageIO

/**
 * Draws the world map for the dashboard: the terrain, symbols and walls of the cache, one image for each
 * [DashboardMapBand] and plane that has any. What the cache leaves empty is transparent, so that a plane can be shown
 * over the one below. The surface is a square in an open sea: where it has no region, its ground floor is water.
 *
 * The `renderDashboardMap` Gradle task and the Docker image build run this. It takes about ten seconds and several
 * hundred megabytes, which a running game server should not spend, so the server only sends the files.
 *
 * @author cbartram
 */
object DashboardMapRenderer {

    /**
     * The number of pixels along the side of a tile.
     */
    const val SCALE = 2

    /**
     * The name of the file that lists the images, see [DashboardMap].
     */
    const val LISTING = "map.json"

    /**
     * The folder the dashboard reads the images from.
     */
    @JvmField
    val FOLDER: Path = Path.of("data", "dashboard", "map")

    private const val OPAQUE = 0xff shl 24

    /**
     * Draws every image into a folder, in place of the ones that are there.
     *
     * @param table The map data.
     * @param floors The floors of the terrain.
     * @param folder The folder, which is created if needed.
     * @param symbols The symbols of objects, such as trees and rocks.
     * @return What was drawn, which is also in [LISTING].
     */
    @JvmOverloads
    fun write(table: MapIndexTable, floors: List<WebWalkTerrain.Floor>, folder: Path,
              symbols: List<WebWalkSprites.Symbol> = emptyList()): DashboardMap {
        Files.createDirectories(folder)
        // The listing goes first and comes back last, so it never names an image that is not there.
        val listing = folder.resolve(LISTING)
        Files.deleteIfExists(listing)
        Files.newDirectoryStream(folder, "*.png").use { old -> old.forEach(Files::delete) }

        val images = ArrayList<DashboardMapImage>()
        for (band in DashboardMapBand.entries) {
            val bounds = boundsOf(table, band) ?: continue
            for (plane in 0..3) {
                val image = render(table, floors, symbols, plane, bounds, band == DashboardMapBand.SURFACE) ?: continue
                val png = encode(image)
                // Browsers keep an image for good, so a new one needs a new name.
                val version = CRC32().apply { update(png) }.value.toString(16).padStart(8, '0')
                val file = "${band.name.lowercase()}-$plane-$version.png"
                Files.write(folder.resolve(file), png)
                images += DashboardMapImage(file, band.name, plane,
                                            bounds.minX, bounds.minY, bounds.maxX, bounds.maxY, SCALE)
            }
        }
        val map = DashboardMap(images)
        Files.writeString(listing, Gson().toJson(map))
        return map
    }

    /**
     * Finds the smallest rectangle around the regions of a band, or `null` if the cache has none. That of the surface
     * is made a square.
     */
    private fun boundsOf(table: MapIndexTable, band: DashboardMapBand): WebWalkMapRenderer.Bounds? {
        val corners = table.allRegions.map { it.absPosition }.filter { it.y in band.tiles }
        if (corners.isEmpty()) {
            return null
        }
        val last = Region.SIZE - 1
        val bounds = WebWalkMapRenderer.Bounds(corners.minOf { it.x }, corners.minOf { it.y },
                                               corners.maxOf { it.x } + last, corners.maxOf { it.y } + last)
        return if (band == DashboardMapBand.SURFACE) squareAround(bounds, band) else bounds
    }

    /**
     * Adds regions on both sides of the shorter way across a rectangle, until it is a square. Where the band ends, they
     * go to the other side, so that every tile keeps its real position and none belongs to another band.
     */
    private fun squareAround(bounds: WebWalkMapRenderer.Bounds, band: DashboardMapBand): WebWalkMapRenderer.Bounds {
        val size = maxOf(bounds.width, bounds.height)
        fun start(first: Int, length: Int, least: Int, most: Int): Int {
            val before = (size - length) / Region.SIZE / 2 * Region.SIZE
            return (first - before).coerceAtMost(most + 1 - size).coerceAtLeast(least)
        }
        val minX = start(bounds.minX, bounds.width, 0, Int.MAX_VALUE - 1)
        val minY = start(bounds.minY, bounds.height, band.tiles.first, band.tiles.last)
        return WebWalkMapRenderer.Bounds(minX, minY, minX + size - 1, minY + size - 1)
    }

    /**
     * Paints water over every region of an image that has nothing in it. Tiles that are empty in a region with others are
     * left to [WebWalkTerrain.paint].
     */
    private fun floodEmptyRegions(image: BufferedImage) {
        val pixels = (image.raster.dataBuffer as DataBufferInt).data
        val side = Region.SIZE * SCALE
        for (top in 0 until image.height step side) {
            for (left in 0 until image.width step side) {
                val rows = (top until top + side).map { it * image.width + left }
                if (rows.all { row -> (row until row + side).all { pixels[it] == 0 } }) {
                    rows.forEach { row -> pixels.fill(OPAQUE or WebWalkTerrain.PAINTED_WATER, row, row + side) }
                }
            }
        }
    }

    /**
     * Draws one plane, or returns `null` if it has no terrain. The ground floor of the surface has water where there is no
     * region.
     */
    private fun render(table: MapIndexTable, floors: List<WebWalkTerrain.Floor>, symbols: List<WebWalkSprites.Symbol>,
                       plane: Int, bounds: WebWalkMapRenderer.Bounds, surface: Boolean): BufferedImage? {
        val image = BufferedImage(bounds.width * SCALE, bounds.height * SCALE, BufferedImage.TYPE_INT_ARGB)
        WebWalkTerrain.paint(image, table, floors, plane, bounds, SCALE, surface)
        // The terrain is painted without an alpha value, which tells it apart from what was left empty.
        val pixels = (image.raster.dataBuffer as DataBufferInt).data
        var painted = false
        for (index in pixels.indices) {
            if (pixels[index] != 0) {
                pixels[index] = pixels[index] or OPAQUE
                painted = true
            }
        }
        if (!painted) {
            return null
        }
        if (surface && plane == 0) {
            // Before the objects, as some stand in regions without a floor.
            floodEmptyRegions(image)
        }
        val graphics = image.createGraphics()
        WebWalkMapRenderer.drawWalls(graphics, table, plane, bounds, SCALE)
        WebWalkMapRenderer.drawSymbols(graphics, table, floors, symbols, plane, bounds, SCALE)
        graphics.dispose()
        return image
    }

    private fun encode(image: BufferedImage): ByteArray {
        val png = ByteArrayOutputStream()
        ImageIO.write(image, "png", png)
        return png.toByteArray()
    }

    /**
     * Draws the map of the installed cache.
     *
     * @param args The folder to write to, or nothing for [FOLDER].
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val folder = args.firstOrNull()?.let { Path.of(it) } ?: FOLDER
        println("Decoding the cache...")
        val (table, floors, symbols) = WebWalkMapRenderer.loadTerrain()
        check(floors.isNotEmpty()) { "The floors of the cache could not be read." }
        println("Drawing the map...")
        for (image in write(table, floors, folder, symbols).images) {
            println("${image.file}: ${Files.size(folder.resolve(image.file)) / 1024} KB")
        }
        println("Wrote the map to ${folder.toAbsolutePath()}.")
    }
}
