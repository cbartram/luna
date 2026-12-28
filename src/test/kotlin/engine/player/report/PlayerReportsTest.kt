package engine.player.report

import api.predef.*
import engine.bot.coordinator.skill.ScriptFixtures
import io.luna.game.model.Position
import io.luna.game.model.mob.HeardChat
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import io.luna.game.persistence.PlayerData
import io.luna.net.codec.ByteMessage
import io.luna.util.StringUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.reset
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * @author cbartram
 */
class PlayerReportsTest {

    @TempDir
    lateinit var folder: Path

    private lateinit var store: ReportStore
    private lateinit var reports: PlayerReports
    private lateinit var reporter: Player
    private val heard = HeardChat()
    private val now = System.currentTimeMillis()

    @BeforeEach
    fun setUp() {
        ScriptFixtures.initialize()
        val persistence = world.persistenceService
        val game = gameService
        reset(persistence)
        doAnswer { Executor { it.run() } }.`when`(game).gameExecutor
        doAnswer {
            (it.arguments[0] as Runnable).run()
            CompletableFuture.completedFuture<Void>(null)
        }.`when`(persistence).execute(any())
        // Only "bob" has a save.
        doAnswer {
            val data = if (it.arguments[0] == "bob") mock(PlayerData::class.java) else null
            CompletableFuture.completedFuture(data)
        }.`when`(persistence).load(anyString())

        doAnswer { CompletableFuture.completedFuture<Void>(null) }.`when`(persistence)
            .transform(anyString(), any())

        store = ReportStore(folder.resolve("reports.jsonl"))
        reports = PlayerReports(store)
        reporter = mock(Player::class.java)
        doAnswer { "alice" }.`when`(reporter).username
        doAnswer { hash("alice") }.`when`(reporter).usernameHash
        doAnswer { PlayerRights.PLAYER }.`when`(reporter).rights
        doAnswer { Position(3200, 3200) }.`when`(reporter).position
        doAnswer { heard }.`when`(reporter).heardChat
    }

    @AfterEach
    fun tearDown() {
        reset(world.persistenceService)
    }

    private fun hash(name: String) = StringUtils.encodeToBase37(name)

    private fun packed(text: String): ByteArray {
        val buffer = ByteMessage.raw()
        return try {
            StringUtils.packText(text, buffer)
            buffer.getBytes(buffer.content().readableBytes())
        } finally {
            buffer.releaseAll()
        }
    }

    @Test
    fun savesTheLinesOfTheReportedPlayerOnly() {
        heard.add(hash("bob"), false, packed("buying gf"), now)
        heard.add(hash("carl"), false, packed("hello"), now)
        heard.add(hash("carl"), true, packed("our secret"), now)
        heard.add(hash("bob"), true, packed("your password"), now)

        reports.submit(reporter, hash("bob"), 2, false, now)

        val report = store.newest().single()
        assertEquals("bob", report.reported)
        assertEquals(3, report.rule)
        assertEquals(listOf("buying gf"), report.publicLines.map { it.text.lowercase() })
        assertEquals(listOf("your password"), report.privateLines.map { it.text.lowercase() })
        verify(reporter).sendMessage(PlayerReports.THANKS)
    }

    @Test
    fun refusesUnknownNamesAndReportsOfOneself() {
        reports.submit(reporter, hash("nobody"), 0, false, now)
        reports.submit(reporter, hash("alice"), 0, false, now + 10_000)

        assertTrue(store.newest().isEmpty())
        verify(reporter).sendMessage("There is no player called 'nobody'.")
        verify(reporter).sendMessage("You can't report yourself.")
    }

    @Test
    fun savesOneReportOfAPlayerInAMinute() {
        reports.submit(reporter, hash("bob"), 0, false, now)
        reports.submit(reporter, hash("bob"), 1, false, now + 59_999)
        assertEquals(1, store.newest().size)

        reports.submit(reporter, hash("bob"), 1, false, now + 120_000)
        assertEquals(2, store.newest().size)
    }

    @Test
    fun aFloodOfNamesIsNotLookedUp() {
        repeat(100) { reports.submit(reporter, hash("name$it"), 0, false, now + it) }

        verify(world.persistenceService, times(1)).load(anyString())
    }

    @Test
    fun onePlayerCannotFillTheFile() {
        repeat(PlayerReports.HOURLY_LIMIT + 5) {
            heard.add(hash("name$it"), false, packed("hi"), now + it * 6_000L)
            reports.submit(reporter, hash("name$it"), 0, false, now + it * 6_000L)
        }

        assertEquals(PlayerReports.HOURLY_LIMIT, store.newest().size)
    }

    @Test
    fun aLineCannotPassForATradeRequest() {
        val line = "x".repeat(63) + "zezima:tradereq:"
        heard.add(hash("bob"), false, packed(line), now)
        reports.submit(reporter, hash("bob"), 0, false, now)

        reports.show(reporter, 1)

        val sent = mockingDetails(reporter).invocations.filter { it.method.name == "sendMessage" }
            .map { it.arguments[0].toString() }
        assertTrue(sent.any { it.contains("tradereq") })
        assertFalse(sent.any { it.endsWith(":") && it.contains("req") })
    }

    @Test
    fun theMuteOptionDoesNothingForAPlayer() {
        reports.submit(reporter, hash("bob"), 0, true, now)

        assertFalse(store.newest().single().muteAsked)
        // One load, to find the reported player. A mute would load them again.
        verify(world.persistenceService).load("bob")
        verify(world.persistenceService, never()).transform(anyString(), any())
    }

    @Test
    fun staffCanAskForAMute() {
        doAnswer { PlayerRights.MODERATOR }.`when`(reporter).rights

        reports.submit(reporter, hash("bob"), 0, true, now)

        assertTrue(store.newest().single().muteAsked)
        verify(world.persistenceService, times(2)).load("bob")
    }
}
