package game.bot.scripts.giantLair

import api.bot.Suspendable.waitFor
import api.bot.action.BotCombatActionHandler
import api.bot.action.PvmTactics
import api.bot.action.eating.CarriedFood
import api.bot.bank.BankFetch
import api.bot.bank.Supplies
import api.bot.boss.BossFood
import api.bot.boss.BossReadiness
import api.bot.boss.BossTarget
import api.bot.boss.KalphiteQueenTrip
import api.bot.boss.WildernessBossTrip
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import api.bot.script.BotScriptData
import api.bot.script.rememberPlace
import api.bot.webwalk.plan.BankAccess
import api.predef.*
import com.google.gson.JsonObject
import engine.bot.gear.BotCombatGearScore
import engine.bot.gear.BotGearLocator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.content.privateLair.LairCopy
import io.luna.game.model.EntityState
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotPlacesMemory
import io.luna.game.model.mob.varp.PersistentVarp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Takes a bot with keys to the private lair of a giant. It packs its keys, food and potions, goes in by the gate, kills the
 * giant, opens the chest with a key and picks up the loot, as often as its keys and supplies allow. Then it leaves, banks
 * what it has won, and comes back while it has keys and time.
 *
 * What the giants do not share is in their [GiantLairTactics].
 *
 * @author cbartram
 */
class GiantLairBotScript(bot: Bot, private val data: GiantLairData) : BotScript(bot) {

    /**
     * Whom the trip is for, how the bot fights, and until when.
     */
    class GiantLairData : BotScriptData() {
        var target = BossTarget.BRYOPHYTA
        var purpose = BotGearPurpose.MELEE
        var deadline = 0L
        var kills = 0

        /**
         * What the bot had set for retaliation before the trip.
         */
        var previousRetaliate: Int? = null

        override fun load(data: JsonObject) {
            target = BossTarget.valueOf(data.get("target").asString)
            purpose = BotGearPurpose.valueOf(data.get("purpose").asString)
            deadline = data.get("deadline").asLong
            kills = data.get("kills").asInt
            previousRetaliate = data.get("previous_retaliate")?.asInt
        }

        override fun save(data: JsonObject) {
            data.addProperty("target", target.name)
            data.addProperty("purpose", purpose.name)
            data.addProperty("deadline", deadline)
            data.addProperty("kills", kills)
            previousRetaliate?.let { data.addProperty("previous_retaliate", it) }
        }
    }

    constructor(bot: Bot, target: BossTarget, purpose: BotGearPurpose, duration: Duration) :
        this(bot, GiantLairData().also {
            it.target = target
            it.purpose = purpose
            it.deadline = System.currentTimeMillis() + duration.inWholeMilliseconds
        })

    private companion object {

        /**
         * With less health than this the giant is nearly dead, and a bot without food stays for the last hits.
         */
        const val LAST_HEALTH = 20

        /**
         * The prayer points below which a bot drinks.
         */
        const val LEAST_PRAYER = 20

        /**
         * How many casts a mage packs runes for, and with how many it sets off at least.
         */
        const val CASTS = 400
        const val LEAST_CASTS = 100

        /**
         * How often the bot clicks the chest, the gate or the way out before it gives up.
         */
        const val CLICKS = 3

        /**
         * Ticks between two clicks on the same foe.
         */
        const val CLICK_TICKS = 3

        const val KNIFE = 946

        /**
         * After so many failed walks to the way out, the bot is taken out without it.
         */
        const val MOST_FAILED_EXITS = 3
    }

    private val giant = requireNotNull(GiantKeyTrips.tacticsFor(data.target)) { "no tactics for ${data.target}" }
    private val lair = giant.lair

    val purpose: BotGearPurpose get() = data.purpose

    /**
     * The copy of the lair in which the bot is, or `null` outside.
     */
    val copy: LairCopy? get() = LairCopy.of(bot)

    private val tactics = PvmTactics(bot, stays = { nearlyDead() }, saves = { false })

    /**
     * Whether the bot picks up loot at this moment. Between the blows it leaves everything on the ground.
     */
    private var collecting = false

    /**
     * Whether the bot has reached the place where it fights.
     */
    private var arrived = false

    /**
     * Whether the bot has gone in since it last packed.
     */
    private var entered = false

    /**
     * Whether the bot is done with this visit and only looks for the way out, and how often it has tried in vain.
     */
    private var leaving = false
    private var failedExits = 0

    /**
     * Whether the bot has died since it last packed.
     */
    private var died = false

    /**
     * Whether the next trip home ends it all.
     */
    private var isOver = false

    private var clicked: Npc? = null
    private var nextClick = 0L

    override val actionSafety = ActionSafety.COMBAT
    override val allowsCombatResponse = false

    override fun allowsLoot(item: GroundItem): Boolean = copy == null || collecting

    private fun isLate() = System.currentTimeMillis() >= data.deadline

    private fun nearlyDead() = copy?.let(lair::giantIn)?.let { it.health <= LAST_HEALTH } == true

    override suspend fun init(resumed: Boolean): Boolean = copy == null && !entered && !setOff()

    /**
     * Packs for the trip, walks to the gate and goes in.
     */
    private suspend fun setOff(): Boolean {
        if (isLate()) return false
        if (!GiantKeyTrips.isReady(bot, giant, purpose)) {
            bot.log("Not going to ${lair.boss.title}, not ready to fight with $purpose.")
            return false
        }
        var problem: String? = "it took too long"
        withTimeoutOrNull(4.minutes) { problem = pack() }
        if (problem != null) {
            bot.log("Not going to ${lair.boss.title}, could not pack: $problem.")
            return false
        }
        takeCombat()
        val there = withTimeoutOrNull(8.minutes) {
            handler.webWalkTo(giant.target.zone, radius = 2, bank = BankAccess.NONE)
        } == true
        if (!there) {
            bot.log("Not going to ${lair.boss.title}, there was no way to the gate.")
            return false
        }
        arrived = false
        entered = false
        leaving = false
        failedExits = 0
        died = false
        bot.log("Entering the lair of ${lair.boss.title} with ${bot.inventory.computeAmountForId(lair.key)} keys.")
        entered = click(1, giant.gates) { copy != null }
        return entered
    }

    /**
     * Puts on the outfit for the fight and packs the keys, a tool, potions, food, and what the weapon needs.
     *
     * @return What went wrong, or `null` if the bot has everything.
     */
    private suspend fun pack(): String? {
        // Nobody changes gear in a fight, and the monsters at the gate may have hit the bot a moment ago.
        if (!handler.banking.travelToBankOpen() || !awaitActionSafety(ActionSafety.NON_COMBAT)) return "no bank"
        // The way to the bank can take a charge of an amulet and make another item of it, so the outfit is chosen here.
        val outfit = BossReadiness.loadout(bot, giant.target, false, purpose) ?: return "no outfit for $purpose"
        if (!BotGearLocator(bot, outfit.gear, clearUnselected = true).locateAndEquip())
            return "wearing ${bot.equipment.mapNotNull { it?.id }} and not ${outfit.gear.filterNotNull()}"
        val keys = GiantKeyTrips.keys(bot, giant)
        val tool = giant.tools.firstOrNull { bot.equipment.contains(it) || bot.itemTracker.contains(it) }
        val cure = Supplies.ANTIPOISONS.firstOrNull { bot.itemTracker.contains(it) }
        val ammo = outfit.rangedAmmunition
        val result = BankFetch.fetch(bot, BankFetch.Route.OrHome) {
            take(lair.key, keys, least = 1)
            if (tool != null && !bot.equipment.contains(tool)) take(tool)
            // Webs hang in the way, and an axe cuts them as well.
            if (tool == null && bot.itemTracker.contains(KNIFE)) take(KNIFE)
            if (cure != null) take(cure)
            outfit.runes.forEach { (id, amount) -> take(id, amount * CASTS, least = amount * LEAST_CASTS) }
            var potions = WildernessBossTrip.PRAYER_POTIONS
            for (id in KalphiteQueenTrip.prayerPotions) {
                val amount = minOf(potions, bot.itemTracker.count(id))
                if (amount > 0) take(id, amount)
                potions -= amount
            }
            healing(BossFood.policy(giant.target, false))
            bankRest()
        }
        if (!result.fetched) return "the bank answered $result"
        if (purpose == BotGearPurpose.MAGIC)
            return if (outfit.spell?.let { handler.combat.setAutocastSpell(it) } == true) null else "no autocast"
        val weapon = bot.equipment.weapon?.id ?: return null
        val allowed = BotCombatActionHandler.allowedStyles(bot, bot.combat.weapon.typeDef.styles)
        BotCombatGearScore.bestStyle(bot, weapon, purpose, ammo, allowed)?.let { bot.combat.weapon.changeStyle(it.button) }
        return null
    }

    /**
     * Turns off retaliation, because the script alone decides whom the bot hits.
     */
    private fun takeCombat() {
        if (data.previousRetaliate == null) data.previousRetaliate = bot.varpManager.getValue(PersistentVarp.AUTO_RETALIATE)
        bot.sendVarp(PersistentVarp.AUTO_RETALIATE, 1)
        if (purpose != BotGearPurpose.MAGIC) {
            bot.combat.magic.selectedSpell = CombatSpellDefinition.NONE
            bot.combat.magic.autocastSpell = CombatSpellDefinition.NONE
            bot.combat.magic.isAutocasting = false
        }
    }

    override suspend fun run(): Boolean {
        val copy = copy ?: return goHome()
        if (!bot.isAlive || bot.state != EntityState.ACTIVE) {
            died = died || !bot.isAlive
            delay(600)
            return false
        }
        if (!arrived) {
            takeCombat()
            arrived = attending { giant.arrive(this) }
            if (!arrived) isOver = true
        }
        if (leaving || isOver || isLate()) {
            leave()
            return false
        }
        val boss = lair.giantIn(copy)
        if (boss == null) openChest(copy) else fight(boss)
        delay(300)
        return false
    }

    /**
     * Looks after the bot, and lets it do the most useful thing at this moment.
     */
    private suspend fun fight(boss: Npc) {
        if (!tactics.check() || !WildernessBossTrip.canPray(bot)) {
            bot.log("Leaving ${lair.boss.title} alive, the supplies are gone.")
            leave()
            return
        }
        handler.potions.drink(fighting = true, dragons = false, prayerBelow = LEAST_PRAYER)
        if (!giant.react(this, boss)) attack(boss)
    }

    /**
     * Clicks [foe], unless the bot fights it already.
     */
    fun attack(foe: Npc) {
        val tick = bot.world.currentTick
        if (bot.combat.target === foe && bot.combat.inCombat()) return
        if (clicked === foe && tick < nextClick) return
        clicked = foe
        nextClick = tick + CLICK_TICKS
        output.sendNpcInteraction(3, foe)
    }

    /**
     * Uses the item [tool] of the inventory on [foe].
     */
    suspend fun use(tool: Int, foe: Npc) {
        bot.combat.target = null
        withTimeoutOrNull(3.seconds) { handler.inventory.useItem(tool).onNpc(foe) { foe.isAlive && bot.isAlive } }
        waitFor(1.seconds) { !foe.isAlive }
    }

    /**
     * Steps out of the reach of [foe].
     *
     * @return Whether there was a free tile to go to.
     */
    fun stepAwayFrom(foe: Npc): Boolean {
        bot.combat.target = null
        return handler.combat.stepAwayFrom(foe) { copy?.contains(it) == true }
    }

    /**
     * Picks up what the giant left, opens the chest with a key, picks up its loot and waits for the next fight.
     */
    private suspend fun openChest(copy: LairCopy) {
        tactics.leaveFight()
        collect()
        if (!lair.isChestReady(copy)) {
            // The giant is on its way back, or there is nothing left to do here.
            if (isOver) leave()
            return
        }
        if (!bot.inventory.contains(lair.key)) {
            bot.log("Out of keys after ${data.kills} kills.")
            isOver = true
            return
        }
        if (!click(1, giant.chests) { !lair.isChestReady(copy) }) {
            isOver = true
            return
        }
        data.kills++
        delay(600)
        collect()
        if (!lastsForAnother()) leave()
    }

    /**
     * Whether the keys, the food and the potions in the pack are enough for one more fight.
     */
    private fun lastsForAnother(): Boolean = bot.inventory.contains(lair.key) && !isLate() &&
        BossFood.carriedHealing(bot, giant.target, false) * 2 >= BossFood.policy(giant.target, false).requiredHealing &&
        WildernessBossTrip.carriedDoses(bot) >= 4

    /**
     * Picks up everything in the copy that is worth it, and eats to make room for it.
     */
    private suspend fun collect() {
        collecting = true
        try {
            val minimum = handler.loot.minimumLootValue()
            val floor = world.locator.findViewableItems(bot) {
                it.isVisibleTo(bot) && (it.id == lair.key || handler.loot.meetsLootMinimum(it, minimum))
            }
            for (item in handler.loot.ordered(floor)) {
                if (!bot.inventory.hasSpaceFor(item.toItem())) {
                    CarriedFood.of(bot).firstOrNull()?.let { handler.inventory.eat(it.index, it.id) }
                    waitFor(2.seconds) { bot.inventory.hasSpaceFor(item.toItem()) }
                }
                if (bot.inventory.hasSpaceFor(item.toItem())) handler.loot.pickup(item)
            }
        } finally {
            collecting = false
        }
    }

    /**
     * Clicks the nearest of the [objects] with the given [option] until it has [worked].
     */
    suspend fun click(option: Int, objects: Set<Int>, worked: () -> Boolean): Boolean {
        repeat(CLICKS) {
            if (worked()) return true
            val target = bot.world.locator.findObjects(bot, 32) { it.id in objects }
                .minByOrNull { it.position.computeLongestDistance(bot.position) } ?: return false
            withTimeoutOrNull(15.seconds) { handler.interactions.interactUntil(option, target) { worked() } }
            if (waitFor(3.seconds) { worked() }) return true
        }
        return worked()
    }

    /**
     * Goes on eating and praying while the bot does something that takes longer.
     */
    private suspend fun attending(action: suspend () -> Boolean): Boolean = coroutineScope {
        val work = async(start = CoroutineStart.UNDISPATCHED) { action() }
        try {
            while (!work.isCompleted && bot.isAlive) {
                tactics.check()
                delay(600)
            }
            work.isCompleted && work.await()
        } finally {
            work.cancelAndJoin()
        }
    }

    /**
     * Takes the bot out of the lair.
     */
    private suspend fun leave() {
        leaving = true
        bot.combat.target = null
        if (attending { giant.depart(this) && click(3, giant.exits) { copy == null } }) return
        if (++failedExits >= MOST_FAILED_EXITS) {
            bot.log("Cannot reach the way out of the lair of ${lair.boss.title}, leaving without it.")
            copy?.leave(bot)
        }
        delay(600)
    }

    /**
     * Banks the loot after a visit, and sets off again while there are keys and time. A bot that died in the lair stays away
     * for a while.
     */
    private suspend fun goHome(): Boolean {
        tactics.stopAttending()
        if (died) {
            bot.log("Died in the lair of ${lair.boss.title}.")
            bot.rememberPlace(giant.target.zone, BotPlacesMemory.Event.DIED)
            return true
        }
        BankFetch.fetch(bot, BankFetch.Route.OrHome) { bankRest() }
        giant.useLoot(bot)
        return isOver || !setOff()
    }

    override fun paused() {
        // The reflex of a dead bot pauses the script before the bot wakes up again.
        died = died || entered && !bot.isAlive
        bot.navigator.cancel()
        bot.walking.clear()
    }

    override suspend fun finish() {
        if (isPaused()) return
        tactics.leaveFight()
        tactics.stopAttending()
        data.previousRetaliate?.let { bot.sendVarp(PersistentVarp.AUTO_RETALIATE, it) }
    }

    override fun snapshot(): GiantLairData = data
}
