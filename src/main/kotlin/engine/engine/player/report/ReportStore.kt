package engine.player.report

import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/**
 * A line that the reported player sent.
 *
 * @author cbartram
 */
data class ReportedLine(val time: Long, val text: String)

/**
 * Where a player stood.
 *
 * @author cbartram
 */
data class ReportPlace(val x: Int, val y: Int, val z: Int)

/**
 * One saved report. [rule] is the number on the report abuse screen. [reportedPlace] is absent when it is unknown.
 *
 * @author cbartram
 */
data class PlayerReport(val id: Int,
                        val time: Long,
                        val reporter: String,
                        val reported: String,
                        val rule: Int,
                        val muteAsked: Boolean,
                        val reporterPlace: ReportPlace,
                        val reportedPlace: ReportPlace?,
                        val publicLines: List<ReportedLine>,
                        val privateLines: List<ReportedLine>)

/**
 * The file of reports, one JSON object on each line, oldest first. Reports older than [maxAge] milliseconds are
 * removed, and the oldest ones make room when the file would pass [maxBytes]. It is not thread safe: the server only
 * uses it on the persistence worker.
 *
 * @author cbartram
 */
class ReportStore(private val file: Path,
                  private val maxBytes: Int = MAX_BYTES,
                  private val maxAge: Long = TimeUnit.DAYS.toMillis(90),
                  private val clock: () -> Long = System::currentTimeMillis) {

    companion object {

        /**
         * The largest the file grows.
         */
        const val MAX_BYTES = 2 * 1024 * 1024

        private val GSON = GsonBuilder().disableHtmlEscaping().create()
    }

    /**
     * Saves [report] under the next free number, and returns it with that number.
     */
    fun add(report: PlayerReport): PlayerReport {
        val saved = read()
        val numbered = report.copy(id = (saved.maxOfOrNull { it.id } ?: 0) + 1)
        write(current(saved) + numbered)
        return numbered
    }

    /**
     * Returns the reports, newest first.
     */
    fun newest(): List<PlayerReport> {
        purge()
        return read().asReversed()
    }

    /**
     * Removes the reports that are too old.
     */
    fun purge() {
        val saved = read()
        val current = current(saved)
        if (current.size != saved.size) {
            write(current)
        }
    }

    private fun current(reports: List<PlayerReport>) = reports.filter { clock() - it.time <= maxAge }

    private fun read(): List<PlayerReport> {
        if (!Files.exists(file)) {
            return emptyList()
        }
        // Bytes that are not UTF-8 spoil only their own line.
        return String(Files.readAllBytes(file), Charsets.UTF_8).lineSequence().mapNotNull(::parse).toList()
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun parse(line: String): PlayerReport? {
        val report = try {
            GSON.fromJson(line, PlayerReport::class.java)
        } catch (e: JsonParseException) {
            null
        }
        // Gson leaves missing fields null whatever their type says.
        return report?.takeIf {
            it.reporter != null && it.reported != null && it.reporterPlace != null && it.publicLines != null &&
                    it.privateLines != null
        }
    }

    private fun write(reports: List<PlayerReport>) {
        val lines = reports.map { GSON.toJson(it) + "\n" }
        var bytes = lines.sumOf { it.toByteArray().size }
        var first = 0
        while (bytes > maxBytes && first < lines.size - 1) {
            bytes -= lines[first++].toByteArray().size
        }
        Files.createDirectories(file.toAbsolutePath().parent)
        val temporary = file.resolveSibling("${file.fileName}.tmp")
        Files.writeString(temporary, lines.subList(first, lines.size).joinToString(""))
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
