package api.bot.boss

import api.bot.Suspendable.naturalMicroDelay
import api.bot.script.BotScript
import api.bot.webwalk.plan.BankAccess
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.CompletableFuture
import io.luna.game.model.mob.movement.NavigationResult

/**
 * Meets after native preparation, follows predecessors over ordinary ground, and performs each native crossing.
 * A member that lost its predecessor nearby, such as behind a fence, first walks to it on the web.
 * While the party recruits, a member waiting too far from the host inside the meeting bank walks up to it.
 * Navigation ownership is cancelled only through this coroutine or its own continuous follow request.
 *
 * @author lare96
 */
internal object BossOutingTravel {
    /**
     * A prepared member waits for the group's quorum; reaching the encounter ends its membership.
     */
    suspend fun travel(bot: Bot, token: BossOutings.Member, permitted: () -> Boolean,
                       nativeTravel: suspend () -> Boolean): Boolean = coroutineScope {
        val target = token.target
        var following: CompletableFuture<NavigationResult>? = null
        fun stopFollowing() {
            following?.let {
                if (bot.navigator.currentPending === it) {
                    bot.navigator.cancel()
                    bot.walking.clear()
                }
            }
            following = null
        }
        try {
            if (token.phase == BossOutings.Phase.RECRUITING && !token.session.bank.area.contains(bot.position) &&
                !bot.actionHandler.webWalkTo(token.session.bank, radius = 4,
                    bank = BankAccess.NONE, fallback = false)) return@coroutineScope false
            if (BossOutings.member(bot) !== token || !permitted() || !BossOutings.markPrepared(bot))
                return@coroutineScope false
            while (BossOutings.member(bot) === token && permitted()) {
                // A party on its way keeps walking while a monster hits it.
                val safety = if (token.phase == BossOutings.Phase.TRAVELLING) BotScript.ActionSafety.COMBAT
                    else BotScript.ActionSafety.NON_COMBAT
                if (!safety.allows(bot)) {
                    bot.naturalMicroDelay()
                    continue
                }
                if (token.phase == BossOutings.Phase.RECRUITING) {
                    val host = token.session.host
                    if (bot === host) {
                        BossOutingSpeechPool.advertise(bot, target, token.session.openSlots)
                        BossOutingSpeechPool.yell(bot)
                    } else if (token.session.bank.area.contains(host.position) &&
                        host.position.z == bot.position.z &&
                        !bot.isWithinDistance(host, BossOutings.MEETING_DISTANCE - 2)) {
                        // The bank area is far larger than the meeting distance, so close the gap to the host.
                        if (following == null || following!!.isDone || bot.navigator.currentTarget !== host) {
                            stopFollowing()
                            following = bot.navigator.follow(host)
                        }
                    } else stopFollowing()
                    BossOutings.markPrepared(bot)
                    bot.naturalMicroDelay()
                    continue
                }
                if (target.zone.area.contains(bot.position)) {
                    stopFollowing()
                    BossOutings.arrived(bot)
                    return@coroutineScope true
                }
                val previous = BossOutings.predecessor(bot)
                val crossing = previous != null && (target.zone.area.contains(previous.position) ||
                    previous.position.z != bot.position.z ||
                    previous.position.computeLongestDistance(bot.position) > BossOutings.FORMATION_DISTANCE)
                if (previous != null && !crossing) {
                    if (following == null || following!!.isDone || bot.navigator.currentTarget !== previous) {
                        stopFollowing()
                        following = bot.navigator.follow(previous)
                    }
                    bot.naturalMicroDelay()
                    continue
                }
                stopFollowing()
                if (previous == null && !BossOutings.canTravel(bot)) {
                    bot.naturalMicroDelay()
                    continue
                }
                if (previous != null && rejoin(bot, token, previous, permitted)) continue
                val journey = async { nativeTravel() }
                while (!journey.isCompleted && BossOutings.member(bot) === token && permitted()) {
                    if (target.zone.area.contains(bot.position)) break
                    if (previous == null && !BossOutings.canTravel(bot)) break
                    if (previous != null && !target.zone.area.contains(previous.position) &&
                        previous.position.isWithinDistance(bot.position, BossOutings.FORMATION_DISTANCE)) break
                    bot.naturalMicroDelay()
                }
                if (target.zone.area.contains(bot.position)) {
                    journey.cancelAndJoin()
                    BossOutings.arrived(bot)
                    return@coroutineScope true
                }
                if (!journey.isCompleted) journey.cancelAndJoin()
                else if (!journey.await()) return@coroutineScope false
            }
            false
        } finally {
            stopFollowing()
        }
    }

    /**
     * Walks to a predecessor on the same plane, close enough to follow it again. Following only knows the local path,
     * which can end at a fence, and the member's own way to the boss may lead past the other side of it.
     *
     * @return `false` if the predecessor is too far away or can't be walked to, so the member has to travel on its own.
     */
    private suspend fun rejoin(bot: Bot, token: BossOutings.Member, previous: Bot,
                               permitted: () -> Boolean): Boolean = coroutineScope {
        val meeting = previous.position
        if (token.target.zone.area.contains(meeting) || meeting.z != bot.position.z ||
            meeting.computeLongestDistance(bot.position) > BossOutings.REJOIN_DISTANCE) return@coroutineScope false
        val walk = async {
            bot.actionHandler.webWalkTo(meeting, radius = 2, bank = BankAccess.NONE, fallback = false)
        }
        while (!walk.isCompleted) {
            if (BossOutings.member(bot) !== token || !permitted()) {
                walk.cancelAndJoin()
                return@coroutineScope true
            }
            bot.naturalMicroDelay()
        }
        walk.await()
    }
}
