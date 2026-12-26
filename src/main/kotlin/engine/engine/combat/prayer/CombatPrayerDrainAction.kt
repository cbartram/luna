package engine.combat.prayer

import api.predef.*
import game.player.Sound
import io.luna.game.action.Action
import io.luna.game.action.ActionType
import io.luna.game.model.mob.Player

/**
 * An [Action] that handles prayer-point drain while any [CombatPrayer] is active.
 *
 * Runs every tick and takes the points that [CombatPrayerSet.drain] returns. Turning off the last prayer cancels
 * this action immediately. The drain is soft, not normal: combat keeps running behind an open window, so the drain
 * must too.
 *
 * If the player reaches 0 prayer points, it plays the appropriate sound/message and deactivates all prayers.
 *
 * @author lare96
 */
class CombatPrayerDrainAction(private val plr: Player) : Action<Player>(plr, ActionType.SOFT, true, 1) {

    override fun run(): Boolean {
        val prayerSet = plr.combat.prayers
        if (prayerSet.active.isEmpty()) {
            return true
        }
        val points = prayerSet.drain()
        if (points > 0) {
            plr.prayer.level = (plr.prayer.level - points).coerceAtLeast(0)
        }
        if (plr.prayer.level == 0) {
            plr.playSound(Sound.PRAYER_DRAIN)
            plr.sendMessage("You've run out of Prayer points.")
            prayerSet.deactivateAll()
            return true
        }
        return false
    }
}
