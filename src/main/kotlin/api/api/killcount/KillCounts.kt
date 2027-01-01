package api.killcount

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import game.bot.scripts.combat.LairRaids
import game.content.wildernessLairs.LairFee
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * How often each player has killed each [CountedBoss], saved with their character.
 *
 * @author cbartram
 */
object KillCounts {

    /**
     * How far from a boss a player can be and still share in its death, in tiles.
     */
    const val SHARE_RADIUS = 32

    /**
     * The saved counts by [CountedBoss.key]. A new object replaces it on every kill, so that a save which is being
     * written never changes.
     *
     * The name of this class is part of the save, as a saved attribute is keyed by `key@class name`. Renaming or moving
     * it, or [KillCounts], drops the counts of all players.
     */
    data class Counts(val bosses: Map<String, Int> = emptyMap())

    private var Player.savedCounts by Attr.obj { Counts() }.persist("boss_kill_counts")

    /**
     * The players who were fighting a boss that shares its count, from the start of its death to the end of it.
     */
    private var Npc.fighters by Attr.obj { emptyList<Player>() }

    /**
     * What each of [fighters] gets of a boss whose loot is split by damage.
     */
    private var Npc.shares by Attr.obj { emptyList<LootShare.Share>() }

    /**
     * Returns how often [player] has killed [boss].
     */
    fun get(player: Player, boss: CountedBoss): Int = player.savedCounts.bosses[boss.key] ?: 0

    /**
     * Adds one kill of [boss] to the count of [player] and tells them the new total. Autonomous bots are counted
     * without a message. Event bots are not counted.
     */
    fun record(player: Player, boss: CountedBoss) {
        if (player.isEventBot) return
        val total = minOf(get(player, boss).toLong() + 1, Int.MAX_VALUE.toLong()).toInt()
        player.savedCounts = Counts(player.savedCounts.bosses + (boss.key to total))
        if (!player.isRealBot()) {
            player.sendMessage("Your ${boss.title} ${boss.counter} count is: @red@${numF(total)}@bla@.")
        }
    }

    /**
     * Notes who is fighting [npc] as its death starts, which is when its record of damage is cleared. Does nothing
     * unless the boss shares its count or its loot.
     */
    fun noteFighters(npc: Npc) {
        val boss = CountedBoss.of(npc.id) ?: return
        val record = npc.combat.damageStack
        if (boss.loot != null) {
            val near = record.damageByPlayer.filterKeys { isFighting(it, npc) && !it.isEventBot }
            npc.shares = boss.loot.split(near, record.totalDamage)
            npc.fighters = npc.shares.map { it.player }
        } else if (boss.sharedByFighters) {
            npc.fighters = record.contributors.filter { isFighting(it, npc) }
        }
    }

    private fun isFighting(player: Player, npc: Npc): Boolean =
        player.isAlive && player.position.isWithinDistance(npc.position, SHARE_RADIUS)

    /**
     * Returns what each player gets of [npc], the top fighter first. Empty for a boss whose loot has one owner, and once its
     * death is over.
     */
    fun shares(npc: Npc): List<LootShare.Share> = npc.shares.filter { it.player.state == EntityState.ACTIVE }

    /**
     * Returns the players who share the kill of [npc] with [owner], who owns the loot. Empty for a boss that does not
     * share its count, and once its death is over.
     */
    fun othersWhoFought(npc: Npc, owner: Mob?): List<Player> =
        npc.fighters.filter { it != owner && it.state == EntityState.ACTIVE }

    /**
     * Forgets who was fighting [npc], at the end of its death.
     */
    fun forgetFighters(npc: Npc) {
        if (npc.fighters.isNotEmpty()) npc.fighters = emptyList()
        if (npc.shares.isNotEmpty()) npc.shares = emptyList()
    }

    /**
     * Counts the death of [npc] if it is a [CountedBoss]. The count goes to [source] if that is a player, who then
     * owns the loot. A shared boss counts for the players who were fighting it as well, also when the owner of the
     * loot is offline or an event bot.
     */
    fun killed(npc: Npc, source: Mob?) {
        val boss = CountedBoss.of(npc.id) ?: return
        LairRaids.live.killed(boss)
        val owner = source as? Player
        if (owner != null) {
            record(owner, boss)
            LairFee.killed(owner, boss)
        }
        othersWhoFought(npc, owner).forEach { record(it, boss) }
    }
}
