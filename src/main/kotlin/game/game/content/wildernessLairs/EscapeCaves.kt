package game.content.wildernessLairs

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import com.google.common.collect.ImmutableSet
import io.luna.game.model.Locatable
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.controller.PlayerAreaListener

/**
 * Wears down everybody who stays in the Escape Caves, a prayer point and a little run energy at a time. It starts at once
 * for a player who came in from the surface, and after [GRACE] ticks for one who escaped from a lair. Logging out in the
 * caves changes nothing.
 *
 * @author cbartram
 */
object EscapeCaves : PlayerAreaListener() {

    /** The ticks between two prayer points. */
    const val INTERVAL = 5

    /** The ticks that a player has who did not come in from the surface, which are 30 seconds. */
    const val GRACE = 50

    /** The ticks until the next drain, or 0 outside of the caves. */
    private var Player.drainTicks by Attr.int().persist("escape_caves_drain_ticks")
    private var Player.cameFromSurface by Attr.boolean()

    /**
     * Notes that [plr] is about to come in from the surface.
     */
    fun fromSurface(plr: Player) {
        plr.cameFromSurface = true
    }

    override fun enter(plr: Player) {
        if (plr.cameFromSurface) plr.drainTicks = INTERVAL else if (plr.drainTicks <= 0) plr.drainTicks = GRACE
        plr.cameFromSurface = false
    }

    override fun exit(plr: Player) {
        plr.drainTicks = 0
    }

    override fun process(plr: Player) {
        if (!plr.isAlive || --plr.drainTicks > 0) return
        plr.drainTicks = INTERVAL
        plr.increaseRunEnergy(-1.0)
        val prayer = plr.prayer
        if (prayer.level == 0) return
        prayer.level -= 1
        if (prayer.level == 0) {
            plr.combat.prayers.deactivateAll()
            plr.sendMessage("The caves have drained your last prayer point.")
        }
    }

    override fun computeLocatables(): ImmutableSet<Locatable> = ImmutableSet.of(WildernessLair.ESCAPE_CAVES.area)
}
