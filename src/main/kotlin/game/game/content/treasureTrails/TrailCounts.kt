package game.content.treasureTrails

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import io.luna.game.model.mob.Player

/**
 * How many Treasure Trails of each level a player has finished, saved with their character.
 *
 * @author cbartram
 */
object TrailCounts {

    private var Player.easy by Attr.int().persist("treasure_trails_completed_easy")
    private var Player.medium by Attr.int().persist("treasure_trails_completed_medium")
    private var Player.hard by Attr.int().persist("treasure_trails_completed_hard")

    /**
     * Returns how many trails of [tier] [player] has finished.
     */
    fun get(player: Player, tier: TrailTier): Int = when (tier) {
        TrailTier.EASY -> player.easy
        TrailTier.MEDIUM -> player.medium
        TrailTier.HARD -> player.hard
    }

    /**
     * Adds one finished trail of [tier] to the count of [player] and tells them the new total. Autonomous bots are
     * counted without a message. Event bots are not counted.
     */
    fun record(player: Player, tier: TrailTier) {
        if (player.isEventBot) return
        val total = minOf(get(player, tier).toLong() + 1, Int.MAX_VALUE.toLong()).toInt()
        when (tier) {
            TrailTier.EASY -> player.easy = total
            TrailTier.MEDIUM -> player.medium = total
            TrailTier.HARD -> player.hard = total
        }
        if (!player.isRealBot()) {
            val trails = if (total == 1) "Trail" else "Trails"
            player.sendMessage("You have completed ${numF(total)} ${tier.name.lowercase()} Treasure $trails.")
        }
    }
}
