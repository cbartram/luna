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
import api.predef.ext.*
import engine.bot.gear.BotGearPurpose
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.WarnedTiles
import game.combat.npcHooks.callisto.CallistoFight
import game.combat.npcHooks.callisto.CallistoStats
import game.combat.npcHooks.venenatis.Spindel
import game.combat.npcHooks.venenatis.Venenatis
import game.combat.npcHooks.venenatis.VenenatisFight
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
import java.util.WeakHashMap
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot fights Artio or Spindel alone, or Callisto or Venenatis with others, in the lair. It stays in the fight until she is dead, looks at the floor every
 * tick, steps off the tiles that are about to be hit, and protects itself against what she does next. It kills Spindel's spiderlings before it goes on with
 * her, since she hits harder while they live. With a bow or a spell it keeps away from a bear between its shots, whose bite
 * is what kills. Alone, it leaves the boss to a player who comes along.
 *
 * @property bot The bot in the fight.
 * @property target Which of them it is.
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
         * How far from a bear a bot wants to stand, in tiles from the edge of her body.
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
         * What a tile next to another fighter is worth less, since an orb hits both there.
         */
        private const val CROWDED = 8

        /**
         * The ticks between two spells of a group that are to hold the boss.
         */
        private const val HOLD_PAUSE = 8L

        /**
         * How many casts of Entangle a bot of a party packs, and the runes of one: nature, earth and water.
         */
        private const val HOLD_CASTS = 15
        private val HOLD_RUNES = mapOf(561 to 4, 557 to 5, 555 to 5)

        /**
         * The run energy under which a bot drinks, if it has a potion.
         */
        private const val LOW_ENERGY = 50.0

        private const val ARTIO_POTIONS = 4

        /**
         * Spindel and Venenatis take longest, and their webs and spiderlings drain prayer too.
         */
        private const val SPINDEL_POTIONS = 6

        private val ENERGY_POTIONS = listOf(3016, 3018, 3020, 3022, 3008, 3010, 3012, 3014)

        /**
         * The spells that hold, the longest first.
         */
        private val HOLDS = listOf(CombatSpell.ENTANGLE, CombatSpell.SNARE, CombatSpell.BIND)

        private val DIRECTIONS = Direction.ALL - Direction.NONE

        /**
         * Who of a group holds which boss, so that the others save their runes.
         */
        private val holders = WeakHashMap<Npc, Bot>()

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
         * Returns the tiles between [tile] and the body of a bear on [size] by [size] tiles whose south western one is
         * [bear].
         */
        fun gap(tile: Position, bear: Position, size: Int): Int {
            fun axis(value: Int, start: Int) = maxOf(start - value, value - (start + size - 1), 0)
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
         * @param size How many tiles the bear takes up in each direction.
         * @param others Where the other fighters stand, from whom the bot keeps a distance.
         * @param open Whether the way from a tile into a direction is open.
         */
        fun kitePath(from: Position, bear: Position, floor: Set<Position>, warned: Set<Position>, reach: Int,
                     budget: Int, size: Int, others: Collection<Position> = emptyList(),
                     open: (Position, Direction) -> Boolean): List<Position> {
            val now = gap(from, bear, size)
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
                    if (to == from || to in before || to !in floor || to in warned || gap(to, bear, size) < near) continue
                    before[to] = tile
                    next += to
                }
                edge = next
                for (tile in edge) {
                    val distance = gap(tile, bear, size)
                    if (distance <= now || distance !in KEEP..reach) continue
                    val room = (-ROOM..ROOM).sumOf { x ->
                        (-ROOM..ROOM).count { y ->
                            val behind = tile.translate(x, y)
                            behind in floor && behind !in warned && gap(behind, bear, size) > distance
                        }
                    }
                    // Steps beyond the budget cost shots.
                    val crowd = others.count { it.isWithinDistance(tile, 1) }
                    val score = 4 * minOf(distance, FAR) + room / 2 - step - 3 * maxOf(0, step - budget) - CROWDED * crowd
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
        BossTarget.CALLISTO -> setOf(ImportedNpcs.npc(6609))
        BossTarget.VENENATIS -> setOf(Venenatis.ID)
        else -> error("$target has no lair fight")
    }

    /**
     * The numbers of the boss if it is a bear, which a bot keeps away from.
     */
    private val bearStats: CallistoStats? = when (target) {
        BossTarget.ARTIO -> CallistoStats.ARTIO
        BossTarget.CALLISTO -> CallistoStats.CALLISTO
        else -> null
    }

    private val helpers: Set<Int> = when (target) {
        BossTarget.SPINDEL -> setOf(Spindel.SPIDERLING)
        BossTarget.VENENATIS -> setOf(Venenatis.SPIDERLING)
        else -> emptySet()
    }

    /**
     * Whether the boss spins webs.
     */
    private val spins = target == BossTarget.SPINDEL || target == BossTarget.VENENATIS

    private val potions = if (spins) SPINDEL_POTIONS else ARTIO_POTIONS

    private val watch = StrikeWatch(bot, { warned() }, { watches() }, walk = { goal, tiles ->
        setRunning(true)
        val path = BossDodge.route(bot.position, goal, tiles, BossDodge::isOpen)
        if (path.isEmpty()) bot.navigator.navigate(goal, false) else BossDodge.follow(bot, path)
    // A web stays for long, so a tile that was overlooked gets a second look there.
    }, noticesAfter = if (spins) 2 else Long.MAX_VALUE) { tiles ->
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
     * Whether the boss fights one player at a time. Several bots go to the others together, and players can join them.
     */
    private val alone = target.soloReadiness != null

    /**
     * Whether the bot fights with spells.
     */
    private var magic = false

    /**
     * The life of Artio in which the bot has cast its first hold at her.
     */
    private var heldLife = -1

    /**
     * The tick from which a bot of a group tries to hold the boss again.
     */
    private var holdsAt = 0L

    override val onlyBoss: Boolean get() = false

    override val answersBoss: Boolean get() = true

    override val recoversAlone: Boolean get() = true

    override fun canStart(loadout: CombatLoadout, purpose: BotGearPurpose): Boolean {
        magic = purpose == BotGearPurpose.MAGIC
        return true
    }

    override fun canHelp(loadout: CombatLoadout): Boolean = canContinue()

    /**
     * A bot that runs from a bear takes what run energy it owns.
     */
    override fun supplies(): List<Supply> =
        WildernessBossTrip.suppliesWith(potions) + if (!runs) emptyList()
            else listOf(Supplies.item(ENERGY_POTIONS, fill = 2, required = false, worn = false)) + holdRunes()

    /**
     * The runes that hold the bear. Each magic bot of a party packs them, since each may have to take over.
     */
    private fun holdRunes(): List<Supply> = if (alone || !magic) emptyList()
        else HOLD_RUNES.map { (id, amount) ->
            Supplies.item(id, fill = amount * HOLD_CASTS, required = false, worn = false)
        }

    override val restocks: Boolean get() = alone

    override val runs: Boolean get() = bearStats != null

    override val mayBoost: Boolean get() = !alone || WildernessBossTrip.sparesDoses(bot, potions)

    override fun canFightAgain(): Boolean =
        if (alone) WildernessBossTrip.enoughForAnother(bot, target, potions)
        else WildernessBossTrip.enoughForAnotherInParty(bot, target, potions)

    override fun canContinue(): Boolean =
        BossFood.carriedHealing(bot, target, !alone) > BossFood.reserveHealing(target, !alone) &&
            WildernessBossTrip.canPray(bot)

    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = npc.id in bosses || npc.id in helpers

    override fun answers(npc: Npc): Boolean = npc.id in bosses || npc.id in helpers

    override fun coverRetreat() {
        boss()?.let(::pray)
    }

    override fun coversLoot(): Boolean {
        if (boss() == null) return true
        coverRetreat()
        return !isHurt() && bot.position !in warned()
    }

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
            if (!alone) guard()
            // Without this the reflex to eat can take over while there is nobody to click.
            tactics.attend()
            if (alone) makeWay.due()
            val boss = boss() ?: return false
            if (target in BossReadiness.CRUSHED) VetionBotFight.takeCrushingStyle(bot)
            if (isTaken(boss)) {
                bot.combat.target = null
                return false
            }
            // Run energy is kept for the steps that get the bot away.
            if (runs) {
                if (!watch.isInDanger()) setRunning(false)
                if (bot.runEnergy <= LOW_ENERGY) bot.actionHandler.potions.drinkRunEnergy()
            }
            // A prayer is switched in the same tick as a bite is eaten or a step taken, and here each hit is a large one.
            if (!alone) pray(boss)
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
     * Whether [boss] fights a player who has taken her over. Where several fight her at once nobody does.
     */
    private fun isTaken(boss: Npc): Boolean = alone && boss.combat.target.let { it is Player && it !== bot }

    /**
     * Whether the floor is still watched for the bot. A bot that a player is after, or that fights back, is left alone.
     */
    internal fun watches(): Boolean = bot.world.currentTick - reactedAt <= WATCH_TICKS && bot.isAlive &&
        bot.position in target.zone.area && !isHunted() && bot.combat.target !is Player

    override fun makesWay(): Boolean = alone && makeWay.due()

    /**
     * Returns the style of what [boss] does to this bot next.
     */
    private fun styleOf(boss: Npc): CombatDamageType? = when (target) {
        // He throws at everybody, bites who is beside his target, and knocks back those around it.
        BossTarget.CALLISTO -> CallistoFight.styleAgainst(boss, bot)
        // She hits everybody at once, each of them by where they stand.
        BossTarget.VENENATIS -> VenenatisFight.styleAgainst(boss, bot)
        else -> MonsterStyles.usualStyle(boss)
    }

    /**
     * Returns the prayer against what [boss] does next.
     */
    private fun protection(boss: Npc): CombatPrayer? = when (styleOf(boss)) {
        CombatDamageType.MELEE -> CombatPrayer.PROTECT_FROM_MELEE
        CombatDamageType.RANGED -> CombatPrayer.PROTECT_FROM_MISSILES
        CombatDamageType.MAGIC -> CombatPrayer.PROTECT_FROM_MAGIC
        null -> null
    }

    /**
     * Whether [keepsGuard] is asked every tick.
     */
    private var guarding = false

    /**
     * Protects the bot while it is in the lair without fighting, such as on the way out past a boss who has come back. Other
     * bots have switched their prayers off by then, and she hits everybody at once.
     */
    private fun guard() {
        if (guarding) return
        guarding = true
        bot.world.schedule(1) { task ->
            if (!keepsGuard()) {
                guarding = false
                task.cancel()
            }
        }
    }

    /**
     * Prays against the boss in a tick in which the fight itself does not look after the bot. The prayers of a bot that
     * fights a player are left alone.
     *
     * @return `false` once the bot is out of the lair, where the prayers go off.
     */
    internal fun keepsGuard(): Boolean {
        if (!bot.isAlive || bot.state != EntityState.ACTIVE) return false
        val fightsPlayer = isHunted() || bot.combat.target is Player
        if (bot.position !in target.zone.area) {
            if (!fightsPlayer) bot.combat.prayers.deactivateAll()
            return false
        }
        if (bot.world.currentTick - reactedAt > 1 && !fightsPlayer) boss()?.let { pray(it) }
        return true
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
        BossFood.eat(bot, target, !alone)

    private fun isUrgent(): Boolean = watch.isInDanger() || isHurt()

    private fun isHurt(): Boolean = bot.health < bot.totalHealth * HURT &&
        BossFood.carriedHealing(bot, target, !alone) > 0

    private fun warned(): Set<Position> = WarnedTiles.near(bot.position, bot.world.currentTick)

    private fun boss(): Npc? = nearby { it.id in bosses && it.isAlive }.firstOrNull()

    private fun bear(): Npc? = if (bearStats != null) boss() else null

    private fun isBound(): Boolean = bot.status.isHeldBySpell() || bot.status.isStunned()

    /**
     * Holds a bear with the first spell at it, which always works once, if the bot has the level and the runes.
     */
    private suspend fun holdHer(allowed: () -> Boolean): Boolean {
        if (!alone) return holdForParty()
        if (!magic || bot.combat.attackDelay > 0) return false
        val bear = bear() ?: return false
        if (bear.spawnCount == heldLife || bear.status.isHeldBySpell()) return false
        val policy = bot.combat.getDefaultAttack(bear).interactionPolicy
        if (HOLDS.none { bot.actionHandler.combat.selectAndUseSpell(it) }) return false
        heldLife = bear.spawnCount
        if (!bot.actionHandler.interactions.interact(3, bear, policy) { allowed() && !watch.isInDanger() }) return false
        waitFor(3.seconds) { bear.status.isHeldBySpell() || watch.isInDanger() || !allowed() }
        return true
    }

    /**
     * Lets one bot of a party hold the bear, again and again whenever it has broken free, since everybody shoots in peace
     * while it is held. The spell takes the place of the next attack of a bot that attacks without a break.
     */
    private fun holdForParty(): Boolean {
        if (!magic || bot.combat.attackDelay > 1) return false
        val bear = bear() ?: return false
        if (bear.status.isHeldBySpell() || !BossClick.isAttacking(bot, bear) || !isHolder(bear)) return false
        if (HOLDS.none { bot.actionHandler.combat.selectAndUseSpell(it) }) {
            // Somebody else with the level and the runes takes over.
            holders.remove(bear, bot)
            return false
        }
        holdsAt = bot.world.currentTick + HOLD_PAUSE
        return true
    }

    /**
     * Whether it is this bot's turn to hold [bear]. The first one of a group keeps the task until it is
     * gone or can't cast any more.
     */
    private fun isHolder(bear: Npc): Boolean {
        if (bot.world.currentTick < holdsAt) return false
        val holder = holders[bear]
        if (holder == null || !holder.isAlive || holder.state != EntityState.ACTIVE ||
            holder.position !in target.zone.area) holders[bear] = bot
        return holders[bear] === bot
    }

    private fun shouldStep(): Boolean {
        val bear = bear() ?: return false
        return bot.combat.getDefaultAttack(bear).interactionPolicy.distance >= KEEP &&
            wantsToStep(gap(bot.position, bear.position, bear.size()), bot.combat.attackDelay, bear.status.isHeldBySpell(), isBound())
    }

    /**
     * Runs from a bear while the weapon is not ready, if the bot fights it from afar.
     */
    private suspend fun keepAway(allowed: () -> Boolean): Boolean {
        if (!shouldStep()) return false
        val bear = bear() ?: return false
        val stats = bearStats ?: return false
        val reach = bot.combat.getDefaultAttack(bear).interactionPolicy.distance
        val floor = VetionTiles.floor(stats.den, bear.basePosition)
        setRunning(true)
        val budget = bot.combat.attackDelay * if (bot.walking.isRunning) 2 else 1
        val path = kitePath(bot.position, bear.position, floor, warned(), reach, budget, bear.size(),
                            if (stats.orbSplash > 0) players().map { it.position } else emptyList(), BossDodge::isOpen)
        val goal = path.lastOrNull() ?: return false
        bot.combat.target = null
        BossDodge.follow(bot, path)
        waitFor(3.seconds) {
            if (!alone) pray(bear)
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
