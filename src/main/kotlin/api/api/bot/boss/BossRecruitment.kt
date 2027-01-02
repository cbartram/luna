package api.bot.boss

import api.bot.action.trading.BotTradeIntentions
import api.bot.isRealBot
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.social.BotSocialInteractions
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.ImmutableSetMultimap
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.bot.speech.BotChatHandler
import engine.bot.speech.BotChatMessage
import engine.coins.CoinFees
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.CombatBotScript
import game.bot.scripts.combat.npc.LairTrips
import game.content.wildernessLairs.LairFee
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration

/**
 * Selects supplied boss outings and recruits safe listeners through delivered public advertisements. Listeners out
 * of earshot hear the same call through [BossCalls].
 *
 * @author lare96
 */
object BossRecruitment : BotChatHandler {
    private val disciplines = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    /**
     * Uses established bank anchors; KBD can gather at either of its nearby town banks.
     */
    fun meetingBank(bot: Bot, target: BossTarget): SubZone = when (target) {
        BossTarget.MOLE -> SubZone.FALADOR_EAST_BANK
        BossTarget.KBD -> listOf(SubZone.EDGEVILLE_MAIN, SubZone.HOME)
            .minBy { bot.position.computeLongestDistance(it.inside) }
        BossTarget.CHAOS_ELEMENTAL -> SubZone.EDGEVILLE_MAIN
        BossTarget.KALPHITE_QUEEN -> SubZone.AL_KHARID_BANK
        BossTarget.SCURRIUS, BossTarget.BRYOPHYTA -> SubZone.VARROCK_EAST_BANK
        BossTarget.CRAZY_ARCHAEOLOGIST, BossTarget.CHAOS_FANATIC, BossTarget.VETION,
        BossTarget.CALLISTO, BossTarget.VENENATIS -> SubZone.EDGEVILLE_MAIN
        BossTarget.CALVARION, BossTarget.ARTIO, BossTarget.SPINDEL, BossTarget.OBOR -> SubZone.EDGEVILLE_MAIN
    }

    /**
     * Acquires a local opening before constructing the script that owns its finite recruitment lease.
     */
    fun candidate(bot: Bot, duration: Duration): NpcCombatScript? =
        BossTarget.entries.shuffled().firstNotNullOfOrNull { hostScript(bot, it, duration) }

    /**
     * Builds an outing to [target] that this bot can start now, either fully supplied or able to buy what it lacks.
     * A bot whose levels and gear allow a solo trip goes alone unless [forceGroup] asks it to host a party.
     */
    internal fun hostScript(bot: Bot, target: BossTarget, duration: Duration,
                            forceGroup: Boolean = false): NpcCombatScript? {
        if (!bot.isRealBot() || BossOutings.member(bot) != null || BotSocialInteractions.engaged(bot)) return null
        // GiantKeyTrips sends bots there, because it takes a key and a script of its own.
        if (target.inPrivateLair) return null
        if (target.groupReadiness == null) return if (forceGroup) null else soloScript(bot, target, duration)
        if (!mayEnterLair(bot, target)) return null
        val styles = disciplines.shuffled()
        val ready = styles.firstOrNull { BossReadiness.ready(bot, target, true, it) }
        if (ready != null) return script(bot, target, ready, duration, group = true)
        if (!BossTripSupplies.mayStart(bot, target)) return null
        val purpose = styles.firstOrNull {
            BossReadiness.levelsReady(bot, target, true, it) && BossReadiness.loadout(bot, target, true, it) != null
        } ?: disciplines.firstOrNull { BossReadiness.levelsReady(bot, target, true, it) } ?: return null
        val group = forceGroup || BossReadiness.loadout(bot, target, false, purpose) == null
        return script(bot, target, purpose, duration, group)
    }

    /**
     * Builds an outing to a boss that bots only fight alone, either fully supplied or able to buy the food it lacks.
     */
    private fun soloScript(bot: Bot, target: BossTarget, duration: Duration): NpcCombatScript? {
        val styles = disciplines.shuffled().filter { BossReadiness.levelsReady(bot, target, false, it) }
        if (styles.isEmpty() || bot.recentEscape?.avoids(target.zone) == true || bot.findsDangerous(target.zone) ||
            target.zone.entryBlocker(bot) != null || !WildernessBossTrip.isFree(bot, target)) return null
        wantCrushWeapon(bot, target)
        // Only food can be missing. A bot without the gear, or with gear it can't afford to lose, does not go shopping.
        val purpose = styles.firstOrNull { BossReadiness.ready(bot, target, false, it) } ?: styles.firstOrNull {
            BossReadiness.loadout(bot, target, false, it)?.let { outfit -> WildernessBossTrip.canRisk(bot, outfit, target) } == true
        }?.takeIf { BossTripSupplies.mayStart(bot, target) } ?: return null
        if (!WildernessBossTrip.hasPotions(bot)) {
            WildernessBossTrip.wantPotions(bot)
            return null
        }
        return script(bot, target, purpose, duration, group = false)
    }

    internal fun script(bot: Bot, target: BossTarget, purpose: BotGearPurpose, duration: Duration,
                        group: Boolean): NpcCombatScript {
        val names = ImmutableSetMultimap.builder<SubZone, String>()
        target.bossNpcNames.forEach { names.put(target.zone, it) }
        return NpcCombatScript(bot, duration, mutableListOf(target.zone), names.build(), purpose,
            BossReadiness.loadout(bot, target, group, purpose)?.spell?.spell, groupBoss = group)
    }

    /**
     * Whether [bot] can join a party to [target] as far as his lair is concerned: it is open to the bot, which has prayer
     * potions. One that has the levels gets what it lacks for the next time. Bosses without such a lair never stop anybody.
     */
    private fun mayEnterLair(bot: Bot, target: BossTarget): Boolean {
        if (target.zone !in LairTrips.ZONES) return true
        if (target.zone.entryBlocker(bot) != null) return false
        val qualified = levelsQualify(bot, target)
        if (qualified) wantCrushWeapon(bot, target)
        if (WildernessBossTrip.hasPotions(bot)) return true
        if (qualified) WildernessBossTrip.wantPotions(bot)
        return false
    }

    /**
     * Makes [bot] get a weapon if it has none of the few kinds that [target] is fought with: the strongest one that it can
     * pay for and still have the coins for the fee and for food.
     */
    internal fun wantCrushWeapon(bot: Bot, target: BossTarget) {
        val kinds = if (target in BossReadiness.CRUSHED) VetionBotFight.WEAPONS else return
        fun power(weapon: Int) = BossReadiness.weaponPower(bot, weapon, BotGearPurpose.MELEE)
        fun usable(weapon: Int) = equipDef(weapon).meetsAllRequirements(bot) &&
            power(weapon) >= BossReadiness.weaponFloor(target, target.soloReadiness == null)
        if (kinds.any { bot.itemTracker.contains(it) && usable(it) }) return
        val purse = CoinFees.owned(bot) - LairFee.FEE - LairTrips.RESERVE
        val fitting = kinds.filter { usable(it) && itemDef(it).isTradeable && world.economy.getPrice(it) in 1..purse }
        val weapon = fitting.firstOrNull { (bot.preferences.getWantedItem(it)?.target ?: 0) > 0 }
            ?: fitting.maxByOrNull { power(it) } ?: return
        bot.preferences.addWantedItem(weapon, 1)
        BotTradeIntentions.recordStockTarget(bot, weapon, 1)
    }

    /**
     * Whether the static levels allow a group outing to [target] in any style. Cheap, so callers check it first.
     */
    internal fun levelsQualify(bot: Bot, target: BossTarget): Boolean =
        disciplines.any { BossReadiness.levelsReady(bot, target, true, it) }

    /**
     * The style a recruit would bring to a group outing. A recruit must own a complete trip, or for the Mole its
     * combat gear and food with travel tools it can afford, because the party waits for it.
     */
    internal fun recruitPurpose(bot: Bot, target: BossTarget): BotGearPurpose? {
        if (!mayEnterLair(bot, target)) return null
        val levelled = disciplines.filter { BossReadiness.levelsReady(bot, target, true, it) }
        if (levelled.isEmpty()) return null
        levelled.firstOrNull { BossReadiness.ready(bot, target, true, it) }?.let { return it }
        if (target != BossTarget.MOLE) return null
        return levelled.firstOrNull { BossReadiness.readyForMoleCombat(bot, true, it) }
            ?.takeIf { BossTripSupplies.canBuyMoleTools(bot) }
    }

    /**
     * The style of a bot that has the levels and the gear for a group outing to [target] but not the food, and may go and
     * buy it. Only a [PlayerBossGroup] waits for such a bot.
     */
    internal fun shopperPurpose(bot: Bot, target: BossTarget): BotGearPurpose? =
        if (!BossTripSupplies.mayStart(bot, target)) null
        else disciplines.firstOrNull { BossReadiness.loadout(bot, target, true, it) != null }

    override fun handle(message: BotChatMessage): Boolean {
        val host = message.speaker as? Bot ?: return false
        if (!BossOutingSpeechPool.matchesAdvertisement(host, message.text)) return false
        val membership = BossOutings.member(host) ?: return false
        val session = membership.session
        if (session.host !== host || session.phase != BossOutings.Phase.RECRUITING ||
            !session.place.area.contains(host.position)) return false
        for (listener in message.hearers) {
            if (session.phase != BossOutings.Phase.RECRUITING || session.openSlots == 0) break
            if (BossOutings.member(listener) != null || listener.preferences.dislikesPlayer(host.username) ||
                listener.scriptStack.current() is CombatBotScript ||
                listener.scriptStack.current()?.allowsCombatResponse == false) continue
            BossCalls.answer(listener, session)
        }
        return false
    }
}
