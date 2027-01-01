package engine.dungeon

import io.github.classgraph.ClassGraph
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
 * Runs [DungeonCheck] for every dungeon and prints what it finds. It fails when a dungeon has a finding, and when the
 * check does not notice something that [Broken] breaks on purpose. `./gradlew checkDungeons` starts it.
 *
 * @author cbartram
 */
fun main() {
    var code = 1
    try {
        var failures = 0
        DungeonWorld.context
        val npcs = DungeonCheck.npcSpawns()
        val items = DungeonCheck.itemSpawns()
        val named = DungeonCheck.namedTiles()
        fun walk(dungeon: Dungeon) = DungeonCheck(dungeon, npcs, items, named).also { it.run() }
        for (dungeon in Dungeons.ALL) {
            val findings = DungeonCheck(dungeon, npcs, items, named).run()
            println("${dungeon.name}: ${if (findings.isEmpty()) "ok" else "FAILED"}")
            findings.forEach { println("    $it") }
            failures += findings.size
        }
        val expected = mapOf(Broken.SPAWN to Check.NPC, Broken.LANDING to Check.WAY_IN, Broken.EDGE to Check.BLACK_GROUND)
        Broken.run(npcs, ::walk) { title, tile, dungeon, spawns, sabotage ->
            val check = expected.getValue(title)
            val found = DungeonCheck(dungeon, spawns, items, named).run(sabotage)
                .any { it.startsWith("$check ") && "${tile.x}, ${tile.y}, ${tile.z}" in it }
            println("$title: ${if (found) "noticed" else "FAILED, no finding of $check names $tile"}")
            if (!found) {
                failures++
            }
        }
        println("$failures failures in ${Dungeons.ALL.size} dungeons")
        code = if (failures == 0) 0 else 1
    } catch (failure: Throwable) {
        failure.printStackTrace()
    } finally {
        exitProcess(code)
    }
}
