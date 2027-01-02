package api.bot.boss

import api.bot.action.CombatLoadout
import api.bot.action.trading.BotTradeIntentions
import api.bot.bank.Supplies
import api.bot.bank.Supply
import api.bot.bank.Supply.WhenNone
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.npc.LairTrips
import game.bot.scripts.combat.npc.RevenantTrips
import io.luna.game.model.item.GroundItem
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot minds on a trip to a boss of the open Wilderness. Nobody can help in single combat, so each boss has one
 * bot at a time, and a player who wants to fight him gets him.
 *
 * @author cbartram
 */
internal object WildernessBossTrip {

    val TARGETS = setOf(BossTarget.CRAZY_ARCHAEOLOGIST, BossTarget.CHAOS_FANATIC, BossTarget.CALVARION,
        BossTarget.ARTIO, BossTarget.SPINDEL)

    /**
     * The prayer potions that a bot packs, and how many it sets off with at least. A fight lasts about as long as one.
     */
    const val PRAYER_POTIONS = 4
    private const val LEAST_PRAYER_POTIONS = 2

    /**
     * The prayer points that a bot without potions leaves with.
     */
    private const val LAST_PRAYER = 5

    val supplies: List<Supply> = suppliesWith(PRAYER_POTIONS)

    /**
     * The kit of a trip that packs [potions] prayer potions.
     */
    fun suppliesWith(potions: Int): List<Supply> = listOf(Supplies.item(KalphiteQueenTrip.prayerPotions,
        fill = potions, least = LEAST_PRAYER_POTIONS, whenNone = WhenNone.Want(potions), worn = false))

    /**
     * The doses of prayer potion that [bot] carries.
     */
    fun carriedDoses(bot: Bot): Int = listOf(2434, 139, 141, 143).withIndex()
        .sumOf { (drunk, id) -> bot.inventory.computeAmountForId(id) * (4 - drunk) }

    /**
     * Whether [bot] still carries three quarters of the food and of the prayer doses of a trip to [target] that packs
     * [potions] prayer potions, which is what another whole fight takes.
     */
    fun enoughForAnother(bot: Bot, target: BossTarget, potions: Int): Boolean =
        BossFood.carriedHealing(bot, target, false) * 4 >= BossFood.policy(target, false).requiredHealing * 3 &&
            carriedDoses(bot) * 4 >= potions * 4 * 3

    /**
     * Whether [bot] still carries a third of the food and of the prayer doses of a trip to [target] that packs [potions]
     * prayer potions. In a party a fight takes about half of the doses and little food, so this lets a party stay for a
     * second fight and sends it home before a third one.
     */
    fun enoughForAnotherInParty(bot: Bot, target: BossTarget, potions: Int): Boolean =
        BossFood.carriedHealing(bot, target, true) * 3 >= BossFood.policy(target, true).requiredHealing &&
            carriedDoses(bot) * 3 >= potions * 4

    /**
     * Whether a bot that is done fighting stays in the lair, which it does while loot of its own that it can take lies
     * there and no player attacks it.
     */
    fun staysForLoot(own: Iterable<GroundItem>, mayTake: (GroundItem) -> Boolean, attacked: Boolean): Boolean =
        !attacked && own.any(mayTake)

    /**
     * Whether [bot] has doses to spare for boost prayers, which is while it carries half of those it set off with.
     */
    fun sparesDoses(bot: Bot, potions: Int): Boolean = carriedDoses(bot) >= potions * 2

    /**
     * Whether [bot] can go on praying, without which these bosses soon kill it.
     */
    fun canPray(bot: Bot): Boolean =
        bot.prayer.level > LAST_PRAYER || KalphiteQueenTrip.prayerPotions.any { it in bot.inventory }

    /**
     * Whether [bot] owns the potions for a trip.
     */
    fun hasPotions(bot: Bot): Boolean =
        KalphiteQueenTrip.prayerPotions.sumOf { bot.itemTracker.count(it) } >= LEAST_PRAYER_POTIONS

    /**
     * Makes [bot] get the potions for its next trip.
     */
    fun wantPotions(bot: Bot) =
        BotTradeIntentions.recordStockTarget(bot, KalphiteQueenTrip.POTION, PRAYER_POTIONS)

    /**
     * Whether nobody else is at [target] or on the way to him, so that [bot] may set off. Bosses of other places are
     * always free.
     */
    fun isFree(bot: Bot, target: BossTarget): Boolean = target !in TARGETS ||
        world.players.none { it !== bot && (it.position in target.zone.area || isOnWay(it, target.zone)) }

    private fun isOnWay(player: Player, zone: SubZone): Boolean =
        player is Bot && player.scriptStack.scripts.any {
            it is NpcCombatScript && it.bossTarget?.zone == zone && !it.isPaused() && !it.isTerminated() && !it.isFinished()
        }

    /**
     * Whether a player, or another bot on the same trip as [bot], is near [target].
     */
    fun isWanted(bot: Bot, target: BossTarget): Boolean = world.players.any {
        it !== bot && it.position in target.zone.area && (it !is Bot || isOnWay(it, target.zone))
    }

    /**
     * Whether [bot] can afford to lose what it wears on the way to [target], since player killers come here. The outfit for
     * a lair is already chosen by what the bot risks for it, see [LairTrips.outfit].
     */
    fun canRisk(bot: Bot, loadout: CombatLoadout, target: BossTarget): Boolean =
        target.zone in LairTrips.ZONES || RevenantTrips.canRisk(bot, loadout)

    /**
     * Whether [bot] has the potions for a trip to [target] and can afford to lose what it wears.
     */
    fun ready(bot: Bot, loadout: CombatLoadout, target: BossTarget): Boolean =
        hasPotions(bot) && canRisk(bot, loadout, target)
}

/**
 * When a bot that is alone in a lair leaves the boss to a player, or to another bot on the same trip.
 *
 * @property bot The bot in the fight.
 * @property target The boss of the lair.
 * @property foes The ids of the boss and of his helpers.
 * @author cbartram
 */
internal class LairMakeWay(private val bot: Bot, private val target: BossTarget, private val foes: Set<Int>) {

    /**
     * The last tick on which the bot fought the boss or a helper of his.
     */
    private var foughtAt = Long.MIN_VALUE

    /**
     * Whether the bot ends its trip now, which is between two fights, so that it has picked up its loot.
     */
    fun due(): Boolean {
        val now = bot.world.currentTick
        val foe = bot.combat.target as? Npc ?: bot.combat.lastCombatWith as? Npc
        if (foe != null && foe.id in foes && foe.isAlive && bot.combat.inCombat()) foughtAt = now
        return bot.position in target.zone.area &&
            (foughtAt == Long.MIN_VALUE || now - foughtAt > WildernessBossFight.YIELD_TICKS) &&
            WildernessBossTrip.isWanted(bot, target)
    }
}
