package api.bot.action

import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import java.util.random.RandomGenerator
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Every number that decides how well bots fight players, in one place.
 *
 * A level runs from 0 to 1. A [Curve] gives a value for each of the four kinds of fighter, and levels between two kinds
 * get a value between theirs, so no two bots are quite alike. Change the numbers here, then run
 * `./gradlew pkBench` to see who wins how often.
 *
 * @author cbartram
 */
object PkSkillTuning {

    /**
     * A value for each kind of fighter, at the middle of its range of levels.
     */
    class Curve(private val lackluster: Double, private val ordinary: Double, private val good: Double,
                private val master: Double) {

        /**
         * Returns the value at [level]. Below the middle of the lowest kind and above that of the highest it stays flat.
         */
        fun at(level: Double): Double {
            val values = doubleArrayOf(lackluster, ordinary, good, master)
            if (level <= MIDDLES.first()) return values.first()
            for (i in 1 until MIDDLES.size) {
                if (level <= MIDDLES[i]) {
                    val share = (level - MIDDLES[i - 1]) / (MIDDLES[i] - MIDDLES[i - 1])
                    return values[i - 1] + (values[i] - values[i - 1]) * share
                }
            }
            return values.last()
        }
    }

    // Who is how good.

    /**
     * The highest level of each kind, in the order of [Kind].
     */
    private val CEILINGS = doubleArrayOf(0.30, 0.60, 0.85, 1.0)
    private val MIDDLES = doubleArrayOf(0.15, 0.45, 0.725, 0.925)

    /**
     * The share of each kind among bots that hunt players, in every combat bracket.
     */
    private val HUNTER_SHARES = doubleArrayOf(0.30, 0.40, 0.22, 0.08)

    /**
     * The share of each kind among all other bots, which only defend themselves or their party.
     */
    private val OTHER_SHARES = doubleArrayOf(0.60, 0.37, 0.03, 0.0)

    /**
     * How often one area is one kind or two kinds away from the bot's overall kind, up or down.
     */
    private const val ONE_KIND_OFF = 0.30
    private const val TWO_KINDS_OFF = 0.10

    /**
     * What a bot without a saved skill counts as.
     */
    const val DEFAULT_TALENT = 0.45

    /**
     * The most a bot learns in an area over its life, and the fights after which it has learned about two thirds of it.
     */
    private const val MOST_LEARNED = 0.08
    private const val FIGHTS_TO_LEARN = 200.0

    /**
     * Draws an overall kind by its share.
     */
    @JvmStatic
    fun drawKind(hunter: Boolean, random: RandomGenerator): Kind {
        val shares = if (hunter) HUNTER_SHARES else OTHER_SHARES
        var roll = random.nextDouble()
        for (kind in Kind.entries) {
            roll -= shares[kind.ordinal]
            if (roll < 0) return kind
        }
        return Kind.entries.last { shares[it.ordinal] > 0 }
    }

    /**
     * Draws the kind of one area around the [overall] kind. Bots that do not hunt players are never masters of anything.
     */
    @JvmStatic
    fun drawAreaKind(overall: Kind, hunter: Boolean, random: RandomGenerator): Kind {
        val roll = random.nextDouble()
        val distance = if (roll < TWO_KINDS_OFF) 2 else if (roll < TWO_KINDS_OFF + ONE_KIND_OFF) 1 else 0
        val step = if (random.nextBoolean()) distance else -distance
        val best = if (hunter) Kind.MASTER else Kind.GOOD
        return Kind.entries[(overall.ordinal + step).coerceIn(0, best.ordinal)]
    }

    /**
     * Draws a talent inside the range of [kind]. One of a bot that does not hunt players stays so low that fights never
     * teach it to be a master.
     */
    @JvmStatic
    fun drawTalent(kind: Kind, hunter: Boolean, random: RandomGenerator): Double {
        val floor = if (kind.ordinal == 0) 0.0 else CEILINGS[kind.ordinal - 1]
        val ceiling = CEILINGS[kind.ordinal]
        val highest = if (hunter) ceiling else minOf(ceiling, CEILINGS[Kind.GOOD.ordinal] - MOST_LEARNED)
        return floor + (highest - floor) * random.nextDouble()
    }

    /**
     * Returns the level of a [talent] after [fights] fights. Learning slows down, and never makes up for talent.
     */
    @JvmStatic
    fun grown(talent: Double, fights: Int): Double =
        (talent + MOST_LEARNED * (1 - exp(-fights / FIGHTS_TO_LEARN))).coerceIn(0.0, 1.0)

    /**
     * Returns the kind a [level] belongs to.
     */
    @JvmStatic
    fun kindOf(level: Double): Kind = Kind.entries.first { level < CEILINGS[it.ordinal] || it == Kind.MASTER }

    /**
     * Returns the level in the middle of [kind], for the bench and for tests.
     */
    @JvmStatic
    fun middleOf(kind: Kind): Double = MIDDLES[kind.ordinal]

    // How fast, and how often right.

    /**
     * The fewest and the most ticks between seeing something and answering it.
     */
    private val FASTEST_REACTION = Curve(4.0, 3.0, 2.0, 1.0)
    private val SLOWEST_REACTION = Curve(6.0, 4.0, 3.0, 2.0)

    /**
     * How often a prayer or a style is the right one.
     */
    private val RIGHT = Curve(0.55, 0.70, 0.80, 0.88)

    /**
     * How often each thing that puts a bot under pressure costs it another tick, and by how much it lowers [RIGHT].
     */
    private val STRESS_TICK = Curve(0.60, 0.50, 0.35, 0.25)
    private val STRESS_ERROR = Curve(0.10, 0.08, 0.05, 0.03)

    /**
     * The health percent below which a bot is under pressure.
     */
    const val STRESS_HEALTH = 40

    /**
     * How many ticks a bot stays with a decision, right or wrong, before it thinks again about a fight that looks the same.
     */
    private val FEWEST_TICKS_SURE = Curve(14.0, 9.0, 6.0, 4.0)
    private val MOST_TICKS_SURE = Curve(24.0, 16.0, 10.0, 7.0)

    /**
     * Rolls the ticks a bot of [level] needs to answer something, with [stress] things on its mind.
     */
    fun reaction(level: Double, stress: Int, random: RandomGenerator): Int {
        val fastest = FASTEST_REACTION.at(level)
        val ticks = fastest + (SLOWEST_REACTION.at(level) - fastest) * random.nextDouble()
        val slip = (1..stress).count { random.nextDouble() < STRESS_TICK.at(level) }
        return (ticks.roundToInt() + slip).coerceAtLeast(1)
    }

    /**
     * Returns how often a decision of a bot of [level] is right, with [stress] things on its mind.
     */
    fun right(level: Double, stress: Int): Double =
        (RIGHT.at(level) - stress * STRESS_ERROR.at(level)).coerceIn(0.05, 0.95)

    /**
     * Rolls how long a bot of [level] stays with a decision.
     */
    fun ticksSure(level: Double, random: RandomGenerator): Int {
        val fewest = FEWEST_TICKS_SURE.at(level)
        return (fewest + (MOST_TICKS_SURE.at(level) - fewest) * random.nextDouble()).roundToInt()
    }

    /**
     * How often a bot that is wrong about its style, while it uses the best one, changes to a worse one.
     */
    const val NEEDLESS_SWITCH = 0.40

    /**
     * By how much the style in use counts as better than it is, because changing gear costs attacks.
     */
    const val SWITCH_GAIN = 1.15

    // Prayer.

    /**
     * How often a bot prays against the weapon it sees. Otherwise it waits for a hit and prays against that.
     */
    private val FORESIGHT = Curve(0.20, 0.42, 0.80, 1.0)

    fun foresight(level: Double): Double = FORESIGHT.at(level)

    /**
     * The level from which a bot uses Smite, Redemption and Retribution.
     */
    private const val TACTICAL_PRAYER = 0.60

    fun praysTactically(level: Double): Boolean = level >= TACTICAL_PRAYER

    // Eating.

    /**
     * How often a bot works out what can hit it next, for each meal. Otherwise it goes by the worst hit that it took from its
     * opponent so far, and eats once it has less health than somewhere between [LOWEST_MEAL] and [HIGHEST_MEAL] such hits.
     * A bot that works it out still keeps [MARGIN] such hits, which makes up for its own slow reaction.
     */
    private val CAREFUL = Curve(0.05, 0.40, 0.75, 0.95)
    private val LOWEST_MEAL = Curve(0.75, 1.1, 1.15, 1.2)
    private val HIGHEST_MEAL = Curve(2.6, 2.4, 2.1, 1.9)
    private val MARGIN = Curve(1.7, 1.6, 1.25, 1.0)

    /**
     * What a bot takes for the worst hit before it took one, as a share of its hitpoints.
     */
    private val UNKNOWN_HIT = Curve(0.30, 0.30, 0.30, 0.30)

    fun unknownHit(level: Double): Double = UNKNOWN_HIT.at(level)

    /**
     * The level from which a bot eats two kinds of food at once.
     */
    private const val COMBO_EATING = 0.60

    fun margin(level: Double): Double = MARGIN.at(level)

    fun careful(level: Double): Double = CAREFUL.at(level)

    /**
     * Rolls how many of the worst hits a bot of [level] that is not careful wants to survive before it eats next.
     */
    fun mealHits(level: Double, random: RandomGenerator): Double {
        val lowest = LOWEST_MEAL.at(level)
        return lowest + (HIGHEST_MEAL.at(level) - lowest) * random.nextDouble()
    }

    fun comboEats(level: Double): Boolean = level >= COMBO_EATING

    // Special attacks.

    /**
     * How often a bot plans to waste its special attack early in a fight, or to wait with it for too long.
     */
    private val WASTES_SPECIAL = Curve(0.40, 0.08, 0.03, 0.0)
    private val WAITS_TOO_LONG = Curve(0.30, 0.15, 0.04, 0.0)

    /**
     * How often a bot works out whether its special attack can kill. Otherwise it goes by the health bar alone.
     */
    private val JUDGES_KILL = Curve(0.0, 0.40, 0.85, 1.0)

    /**
     * The chance to kill from which a bot that works it out attacks.
     */
    private val KILL_CHANCE = Curve(0.10, 0.12, 0.16, 0.20)

    /**
     * The health percent of an opponent at which bots that go by the health bar attack: the usual range, and too late.
     */
    private const val LOWEST_SPECIAL = 25
    private const val HIGHEST_SPECIAL = 50
    private const val TOO_LATE = 12

    /**
     * What a bot plans to do with its special attack, chosen anew after each one.
     */
    enum class SpecialPlan { EARLY, HEALTH_BAR, TOO_LATE, KILL }

    fun specialPlan(level: Double, random: RandomGenerator): SpecialPlan {
        val roll = random.nextDouble()
        val early = WASTES_SPECIAL.at(level)
        return when {
            roll < early -> SpecialPlan.EARLY
            roll < early + WAITS_TOO_LONG.at(level) -> SpecialPlan.TOO_LATE
            random.nextDouble() < JUDGES_KILL.at(level) -> SpecialPlan.KILL
            else -> SpecialPlan.HEALTH_BAR
        }
    }

    fun killChance(level: Double): Double = KILL_CHANCE.at(level)

    /**
     * The level from which a bot combines special attacks: two in a row, or a hit followed at once by the granite maul.
     */
    private const val COMBINES = 0.60

    /**
     * The health percent of an opponent up to which a bot goes on with its combo.
     */
    const val COMBO_HEALTH = 60

    /**
     * What a second special attack counts that leaves the opponent time to eat.
     */
    const val SECOND_SPECIAL = 0.50

    /**
     * What the chance to kill that a bot asks for is multiplied with, while its opponent is held or changed its prayer.
     */
    const val OPENING = 0.60

    fun combines(level: Double): Boolean = level >= COMBINES

    /**
     * Rolls the health percent of an opponent at which [plan] uses the special attack.
     */
    fun specialHealth(plan: SpecialPlan, random: RandomGenerator): Int = when (plan) {
        SpecialPlan.EARLY -> 100
        SpecialPlan.TOO_LATE -> TOO_LATE
        else -> random.nextInt(LOWEST_SPECIAL, HIGHEST_SPECIAL + 1)
    }

    // Judgement.

    private const val COUNTS_MEALS = 0.60

    /**
     * How often a bot keeps its boosts up with potions, and for how many ticks it thinks of them or forgets them.
     */
    private val KEEPS_BOOSTS = Curve(0.50, 0.62, 0.90, 1.0)
    const val BOOST_TICKS = 100

    fun keepsBoosts(level: Double): Double = KEEPS_BOOSTS.at(level)

    /**
     * Whether a bot of [level] remembers that its opponent ate since the health bar last moved.
     */
    fun countsMeals(level: Double): Boolean = level >= COUNTS_MEALS

    // Freezing.

    /**
     * How often a bot thinks of holding its opponent when it has the time for it.
     */
    private val FREEZES = Curve(0.15, 0.30, 0.75, 0.95)

    /**
     * How often a bot knows that nothing holds its opponent for a moment after a spell ended.
     */
    private val KNOWS_IMMUNITY = Curve(0.10, 0.40, 0.85, 1.0)

    /**
     * The health percent below which a bot holds its opponent to get the time to eat.
     */
    const val FREEZE_TO_EAT = 55

    /**
     * The least chance to hit with which a bot tries a spell that holds.
     */
    const val FREEZE_ACCURACY = 0.30

    /**
     * How often a bot with a bow or spells uses the time to get out of reach of an opponent that is held.
     */
    private val KEEPS_DISTANCE = Curve(0.35, 0.55, 0.90, 1.0)

    fun keepsDistance(level: Double): Double = KEEPS_DISTANCE.at(level)

    fun freezes(level: Double): Double = FREEZES.at(level)

    fun knowsImmunity(level: Double): Double = KNOWS_IMMUNITY.at(level)

    // Gear.

    /**
     * How many pieces of gear a bot changes in one tick.
     */
    private val PIECES_PER_TICK = Curve(1.0, 1.6, 3.0, 5.0)

    /**
     * How often a bot forgets a piece of its other outfit.
     */
    private val FORGETS_PIECE = Curve(0.20, 0.08, 0.02, 0.0)

    /**
     * How often a bot shows another weapon between two attacks, so that its opponent prays against the wrong one.
     */
    private val FEINTS = Curve(0.0, 0.0, 0.0, 0.35)

    /**
     * Rolls how many pieces a bot of [level] changes in this tick.
     */
    fun piecesPerTick(level: Double, random: RandomGenerator): Int {
        val pieces = PIECES_PER_TICK.at(level)
        val whole = pieces.toInt()
        return whole + if (random.nextDouble() < pieces - whole) 1 else 0
    }

    fun forgetsPiece(level: Double): Double = FORGETS_PIECE.at(level)

    fun feints(level: Double): Double = FEINTS.at(level)

    // Risk.

    /**
     * What a player killer risks compared with the usual share of its wealth: a base, and what skill and confidence add.
     */
    private const val NERVE = 1.05
    private const val NERVE_OF_SKILL = 0.25
    private const val NERVE_OF_CONFIDENCE = 0.15

    /**
     * What each lost fight takes away from that, for how long, and how many count. It never goes below [LEAST_NERVE].
     */
    private const val NERVE_LOST = 0.15
    private const val LEAST_NERVE = 0.50
    const val MOST_LOSSES = 4
    const val LOSS_MEMORY_TICKS = 6_000L

    /**
     * Returns what the usual share of wealth is multiplied with.
     *
     * @param losses How many fights the bot lost lately.
     */
    fun nerve(skill: Double, confidence: Double, losses: Int): Double {
        val bold = NERVE + NERVE_OF_SKILL * skill + NERVE_OF_CONFIDENCE * confidence.coerceIn(0.0, 1.0)
        return (bold - NERVE_LOST * losses.coerceAtMost(MOST_LOSSES)).coerceAtLeast(LEAST_NERVE)
    }
}
