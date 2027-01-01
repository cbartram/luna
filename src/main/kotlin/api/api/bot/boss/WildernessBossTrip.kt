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
import game.bot.scripts.combat.npc.RevenantTrips
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot minds on a trip to a boss of the open Wilderness. Nobody can help in single combat, so each boss has one
 * bot at a time, and a player who wants to fight him gets him.
 *
 * @author cbartram
 */
internal object WildernessBossTrip {

    val TARGETS = setOf(BossTarget.CRAZY_ARCHAEOLOGIST, BossTarget.CHAOS_FANATIC)

    /**
     * The prayer potions that a bot packs, and how many it sets off with at least. A fight lasts about as long as one.
     */
    const val PRAYER_POTIONS = 4
    private const val LEAST_PRAYER_POTIONS = 2

    /**
     * The prayer points that a bot without potions leaves with.
     */
    private const val LAST_PRAYER = 5

    val supplies: List<Supply> = listOf(Supplies.item(KalphiteQueenTrip.prayerPotions, fill = PRAYER_POTIONS,
        least = LEAST_PRAYER_POTIONS, whenNone = WhenNone.Want(PRAYER_POTIONS), worn = false))

    /**
     * Whether [bot] can go on praying, without which both bosses soon kill it.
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
     * Whether [bot] can afford to lose what it wears, since player killers come here.
     */
    fun canRisk(bot: Bot, loadout: CombatLoadout): Boolean = RevenantTrips.canRisk(bot, loadout)

    /**
     * Whether [bot] has the potions for a trip and can afford to lose what it wears.
     */
    fun ready(bot: Bot, loadout: CombatLoadout): Boolean = hasPotions(bot) && canRisk(bot, loadout)
}
