package engine.dungeon

import io.luna.game.model.Position
import io.luna.game.model.chunk.Chunk
import io.luna.game.model.collision.CollisionMatrix

/**
 * Breaks one thing in a dungeon at a time, to show that [DungeonCheck] notices it. Each breaks another dungeon, because
 * the collision of the world stays broken.
 *
 * @author cbartram
 */
object Broken {

    /** The names of the sections of the report, one for each way of breaking. */
    const val SPAWN = "broken: a spawn in a wall"
    const val LANDING = "broken: a landing taken away"
    const val EDGE = "broken: an edge opened"

    /**
     * Sets the collision flags of a tile, to all sides shut or to none.
     */
    private fun flags(tile: Position, value: Int) {
        val matrix = DungeonWorld.context.world.chunks.load(tile).matrices[tile.z]
        val index = CollisionMatrix::class.java.getDeclaredMethod("indexOf", Int::class.java, Int::class.java)
            .apply { isAccessible = true }.invoke(matrix, tile.x % Chunk.SIZE, tile.y % Chunk.SIZE) as Int
        val array = CollisionMatrix::class.java.getDeclaredField("matrix").apply { isAccessible = true }
            .get(matrix) as IntArray
        array[index] = value
    }

    /**
     * Breaks and checks.
     *
     * @param walk Walks a dungeon that is not broken yet.
     * @param check Checks a broken dungeon and adds a section to the report: the title, the tile that the findings have to
     * name, and the findings.
     */
    fun run(npcs: List<Spawn>, walk: (Dungeon) -> DungeonCheck,
            check: (String, Position, Dungeon, List<Spawn>, () -> Unit) -> Unit) {
        val sewers = Dungeons.named("Varrock Sewers")
        val wall = walk(sewers).wall()
        val inSewers = npcs.first { spawn -> sewers.areas.any { it.contains(spawn.position) } }
        check(SPAWN, wall, sewers, npcs + Spawn(inSewers.id, wall)) {}

        val taverley = Dungeons.named("Taverley Dungeon")
        val landing = taverley.waysIn.first().landing
        check(LANDING, landing, taverley, npcs) { flags(landing, -1) }

        val slepe = Dungeons.named("Sisterhood Sanctuary")
        val black = walk(slepe).blackWall()
        check(EDGE, black, slepe, npcs) { flags(black, 0) }
    }
}
