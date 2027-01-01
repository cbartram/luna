package game.bot.scripts.combat

import api.bot.Suspendable.naturalDelay
import api.bot.Suspendable.waitFor
import api.bot.action.BotLootActionHandler
import api.bot.bank.Supply
import api.bot.bank.TripKit
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.SetMultimap
import engine.bot.gear.BotCombatGearScore
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.NpcCombatScript.Companion.NpcCombatData
import game.bot.scripts.combat.npc.DefenderTrips
import game.content.warriorsGuild.Defender
import game.player.item.consume.food.Food
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Hunts the cyclopes of one room in the Warriors' Guild for defenders. On top of an ordinary combat trip the bot walks
 * out with each new defender, shows it at the door, wears it and goes back in for the next one. The trip ends once the
 * room has nothing better for the bot.
 *
 * @author cbartram
 */
class DefenderBotScript : NpcCombatScript {

    companion object {

        /**
         * How often the bot clicks the keeper in a row, who may stroll off while the bot walks up.
         */
        private const val CLICKS = 3

        /**
         * After how many walks to the door without success the bot gives up the trip.
         */
        private const val MOST_FAILURES = 3
    }

    constructor(bot: Bot, duration: Duration, zones: MutableList<SubZone>, targets: SetMultimap<SubZone, String>) :
        super(bot, duration, zones, targets, BotGearPurpose.MELEE)

    constructor(bot: Bot, data: NpcCombatData) : super(bot, data)

    private val camp = DefenderTrips.campOf(originalZones.singleOrNull())

    /**
     * Whether the bot is on its way to show a defender, and walks past the cyclopes.
     */
    private var showing = false

    /**
     * How many times in a row the bot could not show its defender.
     */
    private var failures = 0

    /**
     * Whether the bot has gone to the bank for a defender that it has to show.
     */
    private var fetching = false

    /**
     * With a defender to show, the bot answers nobody. The cyclopes attack one after another, and it would never leave.
     */
    override val allowsCombatResponse: Boolean
        get() = !showing && Defender.toShow(bot) == null && super.allowsCombatResponse

    override val needsMonsterTrip: Boolean get() = true

    /**
     * Every defender but the next one. Nobody buys a second one.
     */
    override val ignoredLoot: Set<Int> get() = Defender.IDS - setOfNotNull(DefenderTrips.wanted(bot)?.id)

    /**
     * The supplies of an ordinary trip, and a defender that the bot got before and has not shown yet.
     */
    override fun tripKit(): TripKit? {
        val kit = super.tripKit()
        val defender = DefenderTrips.unshown(bot) ?: return kit
        val supply = Supply.Items(setOf(defender.id), required = false)
        return TripKit(kit?.supplies.orEmpty() + supply, coversRestock = false)
    }

    override suspend fun onInit(resumed: Boolean): Boolean {
        if (camp == null || isOver()) {
            bot.log("Ending the defender hunt, there is nothing left to hunt for.")
            return false
        }
        return super.onInit(resumed)
    }

    /**
     * Whether the cyclopes of this room have nothing more for the bot, and it has nothing to show.
     */
    private fun isOver(): Boolean = DefenderTrips.unshown(bot) == null &&
        DefenderTrips.wanted(bot)?.let { it in camp!!.room.defenders } != true

    override suspend fun beforeZoneWork(): Boolean {
        if (bot.isAlive && (activeZone != null || camp != null && bot.position in camp.zone.area)) {
            val defender = Defender.toShow(bot)
            if (defender != null) {
                failures = if (show(defender)) 0 else failures + 1
                if (failures >= MOST_FAILURES) {
                    bot.log("Ending the defender hunt, nobody at the door looks at the ${defender.label}.")
                    stop()
                }
                fetching = false
                return true
            }
            if (!forceBanking && DefenderTrips.unshown(bot) != null) {
                // Without it, the cyclopes only drop the one that the bot already owns.
                if (fetching) {
                    bot.log("Ending the defender hunt, the bank did not give out the defender to show.")
                    stop()
                    return true
                }
                fetching = true
                bankToPrepare("a defender to show is in the bank")
            }
            if (isOver()) {
                bot.log("Ending the defender hunt with ${DefenderTrips.owned(bot)?.label}.")
                stop()
                return true
            }
        }
        return super.beforeZoneWork()
    }

    override suspend fun find(searchBase: Position, searchRadius: Int): MutableCollection<Npc> {
        pickUpDefender()
        // With a new defender in the pack, the bot leaves before the next fight.
        if (Defender.toShow(bot) != null) return mutableListOf()
        return super.find(searchBase, searchRadius)
    }

    /**
     * Picks up the defender of a kill. A bot with a full inventory eats something first.
     */
    private suspend fun pickUpDefender() {
        val drop = bot.viewableItems.firstOrNull {
            it.state == EntityState.ACTIVE && it.isVisibleTo(bot) && it.npcLootRecipient === bot &&
                DefenderTrips.wantsDrop(bot, it.id)
        } ?: return
        if (bot.inventory.isFull) {
            val index = (0 until bot.inventory.capacity()).firstOrNull { bot.inventory[it]?.id in Food.ID_TO_FOOD }
                ?: return
            handler.inventory.clickItem(1, bot.inventory[index].id, index)
            waitFor(3.seconds) { !bot.inventory.isFull }
        }
        handler.loot.pickup(drop, BotLootActionHandler.Purpose.NPC_COMBAT) { isActionSafe() && bot.isAlive }
    }

    /**
     * Walks out of the room, shows [defender] to the keeper at the door, puts it on if it is better than what the bot
     * wears, and goes back in if the room has more for the bot and it needs nothing from the bank.
     *
     * @return Whether the keeper has seen it.
     */
    private suspend fun show(defender: Defender): Boolean {
        val door = camp!!.door
        bot.log("Showing the ${defender.label} at the door.")
        showing = true
        try {
            bot.combat.target = null
            if (!handler.webWalkTo(door, radius = 1)) return false
            for (click in 1..CLICKS) {
                val keeper = world.locator.findNearestNpc(door, 8) {
                    it.id == camp.room.keeperId && it.state == EntityState.ACTIVE
                } ?: return false
                if (handler.interactions.interact(1, keeper) { bot.isAlive } &&
                    waitFor(5.seconds) { Defender.toShow(bot) == null }) break
            }
            if (Defender.toShow(bot) != null) return false
            bot.naturalDelay()
            wear(defender)
            if (!forceBanking && !isOver()) handler.webWalkTo(camp.zone)
            return true
        } finally {
            showing = false
        }
    }

    /**
     * Wears [defender] for the rest of the trip, unless the bot has something better or needs both hands for its weapon.
     */
    private suspend fun wear(defender: Defender) {
        val definition = EquipmentDefinition.ALL.get(defender.id).orElse(null) ?: return
        val weapon = bot.equipment.weapon?.let { EquipmentDefinition.ALL.get(it.id).orElse(null) }
        if (bot.equipment.contains(defender.id) || weapon?.isTwoHanded == true ||
            !definition.meetsAllRequirements(bot)) return
        val worn = bot.equipment[Equipment.SHIELD]?.let { EquipmentDefinition.ALL.get(it.id).orElse(null) }
        if (worn != null && BotCombatGearScore.armour(worn, purpose) >= BotCombatGearScore.armour(definition, purpose)) return
        if (handler.equipment.equip(defender.id)) replaceShield(defender.id)
    }
}
