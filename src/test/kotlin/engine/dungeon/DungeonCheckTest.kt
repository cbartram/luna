package engine.dungeon

import api.bot.webwalk.TestCache
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Walks through every dungeon of [Dungeons] on the installed cache, see [DungeonCheck]. A new dungeon needs no change
 * here: it is one file in `engine.dungeon.entries`.
 *
 * @author cbartram
 */
class DungeonCheckTest {

    companion object {

        /**
         * What the check wrote for each dungeon. It runs in a process of its own, because it loads every script and
         * the whole map, which other tests must not see. It runs once: a failure is kept and fails every test that
         * needs the report.
         */
        private val report: Map<String, List<String>> get() = result.getOrThrow()

        private val result by lazy { runCatching { runCheck() } }

        private fun runCheck(): Map<String, List<String>> {
            val output = Files.createTempFile("dungeons", ".txt")
            val log = Files.createTempFile("dungeons", ".log")
            val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
            val process = ProcessBuilder(java, "-Xmx2g", "-cp", System.getProperty("java.class.path"),
                "engine.dungeon.DungeonCheckMainKt", output.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start()
            val done = process.waitFor(10, TimeUnit.MINUTES)
            if (!done) {
                process.destroyForcibly()
            }
            assertTrue(done && process.exitValue() == 0) {
                "The dungeon check did not finish:\n" + Files.readAllLines(log).takeLast(40).joinToString("\n")
            }
            val sections = LinkedHashMap<String, MutableList<String>>()
            var section = mutableListOf<String>()
            for (line in Files.readAllLines(output)) {
                if (line.startsWith("## ")) {
                    section = sections.getOrPut(line.removePrefix("## ")) { mutableListOf() }
                } else {
                    section.add(line)
                }
            }
            Files.delete(output)
            Files.delete(log)
            return sections
        }
    }

    @Test
    fun everyEntryIsFound() {
        val files = Files.list(Path.of("src/test/kotlin/engine/dungeon/entries")).use { entries ->
            entries.map { it.fileName.toString().removeSuffix(".kt") }.sorted().toList()
        }
        assertEquals(files, Dungeons.ALL.map { it.javaClass.simpleName }.sorted(),
            "Each file of entries holds one dungeon object of the same name, in engine.dungeon.entries.")
        assertTrue(files.containsAll(listOf("ScurriusLair", "IorwerthDungeon", "SlepeSanctuary", "TaverleyDungeon",
            "VarrockSewers")))
    }

    @TestFactory
    fun everyDungeonCanBeWalked(): List<DynamicTest> {
        TestCache.require377()
        return Dungeons.ALL.map { dungeon ->
            DynamicTest.dynamicTest(dungeon.name) {
                assertEquals(emptyList<String>(), report.getValue(dungeon.name)) {
                    "${dungeon.name}:\n" + report.getValue(dungeon.name).joinToString("\n")
                }
            }
        }
    }

    @TestFactory
    fun somethingBrokenIsNamedByItsTile(): List<DynamicTest> {
        TestCache.require377()
        return listOf(Broken.SPAWN to Check.NPC, Broken.LANDING to Check.WAY_IN, Broken.EDGE to Check.BLACK_GROUND)
            .map { (title, check) ->
                DynamicTest.dynamicTest(title) {
                    val lines = report.getValue(title)
                    val tile = lines.first().removePrefix("tile ")
                    assertTrue(lines.drop(1).any { it.startsWith("$check ") && tile in it }) {
                        "Expected a finding of $check that names $tile:\n" + lines.drop(1).joinToString("\n")
                    }
                }
            }
    }
}
