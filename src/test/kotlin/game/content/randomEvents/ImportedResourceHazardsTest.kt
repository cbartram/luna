package game.content.randomEvents

import api.bot.webwalk.TestCache
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Checks that the trees and rocks of the imported areas turn into Ents and smoking rocks as the 377 ones do.
 *
 * @author cbartram
 */
class ImportedResourceHazardsTest {

    @Test
    fun oldAndImportedTreesAndRocksTurnAndComeBack() {
        TestCache.require377()
        val output = File.createTempFile("resource-hazards", ".log")
        try {
            val java = File(System.getProperty("java.home"), "bin/java").path
            val process = ProcessBuilder(java, "-Xmx2g", "-cp", System.getProperty("java.class.path"),
                                         "game.content.randomEvents.ImportedResourceHazards")
                .redirectErrorStream(true).redirectOutput(output).start()
            val finished = process.waitFor(3, TimeUnit.MINUTES)
            if (!finished) process.destroyForcibly().waitFor()
            val lines = output.readLines()
            assertTrue(finished && lines.any { it.endsWith(ImportedResourceHazards.DONE) },
                       lines.takeLast(40).joinToString("\n"))
            val problems = lines.filter { ImportedResourceHazards.PROBLEM in it }
            assertTrue(problems.isEmpty(), problems.joinToString("\n"))
            for (kind in listOf("NORMAL", "OAK", "WILLOW", "YEW", "MAGIC", "IRON", "COAL")) {
                assertTrue(lines.any { it.startsWith("$kind: ") && !it.endsWith(" 0 imported") }, "no imported $kind")
            }
            println(lines.filter { " imported" in it }.joinToString("\n"))
        } finally {
            output.delete()
        }
    }
}
