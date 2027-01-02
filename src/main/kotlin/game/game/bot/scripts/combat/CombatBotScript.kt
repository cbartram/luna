package game.bot.scripts.combat

import api.bot.action.BotCombatActionHandler
import api.bot.action.BotHomeTeleport
import api.bot.action.BotLootActionHandler
import api.bot.action.BotPotionActionHandler
import api.bot.action.BotPotionSupport
import api.bot.action.PkPotionUse
import api.bot.action.eating.CarriedFood
import api.bot.action.eating.ComboEating
import api.bot.action.eating.PkEating
import api.bot.action.PkCombatSwitcher
import api.bot.action.PkFightRecord
import api.bot.action.PkFightSkill
import api.bot.action.PkFightStats
import api.bot.action.PkFinisher
import api.bot.action.PkFreezing
import api.bot.action.PkNerve
import api.bot.action.PkRiskBudget
import api.bot.action.PkSkillTuning
import api.bot.action.PkSpecial
import api.bot.action.PkSpecialTiming
import api.bot.action.PkSpecialWeapons
import api.bot.action.PvmFight
import api.bot.action.PvmSpecial
import api.bot.action.prayer.PkProtection
import api.bot.action.prayer.PvmPrayer
import api.bot.action.prayer.PvpOverheadStrategy
import api.combat.death.PlayerDeathItems
import api.combat.specialAttack.SpecialAttackHandler
import api.bot.Suspendable.delay
import api.bot.Suspendable.waitFor
import api.drops.DropTableHandler
import api.drops.SimpleDropTable
import game.skill.mining.Pickaxe
import game.skill.woodcutting.cutTree.Axe
import io.luna.game.model.mob.bot.Bot
import api.bot.script.DynamicBotScript
import api.bot.script.ZonedBotScript
import api.bot.script.escapedFrom
import api.predef.*
import api.predef.ext.*
import engine.bot.speech.BotPkingSpeechPool
import engine.bot.speech.BotReactions
import engine.combat.prayer.CombatPrayer
import engine.controllers.Controllers.inWilderness
import game.player.item.consume.food.Food
import game.player.item.consume.food.Food.Companion.canEat
import game.player.item.consume.potion.Potion
import io.luna.Luna
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.brain.BotEmotion.EmotionType
import io.luna.game.model.mob.bot.brain.BotPersonalityManager.PersonalityTemplateType
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.combat.damage.CombatDamageType
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Handles active combat behaviour for a bot.
 *
 * This script is pushed when a bot has a specific combat focus. It keeps the bot attacking that focus, eats food,
 * drinks useful potions, activates prayers, attempts special attacks, and loots nearby valuable items when the target
 * is no longer valid.
 *
 * @param bot The bot controlled by this combat script.
 * @param focus The current combat target this bot should prioritize.
 * @param initialState The initial state of this combat script (if the bot should attack the focus or run from it).
 * @param pkSession Optional patrol owner whose hunting boundary applies to this fight, including reflex children.
 * @param targetAllowed Optional encounter guard, rechecked before attacks and suspendable equipment switches.
 * @param onCombatFinished Cleanup after final completion or termination; a combat pause retains encounter ownership.
 * @param lootOnVictory Whether to wait briefly for native death processing and attempt visible ground loot on victory.
 * @param allowPlayerRetargeting Whether a player fight may switch away from its original encounter target.
 * @author lare96
 */
class CombatBotScript @JvmOverloads constructor(bot: Bot, private var focus: Mob,
    private val initialState: InitialState = InitialState.ATTACK, private val pkSession: PkBotScript? = null,
    private val targetAllowed: () -> Boolean = { true }, private val onCombatFinished: () -> Unit = {},
    private val lootOnVictory: Boolean = false, private val allowPlayerRetargeting: Boolean = true) :
    DynamicBotScript(bot) {

    override val actionSafety = ActionSafety.COMBAT

    /**
     * One fight-owned switch controller retains decision timing across repeated attack and eating checks.
     */
    private val fightSkill = PkFightSkill(bot)
    private val protection = PkProtection(bot, fightSkill)
    private val eating = PkEating(bot, fightSkill)
    private val specialTiming = PkSpecialTiming(bot, fightSkill)
    private val freezing = PkFreezing(bot, fightSkill)
    private var record: PkFightRecord? = null
    private val pkSwitcher = PkCombatSwitcher(bot, handler, skill = fightSkill,
        acceptsTarget = { targetAllowed() && pkSession?.allowsPursuit(it) != false },
        acceptsPurpose = { pkSession?.allowsCombatPurpose(it) != false },
        ownsFight = { isRunning() && !isTerminated() && bot.scriptStack.current() === this && !starves() })
    private val combatPolicy = BotCombatActionHandler(bot, handler)
    private val pkRecovery = PkCombatRecovery(bot)
    private var finisherWeapon: Int? = null
    private var finisherArmedAt: Long? = null
    private var finisherExpiresAt = 0L
    private var finisherHealth = 0
    private var boosts = true
    private var boostsUntil = 0L
    private var nextFinisherAt = 0L
    private var acknowledgedExchange = false
    private var clanCall: Player? = null
    private var collectingVictoryLoot = false

    private val tacticalWithdrawal = if (bot.isBot && !bot.isConnectedPlayer) pkSession?.let { session ->
        PkTacticalWithdrawal(bot, combatPolicy, ::ownsTacticalTurn,
            allowsFight = { target -> target === focus && targetAllowed() && session.allowsPursuit(target) },
            allowsTile = session::allowsHuntingAt,
            keepsDistance = { fightSkill.roll(PkSkillTuning.keepsDistance(fightSkill.level(Area.FREEZING))) })
    } else null

    /**
     * Only player fights with a saved PK profile use carried mixed-style switching.
     */
    private val usesPkSwitching: Boolean get() = focus is Player && bot.preferences.pk != null

    /**
     * Keeps waiting during reaction windows, and abandons fights with no usable permitted discipline.
     */
    private suspend fun prepareAttack(): Boolean {
        if (!targetAllowed() || (!allowPlayerRetargeting && focus is Player &&
                !combatPolicy.canAttackPlayer(focus as Player))) {
            bot.combat.target = null
            stop()
            return false
        }
        if (focus is Player && pkSession?.allowsPursuit(focus as Player) == false) {
            bot.combat.target = null
            if (bot.navigator.currentTarget === focus) bot.navigator.cancel()
            bot.walking.clear()
            stop()
            return false
        }
        if (!focus.combat.isAttackable) {
            bot.combat.target = null
            running = true
            return false
        }
        if (usesPkSwitching) {
            val target = focus as Player
            // A spell that holds is on its way, and needs the gear that the bot wears.
            if (freezing.isCasting(target)) return true
            val weapon = chooseFinisher(target)
            return when (pkSwitcher.prepare(target, forcedMeleeWeapon = weapon)) {
                PkCombatSwitcher.Result.READY -> pkSwitcher.prepareSpell(focus as Player).also { ready ->
                    if (ready && weapon == null && freezing.cast(target)) record?.let { it.holds++ }
                }
                PkCombatSwitcher.Result.WAITING -> false
                PkCombatSwitcher.Result.UNAVAILABLE -> {
                    handler.combat.fleeCombat()
                    stop()
                    false
                }
            }
        }
        if (combatPolicy.prepareTrainingStyle()) return true
        bot.combat.target = null
        if (pkSession == null) {
            // Nothing the bot is wielding trains a skill its build wants, so it runs instead.
            running = true
        } else {
            stop()
        }
        return false
    }

    /**
     * An enumerated type representing the initial action this bot should perform.
     */
    enum class InitialState {
        ATTACK,
        RUN
    }

    companion object {

        /**
         * The weapons whose special attack is for gathering, and does nothing for a fight.
         */
        private val GATHERING_SPECIALS = setOf(Axe.DRAGON.id, Pickaxe.DRAGON.id)

        /**
         * The weapon a bot uses special attacks with against a player: the first such weapon it carries, or else the
         * [worn] one. Dragon axes and pickaxes are never picked.
         */
        internal fun playerSpecialWeapon(worn: Int?, carried: List<Int>, specials: Set<Int>): Int? {
            fun fights(id: Int) = id in specials && id !in GATHERING_SPECIALS
            return carried.firstOrNull(::fights) ?: worn?.takeIf(::fights)
        }

        /**
         * How long a fight may go on without any of the bot's attacks landing before the bot runs instead.
         */
        private const val STALLED_FIGHT_TICKS = 20

        /**
         * Allows initial equipment switches before abandoning a PK target that receives no attack attempts.
         */
        private const val STALLED_PK_FIGHT_TICKS = 50

        /**
         * The least run energy a bot needs to get away. Walking is no faster than an NPC's chase.
         */
        private const val MIN_RUN_ENERGY = 10.0

        /**
         * How long after the last hit, in seconds, a bot that ran stays away while its attacker still has it as its
         * target.
         */
        private const val MAX_KEEP_AWAY = 30L

        /**
         * How many new routes a running bot may plan with its attacker still close behind before it stops running.
         */
        private const val MAX_CAUGHT_UP = 8

        /**
         * How much health percent an opponent may win back before the bot gives up on finishing it.
         */
        private const val FINISHER_HEALTH_MARGIN = 20

        /**
         * The time until the next attack that a bot needs to show another weapon and take its own one back.
         */
        private const val FEINT_TICKS = 4

        /**
         * The health percent a bot wants to have before it plays tricks.
         */
        private const val FEINT_HEALTH = 60

        /**
         * The health percent at which a reckless bot (dumb and confident) with no food decides whether to leave.
         */
        private const val RECKLESS_LEAVE_HP = 10

        /**
         * The health percent at which an intelligent bot with no food leaves when it would drop nothing on death. It is
         * always nervous about its health from here down.
         */
        private const val SMART_LEAVE_HP = 35

        /**
         * How many health percent higher an intelligent bot with no food leaves when it would drop everything it owns.
         */
        private const val SMART_RISK_HP = 35

        /**
         * How long the bot runs from a player in the Wilderness before it looks back at whether it is getting away.
         */
        private val WILDERNESS_FLIGHT_LEG = 6.seconds

        /**
         * The share of its prayer points below which a bot fighting a player keeps only its cheapest prayers on.
         */
        private const val SAVE_PRAYER_SHARE = 0.15

        /**
         * The share of its prayer points a bot fighting a player needs again, after a restore, before it uses all its
         * prayers again.
         */
        private const val RESUME_PRAYER_SHARE = 0.30
    }

    /**
     * Cached special attack weapon id.
     *
     * A value of `null` means the script has not checked yet. A value of `-1` means the check already happened and no
     * special attack weapon was found.
     */
    private var specialWeapon: Int? = null

    /**
     * Fires special attacks at monsters, and remembers what to wield again after a switch for one.
     */
    private val special = PvmSpecial(bot)

    /**
     * The life of [focus] when it was given, for an NPC. A respawned NPC is the same object on its next life, and
     * this script does not follow it there.
     */
    private var focusSpawn = (focus as? Npc)?.spawnCount

    /**
     * Whether the bot is running from the fight instead of fighting.
     */
    private var running = false

    /**
     * Whether the bot gave up on the fight (none of its attacks were landing, or it was low with no food), so it won't
     * turn back to fight.
     */
    private var gaveUp = false

    /**
     * The tile the bot is running to, or `null` if it isn't on its way anywhere.
     */
    private var escapeTile: Position? = null

    /**
     * How many routes the bot has planned with its attacker still close behind it.
     */
    private var caughtUp = 0

    /**
     * The tick at which this script last started or resumed.
     */
    private var startedAt = 0L

    /**
     * Whether the bot feels greedy in this fight. Rolled once, since every emotion check rolls again.
     */
    private val greedy by lazy { bot.emotions.isFeeling(EmotionType.GREEDY) }

    /**
     * Whether a reckless bot leaves once it is nearly dead, rolled once on its intelligence.
     */
    private val recklessLeaves by lazy {
        rand(bot.personality.intelligence).also { if (!it) bot.log("Nearly dead with no food, fighting on.") }
    }

    /**
     * The health percent at which an intelligent bot with no food leaves: [SMART_LEAVE_HP], plus up to
     * [SMART_RISK_HP] more the bigger the share of its wealth it would drop on death. Dedicated PKers keep
     * the ordinary survival threshold without an extra retreat premium for their equipment's value.
     */
    private val riskLeaveHp by lazy {
        if (bot.preferences.isPker) SMART_LEAVE_HP else {
            val risk = PkRiskBudget.assess(bot, PlayerDeathItems.losesItems(bot, Luna.settings().game().betaMode()))
            val share = if (risk.wealth.signum() > 0) risk.deathLoss.toDouble() / risk.wealth.toDouble() else 0.0
            SMART_LEAVE_HP + (SMART_RISK_HP * share.coerceIn(0.0, 1.0)).roundToInt()
        }
    }

    /**
     * The least value the bot bothers to loot, which a prize must be worth. Worked out once, since greed lowers it at
     * random.
     */
    private val minimumLootValue by lazy { handler.loot.minimumLootValue() }

    /**
     * The opponent [hasPrize] last looked at.
     */
    private var prizeOwner: Mob? = null

    /**
     * The life of [prizeOwner], for an NPC.
     */
    private var prizeOwnerSpawn: Int? = null

    /**
     * Whether [prizeOwner] carries a prize.
     */
    private var prize = false

    /**
     * Where the bot was when this fight started.
     */
    private val attackedAt = bot.position

    /**
     * The Wilderness attacker this script already decided how to answer ([WildernessDefence.respond]).
     */
    private var answered: Player? = focus as? Player

    /**
     * Whether the bot is running from a player in the Wilderness, a leg at a time ([runFromPlayer]).
     */
    private var fleeingPlayer = false

    /**
     * The tick the bot started running from a player in the Wilderness.
     */
    private var flightStart = -1L

    /**
     * How many attacks the bot has taken while running from a player in the Wilderness, and the last one counted.
     */
    private var flightHits = 0
    private var lastFlightHit = -1L

    /**
     * Whether the bot, caught while running from a player in the Wilderness, already decided to keep running.
     */
    private var keepsRunning = false

    /**
     * The player the bot last ran from in the Wilderness.
     */
    private var chasedBy: Player? = null

    /**
     * Whether the bot is getting away without fighting back, because it is nearly dead or couldn't get away from its
     * attacker. The escape is remembered once.
     */
    private var keepingAway = false

    /**
     * Prays against monsters, the same way bots training on them do.
     */
    private val monsterPrayer = PvmPrayer(bot)

    /**
     * Fight-owned tactical overhead choices, sharing the native overhead slot with ordinary protection.
     */
    private val playerOverhead = PvpOverheadStrategy(bot, fightSkill)

    /**
     * Whether the bot has prayed against a monster in this fight.
     */
    private var prayedAgainstMonsters = false

    /**
     * Whether the bot, fighting a player, is down to its last prayer points and keeping only its cheapest prayers on.
     */
    private var savingPrayer = false

    override suspend fun init(resumed: Boolean): Boolean {
        startedAt = world.currentTick
        if (running) {
            // Whatever paused this script may have moved the bot or left its own walk in the queue.
            escapeTile = null
            return false
        }
        if (bot.personality.type == PersonalityTemplateType.SKILLER || !focus.combat.isAttackable) {
            // Skillers and targets without an Attack option require escape rather than a fight.
            running = true
            return false
        }
        when (initialState) {
            InitialState.ATTACK -> {
                // A resumed script may find its focus dead, or an NPC on its next life: nothing to attack then.
                if (focusAlive() && targetAllowed() && (allowPlayerRetargeting || focus !is Player ||
                        combatPolicy.canAttackPlayer(focus as Player))) {
                    bot.combat.attack(focus)
                }
                bot.speechStack.setDisableGeneral(true)
                if (!prepareAttack()) return isTerminated()
                if (!targetAllowed()) return true
                if (usesPkSwitching) armFinisher(focus as Player)
                bot.combat.attack(focus)
                delay(600.milliseconds)
            }

            InitialState.RUN -> running = true
        }

        return false
    }

    override suspend fun run(): Boolean {
        observeFight()
        if (running) {
            if (focus is Player && bot.combat.inCombat()) activatePlayerPrayer()
            return runAway()
        }
        if (answerWildernessAttacker()) return false
        if (lootPlayerVictory()) return true
        if (focus is Npc && WineTheftLesson.attempt(bot) {
                isRunning() && !running && targetAllowed() && focusAlive() && isActionSafe()
            }) return false
        if (usesPkSwitching) {
            reassessClanFocus()
            if (!focus.isAlive || !focus.isViewableFrom(bot)) return true
            if (stopStalledPkFight()) return !running
            val target = focus as Player
            if (tacticalWithdrawal?.createSpace(target) == true) {
                if (!ownsTacticalTurn()) return isTerminated()
                recoverAfterWithdrawal()
                if (!ownsTacticalTurn()) return isTerminated()
                if (!canResumeAfterWithdrawal(target)) return true
            } else {
                // While something holds the opponent, a bot out of its reach eats in peace.
                eatFood(retarget = false, spaced = target.look.isHeld)
                if (isTerminated()) return true
            }
            targetEnemy()
            if (isTerminated() || lootPlayerVictory() || !focus.isAlive) return true
            talk()
            drinkPotion()
            activatePrayer()
            if (!feint(target)) useSpecialAttack()
            delay(600.milliseconds)
            return isTerminated()
        }
        if (!combatPolicy.prepareTrainingStyle()) {
            bot.combat.target = null
            if (pkSession == null) {
                running = true
                return false
            }
            handler.combat.fleeCombat()
            return true
        }
        targetEnemy()
        delay(600.milliseconds, 1200.milliseconds)

        if (lootPlayerVictory()) return true
        if (!bot.combat.inCombat()) {
            return true
        }
        if (!running && pkSession == null && isStalled()) {
            bot.log("My attacks aren't landing, running from the fight.")
            gaveUp = true
            running = true
        }
        if (running) {
            return false
        }

        talk()
        eatFood()
        drinkPotion()
        activatePrayer()
        useSpecialAttack()

        delay(600.milliseconds, 1200.milliseconds)
        return false
    }

    override suspend fun finish() {
        // The reflex of a dead bot pauses this script, and by the time it goes on the bot is alive again.
        if (!isPaused() || !bot.isAlive) closeRecord()
        tacticalWithdrawal?.clearObservation()
        pkSwitcher.clearStyleConfirmation()
        // A fight that ends any other way than by completing still gives the main weapon back.
        if (!isPaused()) special.giveBack()
        clearFinisher()
        if (running) {
            bot.combat.isDisabled = false
        }
        if (!isPaused()) onCombatFinished()
        if (prayedAgainstMonsters && !isPaused()) monsterPrayer.leaveFight()
        if (!isPaused()) playerOverhead.leaveFight()
        bot.speechStack.clear()
        bot.speechStack.setDisableGeneral(false)
        if (usesPkSwitching && !isPaused()) {
            if (bot.combat.target === focus) bot.combat.target = null
            pkSwitcher.clear()
        }
    }

    override suspend fun completed() {
        special.giveBack()
    }

    /**
     * Keeps the record of the fight against the player the bot fights now.
     */
    private fun observeFight() {
        val opponent = focus as? Player
        if (record?.opponent !== opponent) {
            closeRecord()
            record = opponent?.let { PkFightRecord(bot, it) }
        }
        if (record?.observe() == true) specialTiming.used()
    }

    /**
     * Counts a finished fight and lets the bot learn from it.
     */
    private fun closeRecord() {
        val fight = record ?: return
        record = null
        fight.observe()
        if (!fight.isFight) return
        val skill = PkFightSkill.of(bot)
        skill.learn()
        if (fight.result() == PkFightRecord.Result.LOST) PkNerve.lost(bot)
        if (!bot.isEventBot) PkFightStats.live.add(bot.combatLevel, skill.kind(), fight)
        bot.log("Fight against ${fight.opponent.username} ${fight.result()} as ${skill.kind()}: ${fight.specials} special " +
            "attacks, ${fight.lowSpecials} at half health or less, ${fight.combos} in combos, ${fight.holds} holds, prayed right ${fight.prayed} of ${fight.attacks} times.")
    }

    /**
     * Whether the bot noticed that it has to eat before it changes the rest of its gear.
     */
    private fun starves(): Boolean = bot.healthPercent < PkCombatRecovery.SURVIVAL_HEALTH_PERCENT &&
        handler.inventory.hasAnyFood() && eating.wants(true)

    /**
     * Whether the bot is on its way out of a fight against a player.
     */
    internal var leavesPlayer = false
        private set

    /**
     * Whether this fight decides itself when to eat, so that no reflex does.
     */
    internal val eatsForItself: Boolean get() = focus is Player && pkSession != null && !running

    /**
     * Whether the bot, interrupted by its need to eat, has noticed that in time. Only fights against players ask for it.
     */
    internal fun noticesHunger(): Boolean = focus !is Player || eating.wants(bot.emotions.isNervousAboutHp)

    private fun ownsTacticalTurn(): Boolean =
        isRunning() && !isTerminated() && bot.scriptStack.current() === this && isActionSafe()

    private fun reassessClanFocus() {
        if (!allowPlayerRetargeting || lootOnVictory || !targetAllowed() || !ownsTacticalTurn()) return
        val old = focus as? Player ?: return
        val next = pkSession?.reassessClanFocus(old) ?: return
        clearFinisher()
        tacticalWithdrawal?.clearObservation()
        if (bot.combat.target === old) bot.combat.target = null
        if (bot.navigator.currentTarget === old) {
            bot.navigator.cancel()
            bot.walking.clear()
        }
        focus = next
        focusSpawn = null
        startedAt = world.currentTick
        acknowledgedExchange = false
        clanCall = next
    }

    private fun canResumeAfterWithdrawal(target: Player): Boolean =
        focus === target && targetAllowed() && pkSession?.allowsPursuit(target) == true &&
            bot.combat.lastCombatWith === target && (bot.combat.target == null || bot.combat.target === target) &&
            combatPolicy.canAttackWildernessPlayer(target)

    private suspend fun recoverAfterWithdrawal() {
        val combat = bot.combat
        val hold = combat.beginTacticalWithdrawal() ?: return
        try {
            eatFood(retarget = false, spaced = true)
        } finally {
            combat.finishTacticalWithdrawal(hold)
        }
    }

    /**
     * Attacks the current focus if it is still valid.
     *
     * In PvP, the bot has a small chance to switch to a nearby low-health player in multi-combat. When the focus can't
     * be fought but another mob is still fighting the bot, that mob becomes the focus. If the current focus is dead,
     * unreachable, out of view, or no longer valid for multi-combat, the bot looks for nearby loot instead.
     */
    private suspend fun targetEnemy() {
        val opponent = if (pkSession == null && allowPlayerRetargeting) combatPolicy.opponent() else null
        if (opponent != null && (opponent != focus || !focusAlive()) && opponent.isViewableFrom(bot) &&
            (!focusAlive() || !focus.isViewableFrom(bot) || !bot.combat.checkMultiCombat(focus))) {
            bot.log("Switching focus from $focus to $opponent.")
            focus = opponent
            focusSpawn = (opponent as? Npc)?.spawnCount
        }
        if (focusAlive() && focus.isViewableFrom(bot) && bot.combat.checkMultiCombat(focus)) {
            if (focus is Player && allowPlayerRetargeting && !usesPkSwitching && rand(1 of 5)) {
                val local = world.locator.findViewablePlayers(bot) {
                    bot.combat.checkMultiCombat(it) &&
                            it.look.healthPercent < 25 &&
                            it.isWithinDistance(bot, 10)
                }

                if (local.size > 0) {
                    focus = local.first()
                    focusSpawn = null
                }
            }

            if (!prepareAttack()) return
            // Equipping can suspend; do not initiate against a dead, vanished or newly contested target.
            if (!focus.isAlive || !focus.isViewableFrom(bot) || !bot.combat.checkMultiCombat(focus)) return
            if (usesPkSwitching && !combatPolicy.canAttackPlayer(focus as Player)) return
            if (usesPkSwitching) armFinisher(focus as Player)
            bot.combat.attack(focus)
            if (clanCall === focus) {
                BotPkingSpeechPool.exchange(bot, focus as Player, focusChanged = true)
                clanCall = null
                acknowledgedExchange = true
            }
            if (!usesPkSwitching) delay(1200.milliseconds, 3.seconds)
            return
        }

        if (!hasPlayerVictory()) lootItems()
    }

    /**
     * Whether [focus] is alive and, for an NPC, still on the life this script was given.
     */
    private fun focusAlive(): Boolean {
        val current = focus
        return current.isAlive && (current !is Npc || current.spawnCount == focusSpawn)
    }

    /**
     * Makes bots talk in a PKing context while the fight is ongoing.
     */
    private fun talk() {
        val opponent = focus as? Player ?: return
        if (acknowledgedExchange || !bot.inWilderness() || bot.combat.target !== opponent) return
        val hit = bot.combat.lastDamageReceived ?: return
        if (hit.attacker !== opponent || hit.rawAmount < 12 || bot.combat.lastCombatWith !== opponent) return
        acknowledgedExchange = true
        BotPkingSpeechPool.exchange(bot, opponent)
    }

    /**
     * Eats food when the bot is nervous about its health. PK sessions also account for incoming damage and space.
     *
     * A bot with no food leaves according to [leavesFight], or at the survival threshold in a PK session.
     */
    private suspend fun eatFood(retarget: Boolean = true, spaced: Boolean = false) {
        val opponent = focus as? Player
        if (pkSession != null && opponent != null) {
            if (bot.healthPercent > 75) eating.calmDown()
            if (bot.healthPercent > 75 || !isActionSafe()) return
            val incoming = pkRecovery.pressure(opponent)
            val emergency = bot.healthPercent < PkCombatRecovery.SURVIVAL_HEALTH_PERCENT
            val roomToEat = spaced && !world.collisionManager.reached(opponent, bot, PkCombatRecovery.attackReach(opponent))
            val needed = emergency || PkCombatRecovery.shouldEat(bot.health, bot.totalHealth, incoming, roomToEat)
            if (!eating.wants(needed, handler.inventory.hasAnyFood())) return
            val combines = ComboEating.skilledAgainstPlayers(bot)
            val food = CarriedFood.choose(ComboEating.choices(bot, CarriedFood.of(bot).filter { it.food.heal > 0 }, combines),
                bot.totalHealth - bot.health, emergency || incoming >= bot.health, careful = true)
            if (food == null) {
                if (emergency) {
                    activatePlayerPrayer()
                    fleePkFight()
                }
                return
            }
            if (!bot.canEat(food.food)) return
            if (!ComboEating.eat(bot, food, bot.health, combines)) return
            eating.ate()
            if (retarget) targetEnemy()
            return
        }

        val nervous = if (pkSession == null) bot.emotions.isNervousAboutHp
            else bot.healthPercent < PkCombatRecovery.SURVIVAL_HEALTH_PERCENT
        val hungry = if (opponent != null) eating.wants(nervous) else nervous
        if (hungry && (comboEat() || handler.inventory.eatAnyFood())) {
            eating.ate()
            if (retarget) targetEnemy()
            return
        }
        // An empty-handed escape may finish this script immediately; consider survival before handing it off.
        if (nervous && focus is Player && !handler.inventory.hasAnyFood()) activatePlayerPrayer()
        if (pkSession == null) {
            if (!handler.inventory.hasAnyFood() && leavesFight(nervous)) {
                gaveUp = true
                running = true
            }
        } else if (nervous) {
            fleePkFight()
        }
    }

    /**
     * Against a player or a boss, a skilled bot that is really low eats its best food and a karambwan at once.
     *
     * @return `true` if it did.
     */
    private suspend fun comboEat(): Boolean {
        if (focus !is Player && (focus as? Npc)?.isBoss != true) return false
        val skilled = if (focus is Player) ComboEating.skilledAgainstPlayers(bot) else ComboEating.skilled(bot)
        if (!skilled || !bot.inventory.contains(Food.KARAMBWAN.id)) return false
        val food = CarriedFood.choose(CarriedFood.of(bot).filter { it.food != Food.KARAMBWAN && it.food.heal > 0 },
            bot.totalHealth - bot.health, inDanger = true, careful = true) ?: return false
        return ComboEating.worthIt(bot, food.food, bot.health) && ComboEating.eat(bot, food, bot.health, skilled)
    }

    private suspend fun fleePkFight() {
        leavesPlayer = true
        record?.left = true
        val inWilderness = bot.inWilderness()
        handler.combat.fleeCombat()
        if (inWilderness && !bot.inWilderness()) BotReactions.reactToEscape(bot)
        if (usesPkSwitching) stop()
    }

    /**
     * Decides by personality whether a bot with no food leaves the fight now. A greedy bot fights to the death when
     * its opponent carries a prize ([hasPrize]). A reckless one (dumb and confident) fights on until it is nearly dead,
     * then leaves only if a roll on its intelligence passes. An intelligent one also leaves once its health is down to
     * [riskLeaveHp], which rises with what it would drop on death for accounts other than dedicated PKers.
     * Any other bot leaves once it is nervous about its
     * health.
     *
     * @param nervous Whether the bot is nervous about its health.
     * @return `true` if the bot leaves the fight.
     */
    private fun leavesFight(nervous: Boolean): Boolean {
        val leaves = when {
            greedy && hasPrize() -> false
            bot.personality.isStupidlyConfident -> bot.healthPercent <= RECKLESS_LEAVE_HP && recklessLeaves
            bot.personality.isIntelligent -> nervous || bot.healthPercent <= riskLeaveHp
            else -> nervous
        }
        if (leaves) bot.log("Out of food at ${bot.healthPercent}% health, leaving the fight.")
        return leaves
    }

    /**
     * Determines whether the bot's opponent carries a prize: a player who would drop loot worth at least
     * [minimumLootValue] on death, or an NPC whose own drops (not the shared gem and rare tables) include a stack
     * worth that much.
     *
     * @return `true` if the opponent carries a prize.
     */
    private fun hasPrize(): Boolean {
        if (bot.isEventBot) return false
        val opponent = combatPolicy.opponent() ?: focus.takeIf { focusAlive() } ?: return false
        val spawn = (opponent as? Npc)?.spawnCount
        if (opponent !== prizeOwner || spawn != prizeOwnerSpawn) {
            prizeOwner = opponent
            prizeOwnerSpawn = spawn
            prize = prizeValue(opponent) >= minimumLootValue
            if (prize) bot.log("Fighting $opponent to the death for its loot.")
        }
        return prize
    }

    /**
     * Values the prize [opponent] carries: everything a player would drop on death, or the most valuable stack on an
     * NPC's own drop table.
     *
     * @param opponent The mob the bot is fighting.
     * @return The prize's value in coins.
     */
    private fun prizeValue(opponent: Mob): Long = when (opponent) {
        is Player -> if (!PlayerDeathItems.losesItems(opponent, Luna.settings().game().betaMode())) 0 else
            PlayerDeathItems.select(opponent.inventory.filterNotNull() + opponent.equipment.filterNotNull(),
                PlayerDeathItems.keepCount(opponent)).lost.sumOf { world.economy.getTotalPrice(it) }
        // Only an NPC's own tables are simple tables. The shared gem and rare tables would make any NPC a prize.
        is Npc -> DropTableHandler.getDropTable(opponent)?.tableList.orEmpty().filterIsInstance<SimpleDropTable>()
            .flatten().filterNot { it.isNothing() }.map { Item(it.id, it.amount.last) }
            .filter { it.itemDef.isTradeable }.maxOfOrNull { world.economy.getTotalPrice(it) } ?: 0
        else -> 0
    }

    /**
     * Runs from the fight for one cycle, to the nearest tile where the attacker gives up the chase
     * ([BotCombatActionHandler.runFrom]), then waits there until the combat timer runs out and the attacker drops it.
     * From a player in the Wilderness the bot runs out of the Wilderness a leg at a time and may turn on a player it
     * can't outrun ([runFromPlayer]). Elsewhere in the Wilderness the bot uses the default escape instead. A bot that
     * is nearly dead runs from its attacker without stopping to fight. A bot that can't get away (nowhere to run, too
     * tired to run, or its attacker keeps up) fights back against an attacker that isn't much stronger, unless it
     * already gave up on the fight; otherwise it keeps moving away on foot. A bot that gets away reacts to it
     * ([BotReactions.reactToEscape]) and goes back to what it was doing, or casts Home Teleport first if it is still
     * nearly dead and has nothing left to eat. Outside the Wilderness, a bot that is nearly dead or can't get away
     * remembers where it was attacked, so its work keeps it away from there for a while.
     *
     * @return `true` once the bot is out of combat.
     */
    private suspend fun runAway(): Boolean {
        if (bot.inWilderness() && (fleeingPlayer || WildernessDefence.attackingPlayer(bot) != null)) {
            return runFromPlayer()
        }
        val threat = combatPolicy.opponent() ?: focus.takeIf { focusAlive() }
        // Going back while the attacker still has the bot as its target would start the fight again.
        if (!bot.combat.inCombat() &&
            (threat?.combat?.target != bot || !bot.combat.timer.isRunning ||
                    bot.combat.timer.duration.seconds > MAX_KEEP_AWAY)) {
            if (bot.healthPercent < 15 && !handler.inventory.hasAnyFood()) BotHomeTeleport.cast(bot)
            BotReactions.reactToEscape(bot)
            return true
        }
        if (bot.inWilderness()) {
            handler.combat.fleeCombat()
            if (!bot.inWilderness()) BotReactions.reactToEscape(bot)
            return true
        }
        // Auto retaliate would turn the bot back toward whatever hits it.
        bot.combat.isDisabled = true
        if (bot.healthPercent < 15) {
            keepAway(threat ?: focus, "Nearly dead, running from ${threat ?: focus}.")
            handler.combat.fleeCombat()
        } else if (threat != null && threat.combat.target == bot && threat.isViewableFrom(bot) &&
            !combatPolicy.outsideLeash(threat, bot.position)) {
            val tile = escapeTile
            if (tile == null || bot.position == tile || bot.walking.isEmpty ||
                !combatPolicy.outsideLeash(threat, tile) && threat.isWithinDistance(tile, Position.VIEWING_DISTANCE)) {
                val stuck = when {
                    bot.runEnergy < MIN_RUN_ENERGY -> "Too tired to run from $threat"
                    caughtUp >= MAX_CAUGHT_UP -> "Can't shake off $threat"
                    else -> null
                }
                val next = if (stuck == null) combatPolicy.runFrom(threat) else null
                escapeTile = next
                if (next != null) {
                    if (threat.isWithinDistance(bot, 3)) caughtUp++
                    bot.log("Running from $threat to $next.")
                } else if (!gaveUp && pkSession == null && threat.combat.isAttackable && bot.personality.type != PersonalityTemplateType.SKILLER &&
                    !combatPolicy.isThreat(threat) && combatPolicy.prepareTrainingStyle()) {
                    bot.log("${stuck ?: "Nowhere to run from $threat"}, fighting back.")
                    bot.combat.isDisabled = false
                    running = false
                    startedAt = world.currentTick
                    focus = threat
                    focusSpawn = (threat as? Npc)?.spawnCount
                    return false
                } else {
                    keepAway(threat, "${stuck ?: "Nowhere to run from $threat"}, keeping away on foot.")
                    // Walking off still loses an attacker that keeps to its spawn, and the eat reflex eats on the way.
                    escapeTile = if (stuck != null) combatPolicy.runFrom(threat) else null
                    if (escapeTile == null) combatPolicy.stepAwayFrom(threat)
                }
            }
        }
        delay(600.milliseconds)
        return false
    }

    /**
     * Answers a player who starts attacking the bot in the Wilderness while it fights a monster or loots a kill, the
     * same way it would have answered them first ([WildernessDefence.respond]). A PK fight still facing a live player
     * keeps the patrol's own targeting.
     *
     * @return `true` if the bot now runs.
     */
    private fun answerWildernessAttacker(): Boolean {
        if (!allowPlayerRetargeting) return false
        if (pkSession != null && focus is Player && focus.isAlive && focus.isViewableFrom(bot)) return false
        val pker = WildernessDefence.attackingPlayer(bot) ?: return false
        if (pker === focus || pker === answered) return false
        answered = pker
        if (WildernessDefence.respond(bot, pker) == InitialState.RUN) {
            running = true
            return true
        }
        focus = pker
        focusSpawn = null
        return false
    }

    /**
     * Runs from a player in the Wilderness, one leg of the escape at a time, eating on the way when the bot is nervous
     * about its health. A player who keeps hitting the bot while it runs ([WildernessDefence.CAUGHT_HITS]) shows
     * running isn't working, and a bot that can fight turns on them ([WildernessDefence.turnsWhenCaught]). Once the
     * player is no longer on it, the bot finishes leaving the Wilderness.
     *
     * @return `true` once the bot is out of the Wilderness, or has finished its escape.
     */
    private suspend fun runFromPlayer(): Boolean {
        val chaser = WildernessDefence.attackingPlayer(bot)
        if (chaser == null) {
            handler.combat.fleeCombat()
            if (!bot.inWilderness()) escapedPlayer()
            return true
        }
        chasedBy = chaser
        val now = world.currentTick
        if (!fleeingPlayer) {
            fleeingPlayer = true
            flightStart = now
            flightHits = 0
            keepsRunning = false
        }
        val hit = bot.combat.lastAttackReceived
        if (hit != null && hit.attacker === chaser && hit.launchTick >= flightStart && hit.launchTick != lastFlightHit) {
            lastFlightHit = hit.launchTick
            flightHits++
        }
        if (flightHits >= WildernessDefence.CAUGHT_HITS && !keepsRunning) {
            keepsRunning = !WildernessDefence.turnsWhenCaught(bot, chaser, gaveUp)
        }
        if (flightHits >= WildernessDefence.CAUGHT_HITS && !keepsRunning) {
            bot.log("Can't outrun $chaser, fighting back.")
            fleeingPlayer = false
            bot.combat.isDisabled = false
            running = false
            startedAt = world.currentTick
            focus = chaser
            focusSpawn = null
            answered = chaser
            return false
        }
        if (bot.emotions.isNervousAboutHp) handler.inventory.eatAnyFood()
        if (bot.isLocked) {
            // A teleport out is already being cast.
            delay(600.milliseconds)
            return false
        }
        bot.combat.isDisabled = true
        if (bot.walking.isEmpty) {
            withTimeoutOrNull(WILDERNESS_FLIGHT_LEG) { handler.combat.fleeCombat() }
        } else {
            // Planning a long route takes time, so the bot keeps to the route it has until that walk ends.
            delay(600.milliseconds)
        }
        if (!bot.inWilderness()) {
            escapedPlayer()
            return true
        }
        return false
    }

    /**
     * Records that the bot ran out of the Wilderness from a player, so the work it goes back to, PK patrols
     * included, keeps it away from where it was attacked for a while.
     */
    private fun escapedPlayer() {
        record?.left = true
        BotReactions.reactToEscape(bot)
        val attacker = chasedBy ?: return
        val zone = bot.scriptStack.findActive(ZonedBotScript::class.java).orElse(null)?.interruptedZone
        bot.escapedFrom(attacker, attackedAt, zone)
    }

    /**
     * Logs [why] and records that the bot is getting away from [attacker], once per fight, so the zoned script it goes
     * back to and the skilling factories keep it away from where it was attacked for a while. PK sessions handle their
     * own escapes and aren't recorded.
     */
    private fun keepAway(attacker: Mob, why: String) {
        if (keepingAway) return
        keepingAway = true
        bot.log(why)
        if (pkSession != null) return
        val zone = bot.scriptStack.findActive(ZonedBotScript::class.java).orElse(null)?.interruptedZone
        bot.escapedFrom(attacker, attackedAt, zone)
    }

    /**
     * Determines if something keeps the bot in combat while none of its attacks land, like an attacker it can't reach.
     *
     * @return `true` if the fight has stalled.
     */
    private fun isStalled(): Boolean {
        val lastAttack = bot.combat.lastAttackSent?.launchTick ?: 0
        return combatPolicy.opponent() != null &&
            world.currentTick - maxOf(lastAttack, startedAt) > STALLED_FIGHT_TICKS
    }

    /**
     * Bounds pursuit even before an unreachable player has established a native combat opponent.
     * Launched attacks count as progress regardless of damage. A threatened bot enters ordinary escape handling.
     */
    internal fun stopStalledPkFight(): Boolean {
        if (!usesPkSwitching) return false
        val lastAttack = bot.combat.lastAttackSent?.launchTick ?: 0
        if (world.currentTick - maxOf(lastAttack, startedAt) <= STALLED_PK_FIGHT_TICKS) return false
        pkSession?.avoidStalledTarget(focus as Player, System.currentTimeMillis())
        if (bot.combat.target === focus) bot.combat.target = null
        if (bot.navigator.currentTarget === focus) {
            bot.navigator.cancel()
            bot.walking.clear()
        }
        pkSwitcher.clear()
        gaveUp = true
        running = bot.combat.inCombat() || focus.combat.target === bot
        bot.log("No PK attack launched for thirty seconds. Leaving the stalled pursuit.")
        return true
    }

    /**
     * Whether the bot keeps its boosts up against a player. One that forgets does so for a while.
     */
    private fun thinksOfBoosts(): Boolean {
        val now = world.currentTick
        if (now >= boostsUntil) {
            boostsUntil = now + PkSkillTuning.BOOST_TICKS
            boosts = fightSkill.roll(PkSkillTuning.keepsBoosts(fightSkill.level(Area.JUDGEMENT)))
        }
        return boosts
    }

    /**
     * Drinks one useful potion for the bot's current combat state, then turns back to the fight.
     */
    private suspend fun drinkPotion() {
        if (pkSession != null && focus is Player) PkPotionUse.observe(bot)
        val relevant = when (focus) {
            is Npc -> monsterPrayer.intendedPrayers
            is Player -> bot.combat.prayers.active.ifEmpty {
                buildSet {
                    add(CombatPrayer.STEEL_SKIN)
                    add(CombatPrayer.PROTECT_ITEM)
                    when (bot.combat.lastDamageReceived?.type) {
                        CombatDamageType.MELEE -> add(CombatPrayer.PROTECT_FROM_MELEE)
                        CombatDamageType.RANGED -> add(CombatPrayer.PROTECT_FROM_MISSILES)
                        CombatDamageType.MAGIC -> add(CombatPrayer.PROTECT_FROM_MAGIC)
                        else -> Unit
                    }
                }
            }
            else -> emptySet()
        }
        if (handler.potions.drink(fighting = focus !is Player || thinksOfBoosts(), dragons = BotPotionActionHandler.breathesFire(focus),
            prayerBelow = BotPotionSupport.prayerFloor(bot, relevant), respectStyle = true)) {
            targetEnemy()
        }
    }

    /**
     * Attempts to use the bot's special attack weapon.
     *
     * Against a monster [PvmSpecial] decides, see [useMonsterSpecial]. Against a player, the special weapon is
     * resolved once and cached. If enough energy is available and the bot is not already wielding that weapon, it
     * equips it from inventory, then toggles the special attack bar on. Without the energy, the previous weapon and
     * shield are re-equipped.
     */
    private suspend fun useSpecialAttack() {
        val weaponId = bot.equipment.weapon?.id
        if (usesPkSwitching) {
            if (finisherWeapon == null && weaponId != null && weaponId != PkFinisher.WHIP && !bot.combat.magic.isAutocasting) {
                // Energy belongs to the weapon that was brought for it.
                val wanted = PkFinisher.canSpec(weaponId, bot.combat.specialBar.energy) && special.canFire(weaponId) &&
                    PkSpecialWeapons.carried(bot).none { it != weaponId && PkFinisher.isFinisher(PkSpecial.of(it)) } &&
                    specialTiming.wants(focus as Player, weaponId)
                if (!wanted) bot.combat.specialBar.toggleOff()
                else if (combatPolicy.prepareTrainingStyle()) bot.combat.specialBar.toggleOn()
            }
            return
        }
        if (focus is Npc) {
            useMonsterSpecial()
            return
        }

        if (specialWeapon == null) {
            specialWeapon = playerSpecialWeapon(weaponId, bot.inventory.mapNotNull { it?.id },
                                                SpecialAttackHandler.getAllWeaponIds()) ?: -1
        }

        if (specialWeapon == -1 || specialWeapon == null) {
            return
        }

        if (bot.combat.specialBar.energy < SpecialAttackHandler.getDrain(specialWeapon!!) ||
            !special.canFire(specialWeapon!!) || !specialTiming.wants(focus as Player, specialWeapon!!)) {
            special.giveBack()
            return
        }

        if (weaponId != specialWeapon) {
            if (!special.switchTo(specialWeapon!!)) {
                return
            }

            if (bot.combat.weapon.specialAttackType == null) {
                return
            }
        }

        if (!combatPolicy.prepareTrainingStyle()) {
            bot.combat.target = null
            stop()
            return
        }
        bot.combat.specialBar.toggleOn()
    }

    /**
     * Uses a special attack on the monster, with the worn weapon or one carried for it, and wields the main weapon
     * again once the carried one has nothing more to do.
     */
    private suspend fun useMonsterSpecial() {
        val fight = PvmFight.of(bot)
        // With a switched weapon in hand, the check also gives the main one back once it is done.
        if (special.switched) {
            special.check(fight)
            return
        }
        val worn = bot.equipment.weapon?.id ?: return
        if (fight != null && special.wants(worn, fight)) {
            special.check(fight)
            return
        }
        // A main weapon with a special of its own stays on while it waits for energy.
        if (fight == null || PvmSpecial.usable(worn)) return
        val carried = bot.inventory.firstOrNull { item ->
            item != null && PvmSpecial.usable(item.id) && equipDef(item.id).meetsAllRequirements(bot) &&
                special.wants(item.id, fight)
        } ?: return
        if (special.switchTo(carried.id) && !combatPolicy.prepareTrainingStyle()) {
            bot.combat.target = null
            stop()
        }
    }

    /**
     * Sets a trap for an opponent that prays against the bot's style: right after an attack the bot shows another weapon.
     *
     * @return `true` if it did.
     */
    private suspend fun feint(target: Player): Boolean {
        val combat = bot.combat
        if (combat.attackDelay < FEINT_TICKS || finisherWeapon != null || freezing.isCasting(target) ||
            combat.magic.isAutocasting || combat.specialBar.isActivated || !target.isAlive || target.look.isHeld ||
            bot.healthPercent < FEINT_HEALTH) return false
        val style = if (combat.weapon.isRanged) CombatDamageType.RANGED else CombatDamageType.MELEE
        if (target.look.overhead != PkProtection.against(style).icon) return false
        if (!fightSkill.roll(PkSkillTuning.feints(fightSkill.level(Area.JUDGEMENT))) || !pkSwitcher.feint(target)) return false
        bot.log("Feint against ${target.username}, who prayed against ${style.name.lowercase()}.")
        return true
    }

    /**
     * Retains a choice until its first native launch or the opportunity expires.
     */
    private fun chooseFinisher(target: Player): Int? {
        val now = world.currentTick
        val weapon = finisherWeapon
        if (weapon != null) {
            val attack = bot.combat.lastAttackSent
            val armedAt = finisherArmedAt
            if (armedAt != null && attack != null && attack.victim === target &&
                attack.launchTick >= armedAt) {
                clearFinisher()
                // A bot that combines special attacks is ready for the next one at once.
                nextFinisherAt = if (combinesSpecials) now else now + 6
            } else if (now <= finisherExpiresAt && canFinish(target, weapon) &&
                target.look.healthPercent <= finisherHealth) {
                return weapon
            } else {
                clearFinisher()
                nextFinisherAt = now + 2
            }
        }
        if (now < nextFinisherAt) return null
        val rested = bot.combat.attackDelay <= 2
        val special = PkSpecialWeapons.carried(bot).filter { weapon ->
            val attack = PkSpecial.of(weapon)
            attack != null && PkFinisher.isFinisher(attack) && finisherAvailable(target, weapon) &&
                // One that is already in hand stays there for the next strike, and who knows combos strikes right after a hit.
                (rested || attack.instant && combinesSpecials || weapon == bot.equipment.weapon?.id)
        }.maxByOrNull { specialTiming.killChance(target, it) }
        return PkFinisher.choose(rested && finisherAvailable(target, PkFinisher.WHIP), special)?.also {
            finisherWeapon = it
            finisherExpiresAt = now + 10
            finisherHealth = target.look.healthPercent + FINISHER_HEALTH_MARGIN
            if (combinesSpecials) finisherHealth = maxOf(finisherHealth, PkSkillTuning.COMBO_HEALTH)
        }
    }

    private fun finisherAvailable(target: Player, weapon: Int): Boolean = canFinish(target, weapon) &&
        if (weapon == PkFinisher.WHIP) target.look.healthPercent <= 35 else specialTiming.wants(target, weapon)

    private val combinesSpecials: Boolean get() = PkSkillTuning.combines(fightSkill.level(Area.SPECIALS))

    /**
     * Whether the bot can strike [target] with [weapon] at all. It does not ask again whether that is wise once it has begun.
     */
    private fun canFinish(target: Player, weapon: Int): Boolean =
        bot.healthPercent >= 35 && pkSwitcher.canUseFinisherWeapon(target, weapon) &&
            (weapon == PkFinisher.WHIP || bot.combat.specialBar.isForced ||
                PkFinisher.canSpec(weapon, bot.combat.specialBar.energy))

    private fun armFinisher(target: Player) {
        val weapon = finisherWeapon ?: return
        if (!canFinish(target, weapon) || bot.equipment.weapon?.id != weapon) {
            clearFinisher()
            nextFinisherAt = world.currentTick + 2
            return
        }
        val bar = bot.combat.specialBar
        // The granite maul is paid for and strikes as soon as it can.
        if (bar.isForced) return
        // The second hit of a special attack switches the bar off a tick later, also when the next one is already chosen.
        if (finisherArmedAt != null && (weapon == PkFinisher.WHIP || bar.isActivated || !combinesSpecials)) return
        if (weapon != PkFinisher.WHIP) {
            // The granite maul strikes at once, and only at somebody the bot already attacks.
            if (PkSpecial.of(weapon)?.instant == true) bot.combat.attack(target)
            if (!bar.isActivated && !bar.toggleOn()) {
                clearFinisher()
                return
            }
        }
        if (weapon == PkFinisher.WHIP) bar.toggleOff()
        else bot.log("Special attack with ${itemName(weapon)} at ${target.look.healthPercent}% health.")
        finisherArmedAt = world.currentTick
    }

    private fun clearFinisher() {
        if (finisherArmedAt != null && finisherWeapon != PkFinisher.WHIP) bot.combat.specialBar.toggleOff()
        finisherArmedAt = null
        finisherWeapon = null
    }

    /**
     * Activates prayers for the current fight: against a monster through [PvmPrayer], against a player through
     * [activatePlayerPrayer].
     */
    private suspend fun activatePrayer() {
        if (focus is Npc) {
            prayedAgainstMonsters = true
            monsterPrayer.check(PvmFight.of(bot))
        } else {
            activatePlayerPrayer()
        }
    }

    /**
     * Activates defensive and offensive prayers in a fight against a player.
     *
     * [PkProtection] chooses the protection prayer, as well as the bot's hidden skill allows. The bot also keeps low-cost defensive
     * prayers active and uses melee offensive prayers when not ranging or autocasting. Once it is under
     * [SAVE_PRAYER_SHARE] of its prayer points, it keeps only Steel Skin and Protect Item on until a restore brings it
     * back to [RESUME_PRAYER_SHARE]. The gap keeps it from switching its other prayers off and on every cycle. Prayers
     * the bot doesn't have the level for are left alone.
     * Good ones may replace the protection overhead through [PvpOverheadStrategy]; survival choices are
     * checked before an empty-handed escape, while Smite respects the saving state and its own reaction window.
     */
    private fun activatePlayerPrayer() {
        if (bot.prayer.level > 0) {
            val prayerPercent = bot.prayer.level.toDouble() / bot.prayer.staticLevel.toDouble()

            if (savingPrayer && prayerPercent >= RESUME_PRAYER_SHARE) {
                savingPrayer = false
            } else if (!savingPrayer && prayerPercent < SAVE_PRAYER_SHARE) {
                savingPrayer = true
                bot.combat.prayers.deactivateAll()
            }
            if (savingPrayer) {
                activateIfAble(CombatPrayer.STEEL_SKIN)
                activateIfAble(CombatPrayer.PROTECT_ITEM)
            }

            val tactical = (focus as? Player)?.let { playerOverhead.select(it, savingPrayer, running) }
            playerOverhead.deactivateUnused(tactical)
            val protectionPrayer = tactical ?: if (savingPrayer) null else (focus as? Player)?.let(protection::select)

            if (protectionPrayer != null) {
                activateIfAble(protectionPrayer)
            } else {
                bot.combat.prayers.deactivate(CombatPrayer.PROTECT_FROM_MELEE, true)
                bot.combat.prayers.deactivate(CombatPrayer.PROTECT_FROM_MISSILES, true)
                bot.combat.prayers.deactivate(CombatPrayer.PROTECT_FROM_MAGIC, true)
            }

            if (savingPrayer) return

            activateIfAble(CombatPrayer.STEEL_SKIN)
            activateIfAble(CombatPrayer.PROTECT_ITEM)

            if (!bot.combat.weapon.isRanged && !bot.combat.magic.isAutocasting) {
                activateIfAble(CombatPrayer.ULTIMATE_STRENGTH)
                activateIfAble(CombatPrayer.INCREDIBLE_REFLEXES)
            }
        }
    }

    /**
     * Activates [prayer] if it is off and the bot has the Prayer level for it.
     */
    private fun activateIfAble(prayer: CombatPrayer) {
        if (bot.prayer.staticLevel >= prayer.level) {
            bot.combat.prayers.activateIfOff(prayer)
        }
    }

    private fun hasPlayerVictory(): Boolean =
        focus is Player && !focus.isAlive && (pkSession != null || lootOnVictory)

    private fun canLootAfterVictory(): Boolean =
        ownsTacticalTurn() && !running && pkSession?.allowsHuntingAt(bot.position) != false &&
            combatPolicy.opponent()?.isViewableFrom(bot) != true

    /**
     * Gives the fight's recovery and restocking sequence priority over the general loot reflex.
     */
    internal fun handlesVictoryLoot(): Boolean =
        !bot.isEventBot && !running && isRunning() && !isTerminated() &&
            (collectingVictoryLoot || hasPlayerVictory())

    /**
     * Gives native player death processing time to place loot before recovering and collecting it.
     */
    private suspend fun lootPlayerVictory(): Boolean {
        if (!hasPlayerVictory()) return false
        record?.observe()
        if (!bot.isEventBot && canLootAfterVictory()) {
            val defeated = focus
            collectingVictoryLoot = true
            try {
                if (defeated.state == EntityState.ACTIVE) {
                    waitFor(5.seconds) {
                        !canLootAfterVictory() || defeated.isAlive || defeated.state != EntityState.ACTIVE
                    }
                }
                if (canLootAfterVictory()) lootItems(afterVictory = true)
            } finally {
                collectingVictoryLoot = false
            }
        }
        return true
    }

    /**
     * Loots nearby food, potions, coins, and valuable items.
     *
     * Player fights use combat supplies and guide value to choose an order. Monster fights use the monster-training
     * order. Actual capacity is rechecked per item so existing stacks stay collectable after the last free slot.
     */
    private suspend fun lootItems(afterVictory: Boolean = false) {
        if (bot.isEventBot) return
        val npcFight = focus is Npc
        val local = world.locator.findViewableItems(bot) {
            it.isWithinDistance(bot, 10) &&
                    (handler.loot.isRecoveryOrSeasonalLoot(it) ||
                            Food.ID_TO_FOOD[it.id]?.let { food -> !afterVictory || food.heal > 0 } == true ||
                            (if (npcFight) handler.loot.isPriorityNpcDrop(it, includePublic = true)
                             else it.id == Currency.COINS.id) ||
                            Potion.DOSE_TO_POTION.containsKey(it.id) ||
                            handler.loot.value(it) > BotLootActionHandler.VALUABLE_LOOT_VALUE)
        }

        if (afterVictory) {
            PkVictoryLoot(bot, handler).collect(local, ::canLootAfterVictory) {
                pkSession?.allowsHuntingAt(it.position) != false
            }
            return
        }
        val purpose = if (npcFight) BotLootActionHandler.Purpose.NPC_COMBAT
                      else BotLootActionHandler.Purpose.PLAYER_COMBAT
        for (groundItem in handler.loot.ordered(local, purpose)) {
            if (!isActionSafe()) return
            handler.loot.pickup(groundItem, purpose) {
                isActionSafe() && pkSession?.allowsHuntingAt(bot.position) != false &&
                    pkSession?.allowsHuntingAt(groundItem.position) != false
            }
        }
    }
}
