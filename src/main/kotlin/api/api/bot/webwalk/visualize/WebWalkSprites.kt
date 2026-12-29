package api.bot.webwalk.visualize

import io.luna.game.cache.Archive
import io.luna.game.cache.Cache
import io.luna.game.cache.CacheUtils
import io.netty.buffer.ByteBuf
import java.awt.image.BufferedImage

/**
 * Reads the pictures of the cache that [WebWalkMapRenderer] and [WebWalkTerrain] draw maps with.
 *
 * @author cbartram
 */
object WebWalkSprites {

    /**
     * A symbol that the client draws on its minimap for objects. It is drawn for tiles of four by four pixels.
     *
     * @property image The picture, with [MARGIN] empty pixels around it.
     * @property left The number of pixels that it stands to the right of the middle of an object.
     * @property top The number of pixels that it stands below the middle.
     */
    class Symbol(val image: BufferedImage, val left: Int = 0, val top: Int = 0)

    /**
     * The archives of pictures and of textures, which are both in the first index of the cache.
     */
    private const val MEDIA = 4
    private const val TEXTURES = 6

    /**
     * The empty pixels around every symbol, so that its edges stay clean when it is drawn smaller.
     */
    const val MARGIN = 1

    /**
     * Reads the symbols of objects, such as trees, rocks and ladders.
     *
     * @param cache An open cache.
     * @return The symbols by their id, which is [io.luna.game.model.def.GameObjectDefinition.getMapSymbol].
     */
    fun readSymbols(cache: Cache): List<Symbol> {
        val archive = Archive.decode(cache.getFile(0, MEDIA))
        val data = archive.getFileData("mapscene.dat")
        val index = archive.getFileData("index.dat")
        val palette = readPalette(data, index)
        val symbols = ArrayList<Symbol>()
        while (data.isReadable) {
            symbols += readSprite(data, index, palette)
        }
        return symbols
    }

    /**
     * Reads the palette of every texture.
     *
     * @param cache An open cache.
     * @param ids The ids of the textures.
     * @return The colours by the id of the texture, without the textures that the cache does not have.
     */
    internal fun readTexturePalettes(cache: Cache, ids: Set<Int>): Map<Int, IntArray> {
        val archive = Archive.decode(cache.getFile(0, TEXTURES))
        val palettes = HashMap<Int, IntArray>()
        for (id in ids) {
            val data = archive.getFileData("$id.dat")
            if (data.isReadable) {
                palettes[id] = readPalette(data, archive.getFileData("index.dat"))
            }
        }
        return palettes
    }

    /**
     * Reads the colours of a file of pictures as `0xRRGGBB`, and leaves the index at its first picture. The first colour is
     * see-through.
     */
    private fun readPalette(data: ByteBuf, index: ByteBuf): IntArray {
        index.readerIndex(data.readUnsignedShort())
        // The size of the box that the pictures stand in.
        index.skipBytes(2 * Short.SIZE_BYTES)
        val palette = IntArray(index.readUnsignedByte().toInt())
        for (colour in 1 until palette.size) {
            palette[colour] = CacheUtils.readMedium(index)
        }
        return palette
    }

    /**
     * Reads the next picture of a file.
     */
    private fun readSprite(data: ByteBuf, index: ByteBuf, palette: IntArray): Symbol {
        val left = index.readUnsignedByte().toInt()
        val top = index.readUnsignedByte().toInt()
        val width = index.readUnsignedShort()
        val height = index.readUnsignedShort()
        val byColumn = index.readUnsignedByte().toInt() == 1
        val image = BufferedImage(width + MARGIN * 2, height + MARGIN * 2, BufferedImage.TYPE_INT_ARGB)
        for (place in 0 until width * height) {
            val x = if (byColumn) place / height else place % width
            val y = if (byColumn) place % height else place / width
            val colour = data.readUnsignedByte().toInt()
            if (colour != 0) {
                image.setRGB(MARGIN + x, MARGIN + y, 0xff shl 24 or palette[colour])
            }
        }
        return Symbol(image, left, top)
    }
}
