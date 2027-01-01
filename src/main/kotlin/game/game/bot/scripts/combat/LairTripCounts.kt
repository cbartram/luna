package game.bot.scripts.combat

import engine.controllers.WildernessLocatableController.levelAt
import game.content.wildernessLairs.WildernessLair
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import java.util.IdentityHashMap
import kotlin.time.Duration.Companion.minutes

/**
 * Counts how the trips of bots to the lairs of the Wilderness bosses end: how many met raiders, and how many bots died. A
 * trip begins in the lair and is over outside of the Wilderness.
 *
 * @author cbartram
 */
internal class LairTripCounts {

    private companion object {

        /** How close a raider has to come to count, in tiles. */
        private const val SIGHT = 15

        /** How often the counts are logged, if there were any trips. */
        private val REPORT = 10.minutes
    }

    private class Trip {
        var metPker = false
        var metClan = false
    }

    private val trips = IdentityHashMap<Bot, Trip>()
    private var finished = 0
    private var metPker = 0
    private var metClan = 0
    private var diedToPlayers = 0
    private var diedOtherwise = 0
    private var singles = 0
    private var clans = 0
    private var reportedAt = 0L

    var bossKills = 0

    /**
     * Notes that [raid] set out.
     */
    fun raided(raid: LairRaid) {
        if (raid.isClan) clans++ else singles++
    }

    /**
     * Notes the death of [victim], if it was on a trip.
     */
    fun died(victim: Player, source: Mob?) {
        val trip = trips.remove(victim) ?: return
        if (source is Player && source !== victim) diedToPlayers++ else diedOtherwise++
        finish(trip)
    }

    private fun finish(trip: Trip) {
        finished++
        if (trip.metPker) metPker++
        if (trip.metClan) metClan++
    }

    /**
     * Follows the trips of [players] and whom of [raids] they meet.
     *
     * @return All counts since the start, or `null` if it is not time for them.
     */
    fun review(players: Collection<Player>, raids: Collection<LairRaid>, now: Long): String? {
        for (bot in players) {
            if (bot is Bot && bot !in trips && WildernessLair.at(bot.position) != null && LairParty.targetOf(bot) != null) {
                trips[bot] = Trip()
            }
        }
        val over = trips.filterKeys { it.state != EntityState.ACTIVE || levelAt(it.position) <= 0 }
        for ((bot, trip) in over) {
            trips -= bot
            finish(trip)
        }
        for (raid in raids) for ((bot, trip) in trips) {
            if (raid.members.none { raid.isNear(it.position, bot.position, SIGHT) }) continue
            trip.metPker = true
            if (raid.isClan) trip.metClan = true
        }
        if (reportedAt == 0L) reportedAt = now
        if (finished == 0 || now - reportedAt < REPORT.inWholeMilliseconds) return null
        reportedAt = now
        return "Wilderness lairs trips=$finished metPker=$metPker metClan=$metClan diedToPlayers=$diedToPlayers " +
            "diedOtherwise=$diedOtherwise bossKills=$bossKills raids=${singles + clans} clanRaids=$clans"
    }
}
