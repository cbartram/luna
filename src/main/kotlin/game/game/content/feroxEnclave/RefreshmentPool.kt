package game.content.feroxEnclave

import api.predef.*
import api.predef.ext.*
import engine.combat.status.StatusEffectType
import game.player.Sound
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * The pools of refreshment in the chapel of Ferox Enclave.
 *
 * @author cbartram
 */
object RefreshmentPool {

    /**
     * The animation of drinking.
     */
    private const val DRINK = 829

    /**
     * Restores hitpoints, prayer, stats and run energy, cures poison and ends all prayers. Special attack energy
     * stays as it is.
     */
    fun drink(plr: Player) {
        plr.animation(Animation(DRINK))
        plr.playSound(Sound.PRAYER_RECHARGE)
        plr.status.remove(StatusEffectType.POISONED)
        plr.combat.prayers.deactivateAll()
        plr.skills.resetAll()
        plr.runEnergy = 100.0
        plr.sendMessage("You feel reinvigorated after drinking from the pool.")
    }
}
