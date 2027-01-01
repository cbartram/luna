package game.bot.scripts.combat.arena.bench

import api.bot.action.PkSkillTuning
import game.bot.scripts.combat.CombatBotScript
import game.bot.scripts.combat.arena.PkArena
import game.bot.scripts.combat.arena.PkBracket
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * Plays many fights between two kinds of fighter with the same levels and gear, and prints who won how often.
 *
 * Each bracket is a test class of its own, so that Gradle runs them side by side.
 *
 * @author cbartram
 */
internal abstract class PkBench(private val bracket: PkBracket) {

    /**
     * One fight that goes on in one of the rings.
     */
    private class Duel(val better: Bot, val worse: Bot, val scripts: List<CombatBotScript>, val ring: Position,
                       val kit: Int) {
        var ticks = 0

        /**
         * Returns 1 if the better bot won, 0 if the other did, 0.5 if neither did, or `null` while they fight. Who leaves
         * the fight has lost it.
         */
        fun result(): Double? = when {
            !better.isAlive && !worse.isAlive -> 0.5
            !worse.isAlive || scripts[1].leavesPlayer -> 1.0
            !better.isAlive || scripts[0].leavesPlayer -> 0.0
            ticks >= LONGEST_FIGHT -> 0.5
            else -> null
        }
    }

    private class Tally {
        var fights = 0
        var wins = 0.0
        var draws = 0
        var ticks = 0L
        var deaths = 0
        val winsOfKit = DoubleArray(4)
        val fightsOfKit = IntArray(4)

        /**
         * The share of wins for each kit, in percent.
         */
        fun byKit(): String = fightsOfKit.indices.filter { fightsOfKit[it] > 0 }
            .joinToString("/") { (100 * winsOfKit[it] / fightsOfKit[it]).toInt().toString() }
    }

    @Test
    fun everyKindAgainstEveryOther() {
        val count = Integer.getInteger("pkBench", 0)
        tryOut(System.getProperty("pkTune").orEmpty())
        // The time to load the world is not part of the fights.
        PkArena.rings
        val start = System.nanoTime()
        val pairs = System.getProperty("pkPairs").orEmpty()
        val report = StringBuilder()
        for (better in Kind.entries.reversed()) for (worse in Kind.entries) {
            if (worse.ordinal >= better.ordinal) continue
            if (pairs.isNotEmpty() && "${better.name[0]}${worse.name[0]}" !in pairs) continue
            val skills = if (java.lang.Boolean.getBoolean("pkAreas")) Area.entries.associate { area ->
                "$better at $area" to BotPkSkill.load(BotPkSkill.uniform(PkSkillTuning.middleOf(worse)).save().apply {
                    addProperty(area.name, PkSkillTuning.middleOf(better))
                })
            } else mapOf(better.name to BotPkSkill.uniform(PkSkillTuning.middleOf(better)))
            for ((name, skill) in skills) {
                val tally = play(skill, BotPkSkill.uniform(PkSkillTuning.middleOf(worse)), count)
                report.append(String.format(Locale.US, "%n  %-8s %-10s beats %-10s %5.1f%%  by kit %s (%d fights, %d draws, %d deaths, %d ticks each)",
                    bracket.label, name.lowercase(), worse.name.lowercase(), 100 * tally.wins / tally.fights, tally.byKit(),
                    tally.fights, tally.draws, tally.deaths, tally.ticks / tally.fights))
            }
        }
        System.gc()
        val memory = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } shr 20
        println("PKBENCH$report\n  ${bracket.label} took ${(System.nanoTime() - start) / 1_000_000_000} s, ${PkArena.world.players.size()} players left, $memory MB")
    }

    /**
     * Replaces curves of [PkSkillTuning] for this run, written as `RIGHT=0.5,0.67,0.8,0.9;FORESIGHT=0,0.25,0.8,1`.
     */
    private fun tryOut(changes: String) {
        for (change in changes.split(';').filter { it.isNotBlank() }) {
            val (name, values) = change.split('=')
            val curve = PkSkillTuning::class.java.getDeclaredField(name.trim()).apply { isAccessible = true }.get(null)
            listOf("lackluster", "ordinary", "good", "master").zip(values.split(',')) { kind, value ->
                curve.javaClass.getDeclaredField(kind).apply { isAccessible = true }.setDouble(curve, value.toDouble())
            }
        }
    }

    private fun play(better: BotPkSkill, worse: BotPkSkill, count: Int): Tally {
        val tally = Tally()
        val free = ArrayDeque(PkArena.rings)
        val duels = ArrayList<Duel>()
        var started = 0
        while (tally.fights < count) {
            while (started < count && free.isNotEmpty()) duels += start(better, worse, free.removeFirst(), started++)
            PkArena.tick()
            val ended = duels.iterator()
            for (duel in ended) {
                duel.ticks++
                val result = duel.result() ?: continue
                tally.fights++
                tally.wins += result
                tally.winsOfKit[duel.kit] += result
                tally.fightsOfKit[duel.kit]++
                tally.ticks += duel.ticks
                if (result == 0.5) tally.draws++
                if (!duel.better.isAlive || !duel.worse.isAlive) tally.deaths++
                PkArena.leave(duel.better, duel.worse)
                free.addLast(duel.ring)
                ended.remove()
            }
        }
        return tally
    }

    private fun start(better: BotPkSkill, worse: BotPkSkill, ring: Position, number: Int): Duel {
        // Both have the same levels and gear, and each of the two kits of a bracket is played as often.
        val kit = bracket.kits[number / 4 % bracket.kits.size]
        // Each fighter has a skill of its own, because it learns in its fights.
        fun bot(skill: BotPkSkill, offset: Int) =
            PkArena.bot(kit, BotPkSkill.load(skill.save()), ring.translate(offset, 0))
        // Who is first in the list of players acts first in a tick, and that should not decide the fights.
        val first: Bot
        val second: Bot
        if (number % 2 == 0) {
            first = bot(better, 0)
            second = bot(worse, 3)
        } else {
            second = bot(worse, 0)
            first = bot(better, 3)
        }
        val scripts = if (number % 4 < 2) listOf(PkArena.fight(first, second), PkArena.fight(second, first))
            else listOf(PkArena.fight(second, first), PkArena.fight(first, second)).reversed()
        return Duel(first, second, scripts, ring, bracket.kits.indexOf(kit))
    }

    private companion object {
        private const val LONGEST_FIGHT = 1200
    }
}

internal class PkBenchLowTest : PkBench(PkBracket.LOW)
internal class PkBenchMiddleTest : PkBench(PkBracket.MIDDLE)
internal class PkBenchHighTest : PkBench(PkBracket.HIGH)
internal class PkBenchTopTest : PkBench(PkBracket.TOP)
