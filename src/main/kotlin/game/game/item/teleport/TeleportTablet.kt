package game.item.teleport

import game.content.plagueCity.PlagueCity
import game.content.quests.QuestGates
import game.skill.magic.teleportSpells.TeleportSpell
import io.luna.game.model.mob.Player

/**
 * The teleport tablets. Each one holds a teleport spell, which anyone can release by breaking the tablet.
 *
 * @property id The tablet's item id.
 * @property spell The spell the tablet holds.
 * @author cbartram
 */
enum class TeleportTablet(val id: Int, val spell: TeleportSpell) {
    VARROCK(7979, TeleportSpell.VARROCK),
    LUMBRIDGE(7980, TeleportSpell.LUMBRIDGE),
    FALADOR(7981, TeleportSpell.FALADOR),
    CAMELOT(7982, TeleportSpell.CAMELOT),
    ARDOUGNE(7983, TeleportSpell.ARDOUGNE),
    WATCHTOWER(7984, TeleportSpell.WATCHTOWER);

    /**
     * Whether [plr] has done what the tablet's destination asks for, to make it or to break it. Tells them if not.
     * Only Ardougne asks for anything: Plague City, without having to read its scroll.
     */
    fun mayUse(plr: Player): Boolean {
        if (this != ARDOUGNE || !QuestGates.enabled() || PlagueCity.stage(plr) >= PlagueCity.COMPLETE) {
            return true
        }
        plr.sendMessage("You need to complete Plague City first.")
        return false
    }
}
