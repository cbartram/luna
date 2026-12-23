package game.skill.magic.teleportSpells

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import game.player.command.CommandInput
import game.skill.magic.Magic.findLandingTile
import io.luna.game.model.Position
import io.luna.game.model.mob.Player

/**
 * Home Teleport, the first spell of every spellbook. It takes a player or bot of any Magic level to Lumbridge, costs no
 * runes and gives no experience, and can be cast once every [COOLDOWN]. Everything else is as for the other teleport
 * spells: it works up to level 20 Wilderness, and not while teleblocked or in a place that forbids teleports.
 *
 * The 377 cache has no widget for it. The client adds one to both spellbooks, which clicks [BUTTON].
 *
 * @author cbartram
 */
object HomeTeleport {

    /**
     * The virtual button that the client's spell clicks. `io.luna.net.client.DrawnClientControls` lets it through.
     */
    const val BUTTON = 20060

    /**
     * How long a player or bot waits between two teleports home, in milliseconds. `::home` counts too.
     */
    const val COOLDOWN = 5 * 60_000L

    /**
     * The spell can be cast at any level, also with a Magic level that was drained to nothing.
     */
    private const val LEVEL = 0

    /**
     * How far from [DESTINATION] the caster may land.
     */
    private const val LANDING_RADIUS = 2

    /**
     * Where the spell leads, which is where the Lumbridge teleport leads.
     */
    val DESTINATION: Position = TeleportSpell.LUMBRIDGE.destination

    /**
     * When this player last teleported home, in epoch milliseconds.
     */
    private var Player.lastHomeTeleport by Attr.long().persist("home_teleport_at")

    /**
     * How long [plr] still has to wait, in milliseconds, or `0` if they can teleport home now.
     */
    fun cooldown(plr: Player): Long {
        val elapsed = System.currentTimeMillis() - plr.lastHomeTeleport
        // A last teleport in the future means that the clock was set back since.
        return if (elapsed in 0 until COOLDOWN) COOLDOWN - elapsed else 0
    }

    /**
     * Starts the wait of [plr] for their next teleport home.
     */
    fun startCooldown(plr: Player) {
        plr.lastHomeTeleport = System.currentTimeMillis()
    }

    /**
     * Tells [plr] how long they have to wait, if they do.
     *
     * @return `true` if they have to wait.
     */
    fun mustWait(plr: Player): Boolean {
        val wait = cooldown(plr)
        if (wait > 0) {
            plr.sendMessage("You can teleport home again in ${CommandInput.duration(wait)}.")
        }
        return wait > 0
    }

    /**
     * Whether [plr] stands where the spell leads.
     */
    fun arrived(plr: Player): Boolean = plr.position.isWithinDistance(DESTINATION, LANDING_RADIUS)

    /**
     * Casts the spell for [plr], with the animation of the spellbook that they are on.
     */
    fun cast(plr: Player) {
        if (mustWait(plr)) {
            return
        }
        plr.submitAction(object : TeleportAction(plr, level = LEVEL,
                                                 destination = findLandingTile(DESTINATION, LANDING_RADIUS),
                                                 style = TeleportStyle.SPELLBOOK_TO_STYLE[plr.spellbook]
                                                     ?: TeleportStyle.REGULAR) {
            override fun onTeleport() {
                startCooldown(plr)
                plr.sendMessage("You teleport home to Lumbridge.")
            }
        })
    }
}
