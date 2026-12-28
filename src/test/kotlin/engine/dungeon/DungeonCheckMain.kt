package engine.dungeon

import io.github.classgraph.ClassGraph
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * The entries of all dungeons, found in [engine.dungeon.entries] by themselves.
 */
object Dungeons {

    fun named(name: String) = ALL.single { it.name == name }

    val ALL: List<Dungeon> by lazy {
        ClassGraph().enableClassInfo().acceptPackages("engine.dungeon.entries").scan().use { scan ->
            scan.getSubclasses(Dungeon::class.java.name).loadClasses(Dungeon::class.java)
                .map { it.getField("INSTANCE").get(null) as Dungeon }.sortedBy { it.name }
        }
    }
}

/**
 * Runs [DungeonCheck] for every dungeon in a process of its own, because it loads the whole server, and writes what it
 * finds to the file of the first argument. Each dungeon gets a line `## name` and one line for each finding.
 *
 * @author cbartram
 */
fun main(args: Array<String>) {
    var code = 1
    try {
        val report = StringBuilder()
        DungeonWorld.context
        val npcs = DungeonCheck.npcSpawns()
        val items = DungeonCheck.itemSpawns()
        val named = DungeonCheck.namedTiles()
        fun walk(dungeon: Dungeon) = DungeonCheck(dungeon, npcs, items, named).also { it.run() }
        for (dungeon in Dungeons.ALL) {
            val check = DungeonCheck(dungeon, npcs, items, named)
            report.appendLine("## ${dungeon.name}")
            check.run().forEach { report.appendLine(it) }
            if (args.size > 1) {
                println("=== ${dungeon.name}")
                check.explore()
            }
        }
        Files.writeString(Path.of(args[0]), report)
        Broken.run(npcs, ::walk) { title, tile, dungeon, spawns, sabotage ->
            report.appendLine("## $title").appendLine("tile ${tile.x}, ${tile.y}, ${tile.z}")
            DungeonCheck(dungeon, spawns, items, named).run(sabotage).forEach { report.appendLine(it) }
        }
        Files.writeString(Path.of(args[0]), report)
        code = 0
    } catch (failure: Throwable) {
        failure.printStackTrace()
    } finally {
        exitProcess(code)
    }
}
