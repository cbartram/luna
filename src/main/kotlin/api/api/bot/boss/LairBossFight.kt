package api.bot.boss

import api.bot.Suspendable.waitFor
import api.bot.action.CombatLoadout
import api.bot.action.PvmTactics
import api.bot.action.eating.CarriedFood
import api.bot.action.prayer.MonsterStyles
import api.bot.bank.Supplies
import api.bot.bank.Supply
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotGearPurpose
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.WarnedTiles
import game.combat.npcHooks.callisto.CallistoStats
import game.combat.npcHooks.venenatis.Spindel
import game.combat.npcHooks.vetion.VetionTiles
import game.player.item.consume.food.Food.Companion.canEat
import game.player.item.consume.potion.Potion
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatRestriction
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot fights Artio or Spindel alone in the lair. It stays in the fight until she is dead, looks at the floor every
 * tick, steps off the tiles that are about to be hit, and protects itself against what she does next. It kills Spindel's spiderlings before it goes on with
 * her, since she hits harder while they live. With a bow or a spell it keeps away from Artio between its shots, whose bite
 * is what kills. It leaves the boss to a player who comes along.
 *
 * @property bot The bot in the fight.
 * @property target Which of the two it is.
 * @property players Gives the other players around the bot.
 * @property nearby Gives the NPCs around the bot that pass a test.
 * @author cbartram
 */
internal class LairBossFight(
    private val bot: Bot,
    private val target: BossTarget,
    private val players: () -> Collection<Player> = {
        world.locator.findPlayers(bot.position, SIGHT) { it !== bot && it.isAlive }.toList()
    },
    private val nearby: ((Npc) -> Boolean) -> Collection<Npc> = { test ->
        world.locator.findNpcs(bot.position, SIGHT, true) { test(it) }
    }) : BossFight {

    companion object {

        /**
         * How far away a bot looks for the boss and her helpers, in tiles, which is anywhere in the lair.
         */
        private const val SIGHT = 15

        /**
         * The share of its hitpoints below which a bot eats before anything else, except stepping aside.
         */
        private const val HURT = 0.6

        /**
         * How long the floor is watched after the last turn of the script in the fight, in ticks.
         */
        private const val WATCH_TICKS = 10

        /**
         * The most ticks that a bot stays in the fight before its script gets a turn, which ends a trip that ran out of
         * time on a boss that it can't get at.
         */
        private const val MOST_TICKS = 500

        /**
         * How far from Artio a bot wants to stand, in tiles from the edge of her body.
         */
        private const val KEEP = 4

        /**
         * The longest way that a bot runs to get there, which is enough to get around her out of a corner.
         */
        private const val KITE_STEPS = 9

        /**
         * How far around a tile a bot looks for floor that it can go on to.
         */
        private const val ROOM = 3

        /**
         * The distance beyond which another tile between the bot and the bear is worth little.
         */
        private const val FAR = 7

        /**
         * The run energy under which a bot drinks, if it has a potion.
         */
        private const val LOW_ENERGY = 50.0

        private const val ARTIO_POTIONS = 4

        /**
         * Spindel takes longest, and her web and spiderlings drain prayer too.
         */
        private const val SPINDEL_POTIONS = 6

        private val ENERGY_POTIONS = listOf(3016, 3018, 3020, 3022, 3008, 3010, 3012, 3014)

        private const val BEAR_SIZE = 3

        /**
         * The spells that hold, the longest first.
         */
        private val HOLDS = listOf(CombatSpell.ENTANGLE, CombatSpell.SNARE, CombatSpell.BIND)

        private val DIRECTIONS = Direction.ALL - Direction.NONE

        /**
         * Returns the nearest tile to [from] beside a boss on [size] by [size] tiles whose south western one is [boss]
         * that is not [warned] and that [isFloor], from which a melee fighter reaches him, or `null` if there is none.
         */
        fun standBeside(from: Position, boss: Position, size: Int, warned: Set<Position>,
                        isFloor: (Position) -> Boolean): Position? =
            (0 until size).flatMap { along ->
                listOf(boss.translate(along, size), boss.translate(size, along),
                       boss.translate(along, -1), boss.translate(-1, along))
            }.filter { it !in warned && isFloor(it) }.minByOrNull { it.computeLongestDistance(from) }

        /**
         * Returns the tiles between [tile] and the body of a bear on the south western tile [bear].
         */
        fun gap(tile: Position, bear: Position): Int {
            fun axis(value: Int, start: Int) = maxOf(start - value, value - (start + BEAR_SIZE - 1), 0)
            return maxOf(axis(tile.x, bear.x), axis(tile.y, bear.y))
        }

        /**
         * Whether a bot steps away now. It does so between two shots, when the bear is next to it or will be before the
         * next one. A held bear does not come closer, so the bot only steps away from one that is near.
         *
         * @param distance The tiles between the bot and the bear.
         * @param cooldown The ticks until the bot shoots again.
         * @param held Whether the bear is held.
         * @param bound Whether the bot can't walk.
         */
        fun wantsToStep(distance: Int, cooldown: Int, held: Boolean, bound: Boolean): Boolean =
            !bound && cooldown > 0 && if (held) distance < KEEP else distance <= cooldown + 1

        /**
         * Returns the tiles to run over from [from], one by one, or none to stay. The last one is farther from the bear
         * than [from], still within [reach] of her, and has floor behind it, so that the bot does not end up in a corner.
         * The way there goes around her body, over no warned tile and, unless the bot starts beside her, not past her.
         *
         * @param floor The tiles of the den that can be walked to.
         * @param budget How many tiles the bot covers before it shoots again.
         * @param open Whether the way from a tile into a direction is open.
         */
        fun kitePath(from: Position, bear: Position, floor: Set<Position>, warned: Set<Position>, reach: Int,
                     budget: Int, open: (Position, Direction) -> Boolean): List<Position> {
            val now = gap(from, bear)
            val near = minOf(now, 2)
            val before = HashMap<Position, Position>()
            var edge = listOf(from)
            var best: Position? = null
            var bestScore = Int.MIN_VALUE
            for (step in 1..KITE_STEPS) {
                val next = ArrayList<Position>()
                for (tile in edge) for (direction in DIRECTIONS) {
                    if (!open(tile, direction)) continue
                    val to = tile.translate(1, direction)
                    if (to == from || to in before || to !in floor || to in warned || gap(to, bear) < near) continue
                    before[to] = tile
                    next += to
                }
                edge = next
                for (tile in edge) {
                    val distance = gap(tile, bear)
                    if (distance <= now || distance !in KEEP..reach) continue
                    val room = (-ROOM..ROOM).sumOf { x ->
                        (-ROOM..ROOM).count { y ->
                            val behind = tile.translate(x, y)
                            behind in floor && behind !in warned && gap(behind, bear) > distance
                        }
                    }
                    // Steps beyond the budget cost shots.
                    val score = 4 * minOf(distance, FAR) + room / 2 - step - 3 * maxOf(0, step - budget)
                    if (room > 0 && score > bestScore) {
                        best = tile
                        bestScore = score
                    }
                }
            }
            val goal = best ?: return emptyList()
            return generateSequence(goal) { before[it] }.takeWhile { it != from }.toList().asReversed()
        }
    }

    private val bosses: Set<Int> = when (target) {
        BossTarget.ARTIO -> setOf(ImportedNpcs.npc(11992))
        BossTarget.SPINDEL -> setOf(Spindel.ID)
        else -> error("$target has no lair fight")
    }

    private val helpers: Set<Int> = if (target == BossTarget.SPINDEL) setOf(Spindel.SPIDERLING) else emptySet()

    private val potions = if (target == BossTarget.SPINDEL) SPINDEL_POTIONS else ARTIO_POTIONS

    private val watch = StrikeWatch(bot, { warned() }, { watches() }, walk = { goal, tiles ->
        setRunning(true)
        val path = BossDodge.route(bot.position, goal, tiles, BossDodge::isOpen)
        if (path.isEmpty()) bot.navigator.navigate(goal, false) else BossDodge.follow(bot, path)
    // The web of Spindel stays for long, so a tile that was overlooked gets a second look there.
    }, noticesAfter = if (target == BossTarget.SPINDEL) 2 else Long.MAX_VALUE) { tiles ->
        // A trap or a blow holds the bot where it is.
        if (isBound()) null else {
            val boss = boss()
            val reach = boss?.let { bot.combat.getDefaultAttack(it).interactionPolicy.distance } ?: 1
            BossDodge.refuge(bot.position, tiles, boss?.position, boss?.size() ?: 1, reach, BossDodge::isOpen)
        }
    }

    /**
     * Looks after food, boost prayers and special attacks. It holds no prayer points back, since the bot drinks only once
     * a dose fits.
     */
    private val tactics = PvmTactics(bot, boosts = { mayBoost }, stays = { true }, saves = { false })

    /**
     * The last tick on which the bot's script was in the fight.
     */
    private var reactedAt = 0L

    private val makeWay = LairMakeWay(bot, target, bosses + helpers)

    /**
     * Whether the bot fights with spells.
     */
    private var magic = false

    /**
     * The life of Artio in which the bot has cast its first hold at her.
     */
    private var heldLife = -1

    override val onlyBoss: Boolean get() = false

    override val answersBoss: Boolean get() = true

    override val recoversAlone: Boolean get() = true

    override fun canStart(loadout: CombatLoadout, purpose: BotGearPurpose): Boolean {
        magic = purpose == BotGearPurpose.MAGIC
        return true
    }

    override fun canHelp(loadout: CombatLoadout): Boolean = canContinue()

    /**
     * A bot that runs from Artio takes what run energy it owns.
     */
    override fun supplies(): List<Supply> =
        WildernessBossTrip.suppliesWith(potions) + if (!runs) emptyList()
            else listOf(Supplies.item(ENERGY_POTIONS, fill = 2, required = false, worn = false))

    override val restocks: Boolean get() = true

    override val runs: Boolean get() = target == BossTarget.ARTIO

    override val mayBoost: Boolean get() = WildernessBossTrip.sparesDoses(bot, potions)

    override fun canFightAgain(): Boolean = WildernessBossTrip.enoughForAnother(bot, target, potions)

    override fun canContinue(): Boolean =
        BossFood.carriedHealing(bot, target, false) > BossFood.reserveHealing(target, false) &&
            WildernessBossTrip.canPray(bot)

    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = npc.id in bosses || npc.id in helpers

    /**
     * Stays in the fight as long as it goes on, since every turn of the general script costs seconds. It gets its turn
     * when the boss is dead, when the supplies are used up, and when a player attacks the bot or takes the boss.
     */
    override suspend fun react(allowed: () -> Boolean): Boolean {
        val started = bot.world.currentTick
        while (allowed() && bot.state == EntityState.ACTIVE && bot.position in target.zone.area && canContinue() &&
            !isHunted()) {
            val tick = bot.world.currentTick
            if (tick - started >= MOST_TICKS) return true
            reactedAt = tick
            watch.start()
            // Without this the reflex to eat can take over while there is nobody to click.
            tactics.attend()
            makeWay.due()
            val boss = boss() ?: return false
            if (isTaken(boss)) {
                bot.combat.target = null
                return false
            }
            // Run energy is kept for the steps that get the bot away.
            if (runs) {
                if (!watch.isInDanger()) setRunning(false)
                if (bot.runEnergy <= LOW_ENERGY) bot.actionHandler.potions.drinkRunEnergy()
            }
            if (!watch.isInDanger() && !eatIfHurt()) {
                if (bot.combat.target != null && !tactics.check()) return false
                drink()
                // After the tactics, which can have misread what comes next.
                pray(boss)
                if (!holdHer(allowed) && !keepAway(allowed)) attack(nearestHelper() ?: boss, allowed)
            }
            // Each round takes a tick at least, also if nothing could be done.
            if (bot.world.currentTick == tick) waitFor(1.seconds) { bot.world.currentTick > tick }
        }
        return false
    }

    /**
     * Drinks a prayer potion as soon as a whole dose fits. Other bots wait longer, but they also switch prayers off before
     * they would drink, and here the prayers decide the fight.
     */
    private fun drink() {
        val level = bot.prayer.staticLevel
        bot.actionHandler.potions.drink(fighting = true, dragons = false,
            prayerBelow = level - Potion.prayerRestore(level) + 1, respectStyle = true)
    }

    /**
     * Whether a player is after the bot, which its script has an answer to.
     */
    private fun isHunted(): Boolean = players().any { it.combat.target === bot }

    /**
     * Whether [boss] fights a player who has taken her over.
     */
    private fun isTaken(boss: Npc): Boolean = boss.combat.target.let { it is Player && it !== bot }

    /**
     * Whether the floor is still watched for the bot. A bot that a player is after, or that fights back, is left alone.
     */
    internal fun watches(): Boolean = bot.world.currentTick - reactedAt <= WATCH_TICKS && bot.isAlive &&
        bot.position in target.zone.area && !isHunted() && bot.combat.target !is Player

    override fun makesWay(): Boolean = makeWay.due()

    /**
     * Returns the prayer against what [boss] does next.
     */
    private fun protection(boss: Npc): CombatPrayer? = when (MonsterStyles.usualStyle(boss)) {
        CombatDamageType.MELEE -> CombatPrayer.PROTECT_FROM_MELEE
        CombatDamageType.RANGED -> CombatPrayer.PROTECT_FROM_MISSILES
        CombatDamageType.MAGIC -> CombatPrayer.PROTECT_FROM_MAGIC
        null -> null
    }

    private fun pray(boss: Npc) {
        val prayer = protection(boss) ?: return
        if (bot.prayer.level > 0) bot.combat.prayers.activateIfOff(prayer)
    }

    /**
     * Starts to attack [foe], unless the bot does already, with a click that also walks the last tiles. A bot that fights
     * with its hands full of steel goes to a free tile beside her first, if a click could walk it over a warned one.
     */
    private suspend fun attack(foe: Npc, allowed: () -> Boolean) {
        if (BossClick.isAttacking(bot, foe) || !allowed()) return
        val reach = bot.combat.getDefaultAttack(foe).interactionPolicy.distance
        val tiles = warned()
        val size = foe.size()
        if (reach <= 1 && foe.position.computeFootprintDistance(bot.position, size, 1) > reach &&
            tiles.any { foe.position.computeFootprintDistance(it, size, 1) <= 1 }) {
            val stand = standBeside(bot.position, foe.position, size, tiles) {
                !world.collisionManager.isBlocked(it, false)
            } ?: return
            if (stand != bot.position) {
                val path = BossDodge.route(bot.position, stand, tiles, BossDodge::isOpen)
                if (path.isNotEmpty()) {
                    BossDodge.follow(bot, path)
                    return
                }
            }
        }
        BossClick.attack(bot, foe) { watch.isInDanger() }
    }

    /**
     * Eats if the bot is hurt. Until it can take the next bite it does something else, because a click waits for that.
     */
    private suspend fun eatIfHurt(): Boolean = isHurt() && CarriedFood.of(bot).any { bot.canEat(it.food) } &&
        BossFood.eat(bot, target, false)

    private fun isUrgent(): Boolean = watch.isInDanger() || isHurt()

    private fun isHurt(): Boolean = bot.health < bot.totalHealth * HURT &&
        BossFood.carriedHealing(bot, target, false) > 0

    private fun warned(): Set<Position> = WarnedTiles.near(bot.position, bot.world.currentTick)

    private fun boss(): Npc? = nearby { it.id in bosses && it.isAlive }.firstOrNull()

    private fun artio(): Npc? = if (target == BossTarget.ARTIO) boss() else null

    private fun isBound(): Boolean = bot.status.isHeldBySpell() || bot.status.isStunned()

    /**
     * Holds Artio with the first spell at her, which always works once, if the bot has the level and the runes.
     */
    private suspend fun holdHer(allowed: () -> Boolean): Boolean {
        if (!magic || bot.combat.attackDelay > 0) return false
        val bear = artio() ?: return false
        if (bear.spawnCount == heldLife || bear.status.isHeldBySpell()) return false
        val policy = bot.combat.getDefaultAttack(bear).interactionPolicy
        if (HOLDS.none { bot.actionHandler.combat.selectAndUseSpell(it) }) return false
        heldLife = bear.spawnCount
        if (!bot.actionHandler.interactions.interact(3, bear, policy) { allowed() && !watch.isInDanger() }) return false
        waitFor(3.seconds) { bear.status.isHeldBySpell() || watch.isInDanger() || !allowed() }
        return true
    }

    private fun shouldStep(): Boolean {
        val bear = artio() ?: return false
        return bot.combat.getDefaultAttack(bear).interactionPolicy.distance >= KEEP &&
            wantsToStep(gap(bot.position, bear.position), bot.combat.attackDelay, bear.status.isHeldBySpell(), isBound())
    }

    /**
     * Runs from Artio while the weapon is not ready, if the bot fights her from afar.
     */
    private suspend fun keepAway(allowed: () -> Boolean): Boolean {
        if (!shouldStep()) return false
        val bear = artio() ?: return false
        val reach = bot.combat.getDefaultAttack(bear).interactionPolicy.distance
        val floor = VetionTiles.floor(CallistoStats.ARTIO.den, bear.basePosition)
        setRunning(true)
        val budget = bot.combat.attackDelay * if (bot.walking.isRunning) 2 else 1
        val path = kitePath(bot.position, bear.position, floor, warned(), reach, budget, BossDodge::isOpen)
        val goal = path.lastOrNull() ?: return false
        bot.combat.target = null
        BossDodge.follow(bot, path)
        waitFor(3.seconds) {
            val done = bot.position == goal || bot.combat.attackDelay <= 0 || isBound() || !allowed() || isUrgent()
            if (!done && bot.walking.isEmpty) {
                BossDodge.follow(bot, BossDodge.route(bot.position, goal, warned(), BossDodge::isOpen))
            }
            done
        }
        setRunning(false)
        return true
    }

    private fun setRunning(running: Boolean) {
        val on = running && bot.runEnergy >= 1.0
        if (bot.walking.isRunning != on) bot.walking.isRunning = on
    }

    private fun nearestHelper(): Npc? {
        if (helpers.isEmpty()) return null
        // A spiderling only fights the player that Spindel fights.
        return nearby { it.id in helpers && it.isAlive && (it as? CombatRestriction)?.canFight(bot) != false }
            .minWithOrNull(compareBy({ it.combat.target !== bot }, { it.position.computeLongestDistance(bot.position) }))
    }
}
