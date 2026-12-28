package engine.player.report

import api.bot.isRealBot
import api.predef.*
import engine.player.punishment.PunishmentHandler
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.util.StringUtils
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Takes the reports that players send, and shows them to developers. Everything here runs on the game thread, and the
 * file of [store] is read and written on the persistence worker.
 *
 * @author cbartram
 */
class PlayerReports(private val store: ReportStore) {

    companion object {

        /**
         * The reports of this server, in the folder that keeps the saves.
         */
        val INSTANCE = PlayerReports(ReportStore(Path.of("data", "game", "reports", "reports.jsonl")))

        /**
         * The rules of the report abuse screen, in its order.
         */
        val RULE_NAMES = listOf("Offensive language", "Item scamming", "Password scamming", "Bug abuse",
                                "Staff impersonation", "Account sharing or trading", "Macroing",
                                "Multiple logging in", "Encouraging rule breaking",
                                "Misuse of customer support", "Advertising a website", "Real world trading",
                                "Asking for personal details")

        /**
         * The time between two reports of one player, about anybody.
         */
        const val REPORTER_WAIT = 5_000L

        /**
         * The time between two reports of one player about the same other one.
         */
        const val SAME_TARGET_WAIT = 60_000L

        /**
         * The most reports one player can have saved in an hour, so that nobody can fill the file alone.
         */
        const val HOURLY_LIMIT = 20

        private const val HOUR = 3_600_000L

        /**
         * How long a mute from the report screen lasts, in hours.
         */
        const val MUTE_HOURS = 48L

        const val THANKS = "Thank you for submitting your abuse report."

        private const val PAGE_SIZE = 8
        private const val CHAT_WIDTH = 80
        private val TIME = DateTimeFormatter.ofPattern("MMM d HH:mm:ss").withZone(ZoneOffset.UTC)
    }

    /**
     * When each reporter last tried, by username hash.
     */
    private val tried = HashMap<Long, Long>()

    /**
     * When each reporter last reported each other player, by their username hashes.
     */
    private val reportedAt = HashMap<Pair<Long, Long>, Long>()

    /**
     * When the reports of the last hour were saved, by the username hash of the reporter.
     */
    private val saves = HashMap<Long, ArrayDeque<Long>>()

    /**
     * Takes a report of the player with the username hash [target], for the broken [rule] counting from zero.
     */
    fun submit(reporter: Player, target: Long, rule: Int, mute: Boolean, now: Long = System.currentTimeMillis()) {
        if (target == reporter.usernameHash) {
            reporter.sendMessage("You can't report yourself.")
            return
        }
        tried.values.removeIf { now - it >= REPORTER_WAIT }
        reportedAt.values.removeIf { now - it >= SAME_TARGET_WAIT }
        val pair = reporter.usernameHash to target
        if (pair in reportedAt) {
            reporter.sendMessage("You can only report the same player once a minute.")
            return
        }
        if (reporter.usernameHash in tried) {
            reporter.sendMessage("Please wait a few seconds before you send another report.")
            return
        }
        saves.values.forEach { times -> times.removeAll { now - it >= HOUR } }
        saves.values.removeIf { it.isEmpty() }
        if ((saves[reporter.usernameHash]?.size ?: 0) >= HOURLY_LIMIT) {
            reporter.sendMessage("You have sent too many reports. Please try again later.")
            return
        }
        tried[reporter.usernameHash] = now

        // What the reporter saw is taken now, since it only lasts a minute.
        val name = StringUtils.decodeFromBase37(target)
        val heard = reporter.heardChat
        val publicLines = heard?.from(target, false, now).orEmpty().map { ReportedLine(it.time(), it.text()) }
        val privateLines = heard?.from(target, true, now).orEmpty().map { ReportedLine(it.time(), it.text()) }
        val report = PlayerReport(0, now, reporter.username, name, rule + 1,
                                  mute && reporter.rights >= RIGHTS_MOD, place(reporter.position), null,
                                  publicLines, privateLines)
        val online = world.getPlayer(name).orElse(null)
        if (online != null) {
            file(reporter, pair, report.copy(reportedPlace = place(online.position)), online.unmuteInstant)
            return
        }
        world.persistenceService.load(name).whenCompleteAsync({ data, error ->
            val heardThem = publicLines.isNotEmpty() || privateLines.isNotEmpty()
            when {
                data != null -> file(reporter, pair, report.copy(reportedPlace = data.position?.let(::place)),
                                     data.unmuteInstant)
                heardThem -> file(reporter, pair, report, null)
                error != null -> reporter.sendMessage("Your report could not be saved. Please try again later.")
                else -> reporter.sendMessage("There is no player called '$name'.")
            }
        }, gameService.gameExecutor)
    }

    private fun place(position: Position) = ReportPlace(position.x, position.y, position.z)

    /**
     * Saves [report]. A mute that was asked for is left out when the one that ends at [mutedUntil] lasts longer.
     */
    private fun file(reporter: Player, pair: Pair<Long, Long>, report: PlayerReport, mutedUntil: Instant?) {
        reportedAt[pair] = report.time
        saves.getOrPut(pair.first) { ArrayDeque() }.add(report.time)
        var saved = report
        world.persistenceService.execute { saved = store.add(report) }.whenCompleteAsync({ _, error ->
            if (error != null) {
                reportedAt.remove(pair)
                logger.error("A player report could not be saved.", error)
                reporter.sendMessage("Your report could not be saved. Please try again later.")
                return@whenCompleteAsync
            }
            reporter.sendMessage(THANKS)
            announce(saved)
            if (saved.muteAsked) {
                val until = Instant.now().plus(MUTE_HOURS, ChronoUnit.HOURS)
                if (mutedUntil != null && mutedUntil.isAfter(until)) {
                    reporter.sendMessage("${saved.reported} is already muted for longer than that.")
                } else {
                    PunishmentHandler.mute(reporter, saved.reported, until)
                }
            }
        }, gameService.gameExecutor)
    }

    private fun announce(report: PlayerReport) {
        val message = "Report ${report.id}: ${report.reporter} reported ${report.reported}. " +
                "Read it with ::report ${report.id}"
        for (player in world.players) {
            if (player.rights >= RIGHTS_DEV && !player.isRealBot()) {
                player.sendMessage(message)
            }
        }
    }

    /**
     * Lists a page of the reports, newest first, to [reader]. With a [name], only the reports of that player and by
     * that player are listed.
     */
    fun list(reader: Player, name: String?, page: Int) {
        read(reader) { all ->
            val reports = if (name == null) all else all.filter { it.reported == name || it.reporter == name }
            val pages = (reports.size + PAGE_SIZE - 1) / PAGE_SIZE
            if (reports.isEmpty()) {
                reader.sendMessage(if (name == null) "There are no reports." else "There are no reports of or by $name.")
            } else if (page !in 1..pages) {
                reader.sendMessage("There are $pages pages.")
            } else {
                reader.sendMessage("Reports, page $page of $pages, times in UTC:")
                for (report in reports.drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE)) {
                    reader.sendMessage("${report.id}. ${time(report.time)} ${report.reporter} on " +
                            "${report.reported}, rule ${report.rule}")
                }
            }
        }
    }

    /**
     * Shows one report with its lines to [reader].
     */
    fun show(reader: Player, id: Int) {
        read(reader) { all ->
            val report = all.firstOrNull { it.id == id }
            if (report == null) {
                reader.sendMessage("There is no report $id.")
                return@read
            }
            reader.sendMessage("Report $id, ${time(report.time)} UTC, by ${report.reporter}:")
            reader.sendMessage("${report.reported}, rule ${report.rule}: " +
                    (RULE_NAMES.getOrNull(report.rule - 1) ?: "unknown") +
                    if (report.muteAsked) " (mute asked)" else "")
            reader.sendMessage("Reporter at ${describe(report.reporterPlace)}, reported at " +
                    (report.reportedPlace?.let(::describe) ?: "an unknown place"))
            val lines = report.publicLines.map { it to "public" } + report.privateLines.map { it to "private" }
            if (lines.isEmpty()) {
                reader.sendMessage("The reporter saw no lines of theirs in the last minute.")
            }
            for ((line, kind) in lines.sortedBy { it.first.time }) {
                chatLines("${time(line.time).takeLast(8)} $kind: ${line.text}").forEach(reader::sendMessage)
            }
        }
    }

    /**
     * Splits [text], which players wrote, into chatbox messages. Every one begins with a mark and none ends with a
     * colon, so that the client cannot take one for a trade or duel request.
     */
    private fun chatLines(text: String): List<String> = text.chunked(CHAT_WIDTH).map {
        if (it.endsWith(':')) "> $it ." else "> $it"
    }

    private fun time(millis: Long) = TIME.format(Instant.ofEpochMilli(millis))

    private fun describe(place: ReportPlace) = "${place.x}, ${place.y}, ${place.z}"

    private fun read(reader: Player, show: (List<PlayerReport>) -> Unit) {
        var reports = emptyList<PlayerReport>()
        world.persistenceService.execute { reports = store.newest() }.whenCompleteAsync({ _, error ->
            if (error != null) {
                logger.error("The player reports could not be read.", error)
                reader.sendMessage("The reports could not be read.")
            } else {
                show(reports)
            }
        }, gameService.gameExecutor)
    }

    /**
     * Removes the reports that are too old from the file.
     */
    fun purge() {
        world.persistenceService.execute { store.purge() }.exceptionally {
            logger.error("Old player reports could not be removed.", it)
            null
        }
    }
}
