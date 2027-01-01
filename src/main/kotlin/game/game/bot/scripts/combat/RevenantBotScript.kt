package game.bot.scripts.combat

import api.bot.action.food.BotFood
import api.bot.bank.Supply
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.SetMultimap
import engine.bot.gear.BotGearLocator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.NpcCombatScript.Companion.NpcCombatData
import game.bot.scripts.combat.npc.RevenantTrips
import game.combat.npcHooks.revenants.EthereumBracelet
import game.combat.npcHooks.revenants.RevenantWeapons
import game.content.revenantCaves.RevenantCaves
import game.player.item.consume.food.Food
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatSpell
import kotlin.time.Duration

/**
 * Hunts revenants in the Revenant Caves, for their loot or for a Slayer task. On top of an ordinary combat trip the bot
 * carries its loot to the bank once it is worth [LOOT_LIMIT], and a death inside ends the trip, because the fee is due
 * again ([RevenantTrips.DEATH_BREAK]). Answering players who attack is left to the reflexes that every bot has in the
 * Wilderness.
 *
 * @author cbartram
 */
class RevenantBotScript : NpcCombatScript {

    companion object {

        /**
         * The worth of the loot that a bot takes out of the caves, instead of risking it for more.
         */
        const val LOOT_LIMIT = 100_000L

        /**
         * The pieces of food that a bot takes along. Hardly a hit of a revenant misses, and the walk is long.
         */
        private const val FOOD = 18
    }

    constructor(bot: Bot, duration: Duration, zones: MutableList<SubZone>, targets: SetMultimap<SubZone, String>,
                purpose: BotGearPurpose, spell: CombatSpell? = null, slayerTask: SlayerTaskType? = null,
                slayerMaster: SlayerMaster? = null) :
        super(bot, duration, zones, targets, purpose, spell, slayerTask, slayerMaster) {
        onTask = slayerTask != null
    }

    constructor(bot: Bot, data: NpcCombatData) : super(bot, data) {
        onTask = data.slayerTask != null
    }

    /**
     * Whether the trip is for a Slayer task, and over once the bot has none any more.
     */
    private val onTask: Boolean

    /**
     * Whether the trip is over and the bot is on its way out.
     */
    private var goingHome = false

    /**
     * The worth of the inventory when the bot began to hunt after its last visit to the bank, or -1 before that.
     */
    private var openingWorth = -1L

    /**
     * Whether the bot is on its way to the revenants, and not to a bank, and may pay the fee.
     */
    internal fun paysFee(): Boolean = !forceBanking && RevenantTrips.entryBlocker(bot) == null

    /**
     * The worth of what the bot carries besides its food.
     */
    private fun carriedWorth(): Long = bot.inventory.filterNotNull().filter { it.id !in Food.ID_TO_FOOD }.sumOf {
        val id = it.unnotedItemDef.id()
        if (id == 995) it.amount.toLong() else world.economy.getPrice(id).coerceAtLeast(0) * it.amount
    }

    /**
     * At its camp the bot fights whatever attacks it. On the way in or out it walks on past the revenants beside the path,
     * which are often too strong for it, and only answers players.
     */
    override val allowsCombatResponse: Boolean
        get() = !forceBanking && !goingHome && activeZone?.area?.contains(bot.position) == true ||
            WildernessDefence.attackingPlayer(bot) != null

    override val needsMonsterTrip: Boolean get() = true

    private fun ownsBracelet(): Boolean = EthereumBracelet.IDS.any { bot.itemTracker.contains(it) }

    /**
     * A bot takes ether for its bracelet and for nothing else, because it uses none of the weapons that ether charges.
     * Every revenant drops it, so shops would pay the bots more for it than all other loot is worth.
     */
    override val ignoredLoot: Set<Int> get() = if (ownsBracelet()) emptySet() else setOf(RevenantWeapons.ETHER)

    override fun isLoot(item: GroundItem): Boolean = super.isLoot(item) ||
        item.id == RevenantWeapons.ETHER && item.npcLootRecipient === bot && ownsBracelet()

    /**
     * The gear of an ordinary fight, with the bracelet of ethereum if the bot has ether for one.
     */
    override suspend fun equipment(): BotGearLocator {
        val locator = super.equipment()
        if (!EthereumBracelet.topUp(bot, bank = true)) return locator
        // A copy, because the bot replaces what its loadout lists after a death, and nobody sells a charged bracelet.
        val gear = locator.equipment.copyOf()
        gear[Equipment.HANDS] = EthereumBracelet.CHARGED
        return BotGearLocator(bot, gear, clearUnselected = true)
    }

    override fun tripFood(): Supply = Supply.Food(fill = FOOD, minimumHeal = BotFood.leastHeal(bot), required = false,
        whenNone = Supply.WhenNone.Stop, mode = Supply.Mode.CARRIED)

    override suspend fun onInit(resumed: Boolean): Boolean {
        val blocker = RevenantTrips.entryBlocker(bot)
        if (blocker != null && bot.position !in RevenantCaves.AREA) {
            bot.log("Ending the revenant trip: $blocker.")
            return false
        }
        return super.onInit(resumed)
    }

    override suspend fun find(searchBase: Position, searchRadius: Int): MutableCollection<Npc> {
        if (bot.position in RevenantCaves.AREA) {
            // Ether goes into the bracelet at once. A charged one can't be sold, so the bot keeps it.
            if (bot.inventory.contains(RevenantWeapons.ETHER)) EthereumBracelet.topUp(bot, bank = false)
            val worth = carriedWorth()
            if (openingWorth < 0) openingWorth = worth
            if (worth - openingWorth >= LOOT_LIMIT) {
                bankToUnload()
                return mutableListOf()
            }
        }
        return super.find(searchBase, searchRadius)
    }

    override suspend fun beforeZoneWork(): Boolean {
        if (onTask && bot.activeSlayerTask == null) {
            collectCreditedLoot()
            leaveCaves()
        }
        if (bot.position in RevenantCaves.AREA && !EthereumBracelet.protects(bot) &&
            RevenantTrips.needsBracelet(bot, activeZone, purpose)) {
            bot.log("Leaving the revenants, they are too strong without a charged bracelet.")
            leaveCaves()
            stop()
            return true
        }
        return super.beforeZoneWork()
    }

    override suspend fun beforeLeavingZone(): Boolean {
        val leaves = super.beforeLeavingZone()
        // A trip has a single camp, so the bot leaves it for good: the time is up, or others take all the revenants.
        if (leaves) leaveCaves()
        return leaves
    }

    /**
     * Walks to a bank at the end of the trip, so that the bot doesn't stay in the caves with its loot.
     */
    private suspend fun leaveCaves() {
        if (bot.position !in RevenantCaves.AREA) return
        logLoot()
        goingHome = true
        try {
            if (handler.banking.travelToNearestBank() != null) {
                EthereumBracelet.topUp(bot, bank = true)
                EthereumBracelet.store(bot)
            }
        } finally {
            goingHome = false
        }
    }

    private fun logLoot() {
        if (openingWorth < 0) return
        bot.log("Leaving the revenants with loot worth ${carriedWorth() - openingWorth} coins.")
        openingWorth = -1L
    }

    override suspend fun onBankRequestedTargeting(initial: Boolean): Boolean {
        logLoot()
        return super.onBankRequestedTargeting(initial)
    }

    override suspend fun onBankOpen(initial: Boolean) {
        openingWorth = -1L
        EthereumBracelet.topUp(bot, bank = true)
        super.onBankOpen(initial)
    }
}
