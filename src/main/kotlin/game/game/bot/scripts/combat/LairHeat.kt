package game.bot.scripts.combat

import game.content.wildernessLairs.WildernessLair
import java.util.EnumMap
import kotlin.math.pow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * How much each Wilderness lair attracts player killers, from 0 to [MOST]. Boss kills, large drops and the players inside
 * heat a lair up. It cools down with time and after a raid.
 *
 * @author cbartram
 */
internal class LairHeat {

    companion object {

        /** The heat of a lair that everybody talks about. */
        const val MOST = 100.0

        /** What a kill of the boss adds. */
        const val KILL = 10.0

        /** What each player inside adds in a minute. */
        const val VISITOR_PER_MINUTE = 1.0

        /** The value from which a drop is a large one, and what it adds. */
        const val LARGE_DROP = 250_000L
        const val DROP = 25.0

        /** How long it takes until half of the heat is gone. */
        val HALF_LIFE = 20.minutes

        /** The part of the heat that is left after a raid. */
        const val AFTER_RAID = 0.25
    }

    private class State {
        var heat = 0.0
        var at = 0L
        var killsSinceRaid = 0
        var quietUntil = 0L
    }

    private val states = EnumMap<WildernessLair, State>(WildernessLair::class.java)

    private fun state(lair: WildernessLair) = states.getOrPut(lair) { State() }

    /**
     * The heat of [lair] at [now], in milliseconds.
     */
    fun of(lair: WildernessLair, now: Long): Double {
        val state = states[lair] ?: return 0.0
        val halves = (now - state.at).coerceAtLeast(0) / HALF_LIFE.inWholeMilliseconds.toDouble()
        return state.heat * 0.5.pow(halves)
    }

    private fun add(lair: WildernessLair, amount: Double, now: Long) {
        val heat = of(lair, now)
        state(lair).let {
            it.heat = (heat + amount).coerceAtMost(MOST)
            it.at = now
        }
    }

    /**
     * Notes that the boss of [lair] died.
     */
    fun killed(lair: WildernessLair, now: Long) {
        state(lair).killsSinceRaid++
        add(lair, KILL, now)
    }

    /**
     * Notes a drop in [lair] that is worth [value] coins.
     */
    fun dropped(lair: WildernessLair, value: Long, now: Long) {
        if (value >= LARGE_DROP) add(lair, DROP, now)
    }

    /**
     * Notes that [players] were in [lair] for [time].
     */
    fun visited(lair: WildernessLair, players: Int, time: Duration, now: Long) {
        if (players > 0) add(lair, players * VISITOR_PER_MINUTE * (time / 1.minutes), now)
    }

    /**
     * Whether a raid may go to [lair]: its boss died since the last one, and the pause after that is over.
     */
    fun allowsRaid(lair: WildernessLair, now: Long): Boolean =
        states[lair]?.let { it.killsSinceRaid > 0 && now >= it.quietUntil } == true

    /**
     * Cools [lair] down after a raid and keeps others away for [pause].
     */
    fun raided(lair: WildernessLair, pause: Duration, now: Long) {
        val heat = of(lair, now)
        state(lair).let {
            it.heat = heat * AFTER_RAID
            it.at = now
            it.killsSinceRaid = 0
        }
        rest(lair, pause, now)
    }

    /**
     * Keeps raids away from [lair] for [pause], which leaves its heat and its kills as they are.
     */
    fun rest(lair: WildernessLair, pause: Duration, now: Long) {
        state(lair).quietUntil = now + pause.inWholeMilliseconds
    }
}
