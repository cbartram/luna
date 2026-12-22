package api.bot.webwalk

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Checks that bots find a way into every imported area and out again.
 *
 * @author cbartram
 */
class NewAreaRoutesTest {

    @Test
    fun everyNewAreaCanBeReachedAndLeft() {
        TestCache.require377()
        val output = File.createTempFile("new-area-routes", ".log")
        try {
            val java = File(System.getProperty("java.home"), "bin/java").path
            val process = ProcessBuilder(java, "-Xmx2g", "-cp", System.getProperty("java.class.path"),
                                         "api.bot.webwalk.NewAreaRoutes")
                .redirectErrorStream(true).redirectOutput(output).start()
            val finished = process.waitFor(3, TimeUnit.MINUTES)
            if (!finished) process.destroyForcibly().waitFor()
            val lines = output.readLines()
            assertTrue(finished && lines.any { it.endsWith(NewAreaRoutes.DONE) }, lines.takeLast(40).joinToString("\n"))
            val problems = lines.filter { NewAreaRoutes.PROBLEM in it }
            assertTrue(problems.isEmpty(), problems.joinToString("\n"))
        } finally {
            output.delete()
        }
    }
}
