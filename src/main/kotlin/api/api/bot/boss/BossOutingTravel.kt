package api.bot.boss

import api.bot.Suspendable.naturalMicroDelay
import api.bot.script.BotScript
import api.bot.webwalk.plan.BankAccess
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.CompletableFuture
import io.luna.game.model.mob.movement.NavigationResult

/**
 * Meets after native preparation, follows predecessors over ordinary ground, and performs each native crossing.
 * A member that lost its predecessor nearby, such as behind a fence, first walks to it on the web.
 * While the party recruits, a member waiting too far from the host inside the meeting place walks up to it. The members
 * of a [PlayerBossGroup] follow their player, and those that lose sight of the player make their own way to the boss.
 * Navigation ownership is cancelled only through this coroutine or its own continuous follow request.
 *
 * @author lare96
 */
internal object BossOutingTravel {
    /**
     * After how many ticks on one tile a bot that follows a player takes a way around.
     */
    private const val STUCK_TICKS = 8

    /**
     * How near to the one it follows a bot may stand still.
     */
    private const val STUCK_DISTANCE = 3

    /**
     * How far a player has to get from where a bot is walking to meet them before the bot looks again.
     */
    private const val MOVED_ON_DISTANCE = 8

    /**
     * A prepared member waits for the group's quorum; reaching the encounter ends its membership.
     */
    suspend fun travel(bot: Bot, token: BossOutings.Member, permitted: () -> Boolean,
                       nativeTravel: suspend () -> Boolean): Boolean = coroutineScope {
        val target = token.target
        var following: CompletableFuture<NavigationResult>? = null
        var stoodAt = bot.position
        var stoodSince = bot.world.currentTick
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
            token.packed = true
            val place = token.session.place
            val group = token.session.group
            if (token.phase == BossOutings.Phase.RECRUITING && !place.area.contains(bot.position) &&
                !walkWhile(bot, place.position, 4) {
                    BossOutings.member(bot) === token && permitted() && token.phase == BossOutings.Phase.RECRUITING
                }) {
                group?.lost?.add(bot)
                return@coroutineScope false
            }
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
                    } else if (place.area.contains(host.position) &&
                        host.position.z == bot.position.z &&
                        !bot.isWithinDistance(host, BossOutings.MEETING_DISTANCE - 2)) {
                        // The area of a bank is far larger than the meeting distance, so close the gap to the host.
                        if (following == null || following!!.isDone || bot.navigator.currentTarget !== host) {
                            stopFollowing()
                            following = bot.navigator.follow(host)
                        }
                    } else stopFollowing()
                    BossOutings.markPrepared(bot)
                    stoodSince = bot.world.currentTick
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
                if (bot.position != stoodAt) {
                    stoodAt = bot.position
                    stoodSince = bot.world.currentTick
                }
                if (previous != null && !crossing) {
                    // A player can stand behind a wall, where following ends on this side of it.
                    if (group != null && bot.world.currentTick - stoodSince >= STUCK_TICKS &&
                        !bot.isWithinDistance(previous, STUCK_DISTANCE)) {
                        stopFollowing()
                        rejoin(bot, token, previous, permitted)
                        stoodSince = bot.world.currentTick
                        continue
                    }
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
    private suspend fun rejoin(bot: Bot, token: BossOutings.Member, previous: Player,
                               permitted: () -> Boolean): Boolean {
        val meeting = previous.position
        if (token.target.zone.area.contains(meeting) || meeting.z != bot.position.z ||
            meeting.computeLongestDistance(bot.position) > BossOutings.REJOIN_DISTANCE) return false
        // A bot waits for those behind it, but a player walks on.
        fun movedOn() = token.session.group != null &&
            previous.position.computeLongestDistance(meeting) > MOVED_ON_DISTANCE
        return walkWhile(bot, meeting, 2) { BossOutings.member(bot) === token && permitted() && !movedOn() }
    }

    /**
     * Walks to [destination] for as long as [wanted] holds.
     *
     * @return `false` if the bot can't get there. A walk that is no longer wanted counts as done.
     */
    private suspend fun walkWhile(bot: Bot, destination: Position, radius: Int,
                                  wanted: () -> Boolean): Boolean = coroutineScope {
        val walk = async {
            bot.actionHandler.webWalkTo(destination, radius, bank = BankAccess.NONE, fallback = false)
        }
        while (!walk.isCompleted) {
            if (!wanted()) {
                walk.cancelAndJoin()
                return@coroutineScope true
            }
            bot.naturalMicroDelay()
        }
        walk.await()
    }
}
