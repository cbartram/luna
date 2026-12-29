package api.bot.webwalk.visualize

import io.luna.game.cache.Archive
import io.luna.game.cache.Cache
import io.luna.game.cache.map.MapIndexTable
import io.luna.game.cache.map.MapTile
import io.luna.game.model.Region
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.pow

/**
 * Paints the terrain of the cache the way the client builds it, for [WebWalkMapRenderer].
 *
 * The client does not paint whole tiles. The colour of the underlay of a tile is the average of the underlays of the tiles
 * around it (11 by 11 tiles), so that grounds blend into each other, and an overlay is only painted where the shape of its
 * tile says it is, so that a path or a shore takes the shape of a curve or a diagonal instead of a square. The shapes are
 * not in the cache but in the client, so they are in [SHAPE_POINTS] and [SHAPE_FACES], which are the ones of the client.
 * Lighting and shadows are not painted, and a texture is painted as its average colour, like on the client's minimap.
 *
 * @author Hydrozoa
 */
object WebWalkTerrain {

    /**
     * A floor from `flo.dat`, which is both what an underlay and an overlay of the map data is.
     *
     * @property rgb The colour, as `0xRRGGBB`.
     * @property texture The id of the texture, or `-1` if there is none.
     * @property saturation The saturation, from 0 to 255.
     * @property lightness The lightness, from 0 to 255.
     * @property luminance The weight that the floor has when colours are averaged.
     * @property chroma The hue, weighted by [luminance].
     * @property mapRgb The colour on the client's minimap, as `0xRRGGBB`, or `-1` if it is not a different one.
     * @property textureRgb The average colour of the texture, as `0xRRGGBB`, or `-1` if it is not known.
     */
    class Floor(val rgb: Int, val texture: Int, val saturation: Int, val lightness: Int, val luminance: Int,
                val chroma: Int, val mapRgb: Int = -1, val textureRgb: Int = -1) {

        /**
         * @return `true` if the floor is not painted at all, which the client marks with the colour magenta.
         */
        val isInvisible: Boolean get() = rgb == INVISIBLE

        /**
         * @return `true` if an [isInvisible] floor still has a colour on maps. It lies under objects that look like
         * ground, such as rocks, rubble and the planks of a pier.
         */
        val isOnlyOnMaps: Boolean get() = isInvisible && hasMapColour

        /**
         * @return `true` if the floor has a colour of its own on maps.
         */
        val hasMapColour: Boolean get() = mapRgb >= 0 && mapRgb != INVISIBLE
    }

    /**
     * The colour that the cache gives to a floor that is not painted.
     */
    private const val INVISIBLE = 0xff00ff

    /**
     * The colour of a floor with no colour of its own.
     */
    private const val UNKNOWN_FLOOR = 0x6b5b3a

    /**
     * The colour of water, which is a texture in the client.
     */
    private const val WATER = 0x2a4f9e

    /**
     * The colour that [paint] gives to open water.
     */
    val PAINTED_WATER = dim(WATER)

    /**
     * The id of the overlay that is water.
     */
    private const val WATER_OVERLAY = 6

    /**
     * The colour of the water of swamps, which is a texture in the client. It is lighter than the green ground of
     * Morytania and has nothing of the brown of its paths.
     */
    private const val SWAMP_WATER = 0x326e57

    /**
     * The id of the overlay that is the water of swamps.
     */
    private const val SWAMP_WATER_OVERLAY = 7

    /**
     * The colour of lava, which is a texture in the client.
     */
    private const val LAVA = 0xc2410c

    /**
     * The id of the invisible overlay that lies under most of the lava of the Wilderness.
     */
    private const val LAVA_FLOOR = 152

    /**
     * The ids of the overlays that are lava. The first is the lava floor, which is a texture, and the second is the invisible
     * floor that the lava of the Wilderness is laid over with objects. A colour for maps of the floor goes before the
     * colour of lava.
     */
    private val LAVA_OVERLAYS = setOf(19, LAVA_FLOOR)

    /**
     * The ids of the objects that are lava and cover at least half of their tile. Those of the volcano in the Wilderness lie
     * on floors that are black or invisible.
     */
    private val LAVA_OBJECTS = setOf(14419, 14420, 14421, 14422, 14423, 14425, 14426, 14427)

    /**
     * The colour of the planks of piers and bridges that are objects over an invisible floor.
     */
    private const val PLANKS = 0x4a3a12

    /**
     * The brightness that the client averages textures at, and the exponent that it darkens the average by.
     */
    private const val TEXTURE_BRIGHTNESS = 0.8
    private const val TEXTURE_AVERAGE_EXPONENT = 1.4

    /**
     * The flag of a tile that the client also shows on the plane below.
     */
    internal const val SHOWN_BELOW = 0x8

    /**
     * How much the colours are darkened by, so that what is drawn over them can be seen.
     */
    private const val DIM = 0.85

    /**
     * The number of tiles that the underlay colours are averaged over on each side of a tile.
     */
    private const val BLEND = 5

    /**
     * The number of tiles that the underlay colours are averaged over.
     */
    private const val BLEND_AREA = (BLEND * 2 + 1) * (BLEND * 2 + 1)

    /**
     * The points that make up each shape, which are numbered like this, with a tile of 128 by 128 and the south-west corner
     * at the origin: 1, 3, 5 and 7 are the corners (south-west, south-east, north-east and north-west) and 2, 4, 6 and 8 are
     * the middles of the sides after each (south, east, north and west), and 9 to 16 are inside the tile.
     */
    private val SHAPE_POINTS = arrayOf(intArrayOf(1, 3, 5, 7), intArrayOf(1, 3, 5, 7), intArrayOf(1, 3, 5, 7),
                                       intArrayOf(1, 3, 5, 7, 6), intArrayOf(1, 3, 5, 7, 6), intArrayOf(1, 3, 5, 7, 6),
                                       intArrayOf(1, 3, 5, 7, 6), intArrayOf(1, 3, 5, 7, 2, 6),
                                       intArrayOf(1, 3, 5, 7, 2, 8), intArrayOf(1, 3, 5, 7, 2, 8),
                                       intArrayOf(1, 3, 5, 7, 11, 12), intArrayOf(1, 3, 5, 7, 11, 12),
                                       intArrayOf(1, 3, 5, 7, 13, 14))

    /**
     * The triangles of each shape, as groups of four numbers: `0` for a triangle of the underlay or `1` for one of the
     * overlay, then the indices in [SHAPE_POINTS] of its three points. The first shape is only underlay. The shape in the
     * map data is the index here minus one, so that the overlay shape 0 is the one that is only overlay.
     */
    private val SHAPE_FACES = arrayOf(intArrayOf(0, 1, 2, 3, 0, 0, 1, 3),
                                      intArrayOf(1, 1, 2, 3, 1, 0, 1, 3),
                                      intArrayOf(0, 1, 2, 3, 1, 0, 1, 3),
                                      intArrayOf(0, 0, 1, 2, 0, 0, 2, 4, 1, 0, 4, 3),
                                      intArrayOf(0, 0, 1, 4, 0, 0, 4, 3, 1, 1, 2, 4),
                                      intArrayOf(0, 0, 4, 3, 1, 0, 1, 2, 1, 0, 2, 4),
                                      intArrayOf(0, 1, 2, 4, 1, 0, 1, 4, 1, 0, 4, 3),
                                      intArrayOf(0, 4, 1, 2, 0, 4, 2, 5, 1, 0, 4, 5, 1, 0, 5, 3),
                                      intArrayOf(0, 4, 1, 2, 0, 4, 2, 3, 0, 4, 3, 5, 1, 0, 4, 5),
                                      intArrayOf(0, 0, 4, 5, 1, 4, 1, 2, 1, 4, 2, 3, 1, 4, 3, 5),
                                      intArrayOf(0, 0, 1, 5, 0, 1, 4, 5, 0, 1, 2, 4, 1, 0, 5, 3, 1, 5, 4, 3, 1, 4, 2, 3),
                                      intArrayOf(1, 0, 1, 5, 1, 1, 4, 5, 1, 1, 2, 4, 0, 0, 5, 3, 0, 5, 4, 3, 0, 4, 2, 3),
                                      intArrayOf(1, 0, 5, 4, 1, 0, 1, 5, 0, 0, 4, 3, 0, 4, 5, 3, 0, 5, 2, 3, 0, 1, 2, 5))

    /**
     * Reads every floor, which are indexed by their id minus one, as the overlays and underlays of the map data are.
     *
     * @param cache An open cache.
     * @return The floors.
     */
    fun readFloors(cache: Cache): List<Floor> {
        val buf = Archive.decode(cache.getFile(0, 2)).getFileData("flo.dat")
        val floors = ArrayList<Floor>()
        try {
            repeat(buf.readUnsignedShort()) {
                var rgb = 0
                var texture = -1
                var mapRgb = -1
                while (true) {
                    when (buf.readUnsignedByte().toInt()) {
                        0 -> break
                        1 -> rgb = buf.readUnsignedMedium()
                        2 -> texture = buf.readUnsignedByte().toInt()
                        6 -> {
                            while (buf.readByte().toInt() != 10) {
                                // The name of the floor.
                            }
                        }
                        7 -> mapRgb = buf.readUnsignedMedium()
                        else -> {}
                    }
                }
                floors += floorOf(rgb, texture, mapRgb)
            }
        } finally {
            buf.release()
        }
        val palettes = WebWalkSprites.readTexturePalettes(cache, floors.map { it.texture }.filter { it >= 0 }.toSet())
        return floors.map { floor ->
            val palette = palettes[floor.texture] ?: return@map floor
            Floor(floor.rgb, floor.texture, floor.saturation, floor.lightness, floor.luminance, floor.chroma, floor.mapRgb,
                  averageOf(palette))
        }
    }

    /**
     * Averages the palette of a texture the way the client does for its minimap.
     *
     * @param palette The colours, as `0xRRGGBB`.
     * @return The average, as `0xRRGGBB`.
     */
    internal fun averageOf(palette: IntArray): Int {
        fun channel(shift: Int): Int {
            val sum = palette.sumOf { ((it shr shift and 0xff) / 256.0).pow(TEXTURE_BRIGHTNESS) * 256 }
            return ((sum / palette.size / 256).pow(TEXTURE_AVERAGE_EXPONENT) * 256).toInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /**
     * Makes a floor of its colour, working out its hue, saturation and lightness as the client does.
     */
    private fun floorOf(rgb: Int, texture: Int, mapRgb: Int): Floor {
        val red = (rgb shr 16 and 0xff) / 256.0
        val green = (rgb shr 8 and 0xff) / 256.0
        val blue = (rgb and 0xff) / 256.0
        val min = minOf(red, green, blue)
        val max = maxOf(red, green, blue)
        var h = 0.0
        var s = 0.0
        val l = (min + max) / 2.0
        if (min != max) {
            s = if (l < 0.5) (max - min) / (min + max) else (max - min) / (2.0 - max - min)
            h = when (max) {
                red -> (green - blue) / (max - min)
                green -> (blue - red) / (max - min) + 2.0
                else -> (red - green) / (max - min) + 4.0
            }
        }
        h /= 6.0
        val saturation = (s * 256.0).toInt().coerceIn(0, 255)
        val lightness = (l * 256.0).toInt().coerceIn(0, 255)
        var luminance = if (l > 0.5) ((1.0 - l) * s * 512.0).toInt() else (s * l * 512.0).toInt()
        if (luminance < 1) {
            luminance = 1
        }
        return Floor(rgb, texture, saturation, lightness, luminance, (luminance * h).toInt(), mapRgb)
    }

    /**
     * Converts a colour from hue, saturation and lightness, each from 0 to 255.
     */
    private fun hslToRgb(hue: Int, saturation: Int, lightness: Int): Int {
        val h = (hue and 0xff) / 256.0
        val s = saturation.coerceIn(0, 255) / 256.0
        val l = lightness.coerceIn(0, 255) / 256.0
        if (s == 0.0) {
            val grey = (l * 255).toInt()
            return (grey shl 16) or (grey shl 8) or grey
        }
        val q = if (l < 0.5) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        fun channel(t0: Double): Int {
            var t = t0
            if (t < 0) t += 1
            if (t > 1) t -= 1
            val c = when {
                t < 1.0 / 6 -> p + (q - p) * 6 * t
                t < 1.0 / 2 -> q
                t < 2.0 / 3 -> p + (q - p) * (2.0 / 3 - t) * 6
                else -> p
            }
            return (c * 255).toInt().coerceIn(0, 255)
        }
        return (channel(h + 1.0 / 3) shl 16) or (channel(h) shl 8) or channel(h - 1.0 / 3)
    }

    /**
     * Darkens a colour. The result is never 0, which is a pixel that is not painted.
     */
    private fun dim(rgb: Int): Int {
        val r = ((rgb shr 16 and 0xff) * DIM).toInt()
        val g = ((rgb shr 8 and 0xff) * DIM).toInt()
        val b = ((rgb and 0xff) * DIM).toInt()
        return ((r shl 16) or (g shl 8) or b).coerceAtLeast(1)
    }

    /**
     * The position in a tile of a point of a shape, with the tile 128 by 128 and its south-west corner at the origin.
     */
    private fun pointOf(point: Int): Pair<Int, Int> = when (point) {
        1 -> 0 to 0
        2 -> 64 to 0
        3 -> 128 to 0
        4 -> 128 to 64
        5 -> 128 to 128
        6 -> 64 to 128
        7 -> 0 to 128
        8 -> 0 to 64
        9 -> 64 to 32
        10 -> 96 to 64
        11 -> 64 to 96
        12 -> 32 to 64
        13 -> 32 to 32
        14 -> 96 to 32
        15 -> 96 to 96
        else -> 32 to 96
    }

    /**
     * Makes a mask of the pixels of a tile that the overlay is painted on.
     *
     * @param shape The shape of the overlay in the map data.
     * @param angle The rotation of the shape, from 0 to 3.
     * @param scale The number of pixels along the side of a tile.
     * @return The pixels, row by row from the north, which are `true` where the overlay is.
     */
    private fun overlayMask(shape: Int, angle: Int, scale: Int): BooleanArray {
        val index = shape + 1
        val points = SHAPE_POINTS[index].map { original ->
            var point = original
            // The points are turned by the angle, the corners and middles of the sides by 90 degrees at a time.
            if (point and 1 == 0 && point <= 8) {
                point = ((point - angle - angle - 1) and 7) + 1
            }
            if (point in 9..12) {
                point = ((point - 9 - angle) and 3) + 9
            }
            if (point in 13..16) {
                point = ((point - 13 - angle) and 3) + 13
            }
            pointOf(point)
        }
        val mask = BooleanArray(scale * scale)
        val faces = SHAPE_FACES[index]
        for (face in faces.indices step 4) {
            if (faces[face] == 0) {
                continue
            }
            val corners = (1..3).map { i ->
                var vertex = faces[face + i]
                if (vertex < 4) {
                    vertex = (vertex - angle) and 3
                }
                points[vertex]
            }
            fillTriangle(mask, scale, corners)
        }
        return mask
    }

    /**
     * Sets the pixels of a mask whose centre is within a triangle.
     */
    private fun fillTriangle(mask: BooleanArray, scale: Int, corners: List<Pair<Int, Int>>) {
        val (ax, ay) = corners[0]
        val (bx, by) = corners[1]
        val (cx, cy) = corners[2]
        val area = (bx - ax).toDouble() * (cy - ay) - (cx - ax).toDouble() * (by - ay)
        if (area == 0.0) {
            return
        }
        for (row in 0 until scale) {
            // A row is counted from the north and a tile is counted from the south.
            val z = (scale - (row + 0.5)) / scale * 128
            for (column in 0 until scale) {
                val x = (column + 0.5) / scale * 128
                val w0 = ((bx - x) * (cy - z) - (cx - x) * (by - z)) / area
                val w1 = ((cx - x) * (ay - z) - (ax - x) * (cy - z)) / area
                val w2 = 1 - w0 - w1
                if (w0 >= -1e-9 && w1 >= -1e-9 && w2 >= -1e-9) {
                    mask[row * scale + column] = true
                }
            }
        }
    }

    /**
     * Paints the terrain of the map data onto an image.
     *
     * @param image The image, which is [bounds] times [scale] big with north at the top.
     * @param table The map data.
     * @param floors The floors.
     * @param plane The plane to paint.
     * @param bounds The tiles to paint.
     * @param scale The number of pixels along the side of a tile.
     * @param outdoors Whether the tiles of the ground floor that are not painted are filled in, as piers, bridges, or the
     * ground or water around them. In dungeons they are the rock between rooms.
     */
    fun paint(image: BufferedImage, table: MapIndexTable, floors: List<Floor>, plane: Int,
              bounds: WebWalkMapRenderer.Bounds, scale: Int, outdoors: Boolean = false) {
        // The tiles, with room around them to average the underlays of the tiles on the edge.
        val minX = bounds.minX - BLEND
        val minY = bounds.minY - BLEND
        val width = bounds.width + BLEND * 2
        val height = bounds.height + BLEND * 2
        val tiles = arrayOfNulls<MapTile>(width * height)
        // The tiles of the plane above those, which hold the floors that show from this one, such as the banks of water.
        val upper = arrayOfNulls<MapTile>(width * height)
        val shown = BooleanArray(width * height)
        val regions = HashMap<Region, io.luna.game.cache.map.MapTileGrid>()
        for (region in table.allRegions) {
            val origin = region.absPosition
            if (origin.x + 63 < minX || origin.x >= minX + width || origin.y + 63 < minY || origin.y >= minY + height) {
                continue
            }
            regions[region] = table.tileSet.getGrid(table.indexTable[region])
        }
        for ((region, grid) in regions) {
            val origin = region.absPosition
            for (dx in 0 until 64) {
                for (dy in 0 until 64) {
                    val x = origin.x + dx - minX
                    val y = origin.y + dy - minY
                    if (x !in 0 until width || y !in 0 until height) {
                        continue
                    }
                    // The floor of a bridge is on the plane above it in the map data.
                    val bridged = plane < 3 && grid.getTile(dx, dy, plane + 1).isBridge
                    val base = if (bridged) plane + 1 else plane
                    tiles[y * width + x] = grid.getTile(dx, dy, base)
                    if (base < 3) {
                        upper[y * width + x] = grid.getTile(dx, dy, base + 1)
                        shown[y * width + x] = plane < 3 && grid.getTile(dx, dy, plane + 1).attributes and SHOWN_BELOW != 0
                    }
                }
            }
        }

        val lava = HashSet<Int>()
        for (obj in table.objectSet) {
            val x = obj.position.x - minX
            val y = obj.position.y - minY
            if (obj.objectId in LAVA_OBJECTS && obj.position.z == plane && x in 0 until width && y in 0 until height) {
                lava += y * width + x
            }
        }

        // There is nothing under the ground floor that could show where it is not painted.
        paintLayer(image, floors, tiles, width, height, scale, lava, plane == 0 && outdoors) { true }
        if (shown.any { it }) {
            paintLayer(image, floors, upper, width, height, scale, emptySet(), false) { shown[it] }
        }
    }

    /**
     * The colour of a floor that is painted.
     */
    private fun colourOf(overlay: Int, floor: Floor?): Int = when {
        overlay == WATER_OVERLAY -> WATER
        overlay == SWAMP_WATER_OVERLAY -> SWAMP_WATER
        floor != null && floor.hasMapColour -> floor.mapRgb
        overlay in LAVA_OVERLAYS -> LAVA
        floor == null -> UNKNOWN_FLOOR
        floor.texture >= 0 && floor.rgb == 0 -> if (floor.textureRgb >= 0) floor.textureRgb else UNKNOWN_FLOOR
        else -> floor.rgb
    }

    /**
     * Paints the floors of one layer of tiles.
     *
     * @param tiles The tiles row by row from the south, with room around the image to average the underlays.
     * @param lava The indices of the tiles that have an object on them that is lava.
     * @param filled Whether tiles without ground are filled in. Those near water and lava that only have an invisible floor
     * are piers and bridges, and the others get the colour of what is around them. Those without any floor only do where most
     * of the tiles around them have one.
     * @param drawn Whether the tile at an index is painted. The others only take part in the average.
     */
    private fun paintLayer(image: BufferedImage, floors: List<Floor>, tiles: Array<MapTile?>, width: Int, height: Int,
                           scale: Int, lava: Set<Int>, filled: Boolean, drawn: (Int) -> Boolean) {
        // The map data reads the id of an overlay as a signed byte, but the ids go up to 255.
        fun overlayAt(index: Int): Int {
            val overlay = (tiles[index]?.overlay ?: 0) and 0xff
            return if (index in lava && floors.getOrNull(overlay - 1)?.hasMapColour != true) LAVA_FLOOR else overlay
        }

        // Sums of the underlays over all the tiles above and to the left of each corner, to average any area quickly. The
        // last three count the tiles of water, of lava or swamp water, and with any floor.
        val stride = width + 1
        val sums = Array(8) { LongArray(stride * (height + 1)) }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val floor = tiles[y * width + x]?.underlay?.takeIf { it > 0 }?.let { floors.getOrNull(it - 1) }
                val overlay = overlayAt(y * width + x)
                val values = longArrayOf(floor?.chroma?.toLong() ?: 0, floor?.saturation?.toLong() ?: 0,
                                         floor?.lightness?.toLong() ?: 0, floor?.luminance?.toLong() ?: 0,
                                         if (floor == null) 0 else 1,
                                         if (overlay == WATER_OVERLAY) 1 else 0,
                                         if (overlay in LAVA_OVERLAYS || overlay == SWAMP_WATER_OVERLAY) 1 else 0,
                                         if (floor != null || overlay > 0) 1 else 0)
                for (kind in sums.indices) {
                    val sum = sums[kind]
                    sum[(y + 1) * stride + x + 1] =
                        values[kind] + sum[y * stride + x + 1] + sum[(y + 1) * stride + x] - sum[y * stride + x]
                }
            }
        }
        fun areaSum(kind: Int, x: Int, y: Int): Long {
            val sum = sums[kind]
            val x0 = x - BLEND
            val y0 = y - BLEND
            val x1 = x + BLEND + 1
            val y1 = y + BLEND + 1
            return sum[y1 * stride + x1] - sum[y0 * stride + x1] - sum[y1 * stride + x0] + sum[y0 * stride + x0]
        }

        // The average colour of the ground around a tile, or `null` if there is none.
        fun groundAround(x: Int, y: Int): Int? {
            val luminance = areaSum(3, x, y)
            val count = areaSum(4, x, y)
            if (luminance <= 0 || count <= 0) {
                return null
            }
            val hue = (areaSum(0, x, y) * 256 / luminance).toInt()
            return hslToRgb(hue, (areaSum(1, x, y) / count).toInt(), (areaSum(2, x, y) / count).toInt())
        }

        val masks = HashMap<Int, BooleanArray>()
        val pixels = (image.raster.dataBuffer as DataBufferInt).data
        val imageWidth = image.width
        fun fillTile(left: Int, top: Int, colour: Int) {
            for (row in top until top + scale) {
                pixels.fill(colour, row * imageWidth + left, row * imageWidth + left + scale)
            }
        }
        for (ty in BLEND until height - BLEND) {
            for (tx in BLEND until width - BLEND) {
                if (!drawn(ty * width + tx)) {
                    continue
                }
                val tile = tiles[ty * width + tx] ?: continue
                val underlay = tile.underlay
                val overlay = overlayAt(ty * width + tx)
                val left = (tx - BLEND) * scale
                val top = (height - BLEND - 1 - ty) * scale
                if (underlay <= 0 && overlay <= 0) {
                    if (filled && areaSum(7, tx, ty) * 2 > BLEND_AREA) {
                        val around = if (areaSum(5, tx, ty) > 0) WATER else groundAround(tx, ty)
                        around?.let { fillTile(left, top, dim(it)) }
                    }
                    continue
                }

                if (underlay > 0 || filled) {
                    groundAround(tx, ty)?.let { fillTile(left, top, dim(it)) }
                }
                if (overlay <= 0) {
                    continue
                }
                val floor = floors.getOrNull(overlay - 1)
                if (floor != null && floor.isInvisible && !floor.isOnlyOnMaps && overlay !in LAVA_OVERLAYS) {
                    if (filled && underlay <= 0 && areaSum(5, tx, ty) + areaSum(6, tx, ty) > 0) {
                        fillTile(left, top, dim(PLANKS))
                    }
                    continue
                }
                val colour = dim(colourOf(overlay, floor))
                val mask = masks.getOrPut(tile.overlayType * 4 + tile.overlayOrientation) {
                    overlayMask(tile.overlayType, tile.overlayOrientation, scale)
                }
                for (row in 0 until scale) {
                    val start = (top + row) * imageWidth + left
                    for (column in 0 until scale) {
                        if (mask[row * scale + column]) {
                            pixels[start + column] = colour
                        }
                    }
                }
            }
        }
    }
}
