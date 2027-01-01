package api.bot.boss

import api.bot.action.CombatLoadout
import io.luna.game.model.mob.bot.Bot

/**
 * How a bot puts the gear back on that a boss took off it, where it stands.
 *
 * @property bot The bot in the fight.
 * @author lare96
 */
internal class BossRedress(private val bot: Bot) {

    /**
     * The tick on which the bot dresses again, or `null` while it has all its gear on.
     */
    private var redressAt: Long? = null

    /**
     * The slots of [loadout] that the bot has nothing suitable on.
     */
    fun slotsOff(loadout: CombatLoadout): List<Int> = loadout.gear.indices.filter { slot ->
        loadout.gear[slot]?.let { !CombatLoadout.passesFor(bot.equipment[slot]?.id, it) } == true
    }

    /**
     * Whether something of [loadout] is neither worn nor carried.
     */
    fun gearLost(loadout: CombatLoadout): Boolean =
        slotsOff(loadout).any { slot -> loadout.gear[slot]?.let { it !in bot.inventory } == true }

    /**
     * Puts [loadout] back on. The bot takes as long to notice as it does to switch gear against a player.
     *
     * @param allowed Whether the bot may still act, asked before each piece.
     * @return Whether the bot has all its gear on.
     */
    suspend fun redress(loadout: CombatLoadout, allowed: () -> Boolean): Boolean {
        val slots = slotsOff(loadout)
        if (slots.isEmpty()) {
            redressAt = null
            return true
        }
        val handler = bot.actionHandler
        val now = bot.world.currentTick
        val ready = redressAt ?: (now + handler.combat.pkSwitchDelay().inWholeMilliseconds / 600)
            .also { redressAt = it }
        if (now < ready) return false
        for (slot in slots) {
            val id = loadout.gear[slot] ?: continue
            if (!allowed() || !handler.equipment.equip(id) || bot.equipment[slot]?.id != id) return false
        }
        redressAt = null
        return true
    }
}
