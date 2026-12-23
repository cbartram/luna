package game.skill.magic.teleportSpells

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import game.player.command.CommandInput
import game.skill.magic.Magic.findLandingTile
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic

/**
 * Home Teleport, the first spell of every spellbook. It takes a player or bot of any Magic level to Lumbridge, costs no
 * runes and gives no experience, and can be cast once every [COOLDOWN].
 *
 * It is the way out for those who have no other, and no escape from a fight: it can't be cast in combat, takes 14 seconds,
 * and ends when the caster is attacked or moves (see [HomeTeleportRitual]). A cast that ends early doesn't use it up. As
 * for the other teleport spells, it works up to level 20 Wilderness, and not while teleblocked or in a place that forbids
 * teleports.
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
     * The caster has faded away already, so they only appear at the other end.
     */
    private val ARRIVAL = TeleportSequence {
        it.land()
        it.mob.animation(Animation.CANCEL)
        it.mob.graphic(Graphic.NULL)
        false
    }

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
     * Whether [plr] is casting the spell, and has not left yet.
     */
    fun isCasting(plr: Player): Boolean = plr.actions.first(HomeTeleportRitual::class.java) != null

    /**
     * Ends the cast of [plr] without a teleport, if there is one.
     */
    fun stopCasting(plr: Player) {
        plr.actions.first(HomeTeleportRitual::class.java)?.interrupt()
    }

    /**
     * Starts to cast the spell for [plr], who stops what they are doing.
     */
    fun cast(plr: Player) {
        if (isCasting(plr) || mustWait(plr)) {
            return
        }
        if (plr.combat.inCombat()) {
            plr.sendMessage("You can't cast Home Teleport during combat.")
            return
        }
        val teleport = object : TeleportAction(plr, level = LEVEL,
                                               destination = findLandingTile(DESTINATION, LANDING_RADIUS),
                                               style = ARRIVAL) {
            override fun onTeleport() {
                startCooldown(plr)
                plr.sendMessage("You teleport home to Lumbridge.")
            }
        }
        if (!teleport.isAllowed()) {
            return
        }
        // Interrupts whatever else the player does, too.
        plr.overlays.closeWindows()
        plr.walking.clear()
        plr.submitAction(HomeTeleportRitual(plr, teleport))
    }
}
