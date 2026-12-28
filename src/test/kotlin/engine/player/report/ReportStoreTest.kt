package engine.player.report

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * @author cbartram
 */
class ReportStoreTest {

    @TempDir
    lateinit var folder: Path

    private var now = 1_000_000L

    private fun file() = folder.resolve("reports").resolve("reports.jsonl")

    private fun store(maxBytes: Int = ReportStore.MAX_BYTES) = ReportStore(file(), maxBytes, 1_000) { now }

    private fun report(reported: String = "bob", time: Long = now) =
        PlayerReport(0, time, "alice", reported, 2, false, ReportPlace(3222, 3218, 0), null,
                     listOf(ReportedLine(time, "give \"me\" your gp \\ now")), emptyList())

    @Test
    fun savedReportsAreReadByANewStoreNewestFirst() {
        store().add(report("bob"))
        store().add(report("carl"))

        val reports = store().newest()

        assertEquals(listOf("carl", "bob"), reports.map { it.reported })
        assertEquals(listOf(2, 1), reports.map { it.id })
        assertEquals(report("bob").copy(id = 1), reports[1])
    }

    @Test
    fun oldReportsAreRemovedFromTheFile() {
        store().add(report("bob"))
        now += 1_001
        store().purge()

        assertEquals("", Files.readString(file()))
    }

    @Test
    fun theOldestReportsMakeRoomWhenTheFileIsFull() {
        val store = store(maxBytes = 1_000)
        repeat(30) { store.add(report("name$it")) }

        assertTrue(Files.size(file()) <= 1_000)
        assertEquals("name29", store.newest().first().reported)
        assertEquals(30, store.newest().first().id)
    }

    @Test
    fun brokenLinesDoNotHideTheOthers() {
        store().add(report("bob"))
        Files.write(file(), Files.readAllBytes(file()) + "{\"id\":9}\n{\"id\":".toByteArray() + byteArrayOf(-1, 10))
        store().add(report("carl"))

        assertEquals(listOf("carl", "bob"), store().newest().map { it.reported })
    }
}
