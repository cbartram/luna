package engine.player.report

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ReportPlayerEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerReadyEvent
import io.luna.game.model.mob.PlayerCredentials
import kotlin.time.Duration.Companion.hours

fun usernameOf(text: String): String {
    val name = text.lowercase().trim()
    return PlayerCredentials.canonicalUsername(name).orElse(name)
}

on(ReportPlayerEvent::class) {
    PlayerReports.INSTANCE.submit(plr, name, rule, isMute)
}

// Old reports also go while nobody reports or reads.
on(ServerReadyEvent::class) {
    PlayerReports.INSTANCE.purge()
    world.schedule(24.hours, false) { PlayerReports.INSTANCE.purge() }
}

/**
 * Lists reports, newest first: `::reports [player] [page]`.
 */
cmd("reports", RIGHTS_DEV) {
    val page = args.lastOrNull()?.toIntOrNull()
    val words = if (page == null) args.size else args.size - 1
    val name = if (words == 0) null else usernameOf(args.take(words).joinToString(" "))
    PlayerReports.INSTANCE.list(plr, name, page ?: 1)
}

/**
 * Shows one report with its lines: `::report <number>`.
 */
cmd("report", RIGHTS_DEV) {
    val id = args.firstOrNull()?.toIntOrNull()
    if (id == null) {
        plr.sendMessage("Usage: ::report <number>, see ::reports")
    } else {
        PlayerReports.INSTANCE.show(plr, id)
    }
}
