package game.content.mosLeHarmless

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrances
import game.skill.firemaking.lightSource.LightSource
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * The entrance of the cave of Mos Le'Harmless, which warns a player who comes without a light or without a witchwood
 * icon. "Toggle-warning" turns the warning off and on again. Bots only come when they are ready, so they are not
 * warned. The way out leads onto the beach east of the town.
 *
 * @author cbartram
 */
object MosLeHarmlessCave {

    /**
     * The Old School number of the entrance.
     */
    const val ENTRANCE = 3650

    /**
     * The Old School numbers of the two halves of the way out.
     */
    private val EXITS = listOf(5553, 6702)

    /**
     * The witchwood icon.
     */
    const val WITCHWOOD_ICON = 8001

    /**
     * Where players stand inside, beside the way out.
     */
    val INSIDE = Position(3748, 9373)

    /**
     * Where bots stand to enter, beside the entrance.
     */
    val OUTSIDE = Position(3749, 2973)

    var Player.skipMosCaveWarning by Attr.boolean().persist("skip_mos_le_harmless_cave_warning")

    /**
     * Registers the persisted attribute before player profiles are loaded.
     */
    fun initialize() = Unit

    /**
     * The number of the entrance in the cache.
     */
    fun entrance(): Int = ImportedObjects.number(ENTRANCE)

    /**
     * The numbers of the way out in the cache.
     */
    fun exits(): List<Int> = EXITS.map(ImportedObjects::number)

    /**
     * Takes [plr] out of the cave.
     */
    fun leave(plr: Player) = Entrances.travel(plr, OUTSIDE, "You leave the cave.", delay = 1)

    /**
     * Takes [plr] into the cave, after a warning if they lack a light or the icon.
     */
    fun enter(plr: Player) {
        val lit = LightSource.brightness(plr) > 0
        val guarded = plr.equipment[Equipment.AMULET]?.id == WITCHWOOD_ICON
        if (scripted(plr) || plr.skipMosCaveWarning || lit && guarded) {
            descend(plr)
            return
        }
        val missing = when {
            !lit && !guarded -> "You have neither a light source nor a witchwood icon."
            !lit -> "You have no light source."
            else -> "You are not wearing a witchwood icon."
        }
        plr.newDialogue()
            .text("@red@WARNING!", "The cave is dark, and the scream of what lives in it", "is deadly.", missing)
            .options("Yes, I am not afraid to be killed in nasty ways.", { descend(it) },
                     "No, I'll come back better prepared.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Whether a script moves [plr], who then reads no warning. A person who plays may be a [Bot] as well, so the class
     * alone says nothing.
     */
    fun scripted(plr: Player): Boolean = plr is Bot && (plr.isBot || plr.isAutomationActive)

    /**
     * Turns the warning of the entrance off for [plr], or on again.
     */
    fun toggleWarning(plr: Player) {
        plr.skipMosCaveWarning = !plr.skipMosCaveWarning
        plr.sendMessage(if (plr.skipMosCaveWarning) "You will no longer be warned about the cave."
                        else "You will be warned about the cave again.")
    }

    private fun descend(plr: Player) {
        plr.overlays.closeWindows()
        Entrances.travel(plr, INSIDE, "You enter the cave.", delay = 1)
    }
}
