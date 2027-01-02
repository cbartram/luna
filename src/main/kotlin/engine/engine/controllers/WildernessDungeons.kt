package engine.controllers

import io.luna.game.model.Locatable
import io.luna.game.model.Position

/** The y coordinate of the ditch's line moved 6,400 tiles north, where the dungeons begin to count levels. */
private const val FIRST_Y = 9920

/** The first x coordinate east of every Wilderness dungeon. */
private const val END_X = 54 * 64

/**
 * A dungeon of the Wilderness, as a block of whole map squares.
 *
 * Its level is [lowest] at [southY] and rises by one every [tilesPerLevel] tiles to the north. The default is the level
 * of the surface 6,400 tiles to the south.
 */
private class Dungeon(
    val squaresX: IntRange,
    val squaresY: IntRange,
    private val lowest: Int = 1,
    private val southY: Int = FIRST_Y,
    private val tilesPerLevel: Int = 8
) {
    fun levelAt(y: Int) = (y - southY) / tilesPerLevel + lowest
}

/** A dungeon that shows the same [level] on every tile. */
private fun flat(squareX: Int, squareY: Int, level: Int) =
    Dungeon(squareX..squareX, squareY..squareY, lowest = level, tilesPerLevel = Int.MAX_VALUE)

private val DUNGEONS = listOf(
    // The Edgeville Dungeon north of the ditch's line, and the blank square west of it.
    Dungeon(48..49, 155..156),
    Dungeon(47..47, 155..155),
    // The Wilderness Agility Course dungeon.
    Dungeon(46..46, 161..161),
    // The Lava Maze Dungeon.
    Dungeon(47..47, 160..160),
    // The Deep Wilderness Dungeon.
    Dungeon(47..47, 161..161),
    // Scorpia's cave.
    Dungeon(50..50, 161..161),
    // The Revenant Caves, levels 17 to 40.
    Dungeon(49..50, 157..159),
    // The Wilderness Slayer Cave, levels 17 to 32.
    Dungeon(52..53, 157..158),
    // The Wilderness God Wars Dungeon.
    flat(47, 158, 28),
    // Vet'ion's Rest.
    flat(51, 159, 35),
    // Silk Chasm, the den of Venenatis.
    flat(53, 159, 35),
    // The Web Chasm, the Skeletal Tomb and Hunter's End, the dens of Spindel, Calvar'ion and Artio.
    flat(25, 180, 29),
    flat(29, 180, 21),
    flat(27, 180, 21),
    // Callisto's Den.
    flat(52, 161, 40),
    // The Escape Caves between the dens, levels 30 to 42.
    Dungeon(52..52, 160..160, lowest = 30, southY = 160 * 64, tilesPerLevel = 5)
)

/**
 * The Wilderness below ground, listed by dungeon. A map square without an entry is not Wilderness. The lookup is a single
 * array read, because it runs for every step of every player and bot.
 *
 * @author cbartram
 */
internal object WildernessDungeons : Locatable {

    /** The dungeon of each map square west of [END_X], by region id. */
    private val squares = arrayOfNulls<Dungeon>((END_X / 64) * 256).also { squares ->
        for (dungeon in DUNGEONS) {
            for (x in dungeon.squaresX) {
                for (y in dungeon.squaresY) {
                    squares[x * 256 + y] = dungeon
                }
            }
        }
    }

    /**
     * @param position The position.
     * @return The Wilderness level of a dungeon at [position], or `0` outside the Wilderness dungeons.
     */
    fun levelAt(position: Position): Int {
        val x = position.x
        val y = position.y
        if (y < FIRST_Y || x >= END_X || y >= 256 * 64 || FeroxEnclave.inDungeon(position)) {
            return 0
        }
        return squares[(x / 64) * 256 + y / 64]?.levelAt(y) ?: 0
    }

    override fun contains(position: Position) = levelAt(position) > 0

    override fun abs(): Position = Position(3072, FIRST_Y)

    override fun getX(): Int = abs().x

    override fun getY(): Int = abs().y
}
