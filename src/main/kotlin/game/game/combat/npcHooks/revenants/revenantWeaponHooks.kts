package game.combat.npcHooks.revenants

import api.combat.player.PlayerCombatHandler.playerAttack
import api.combat.player.PlayerCombatHandler.playerStopAttack

if (RevenantWeapons.inCache()) {

    playerStopAttack {
        val powerless = RevenantWeapons.isPowerless(this)
        if (powerless) {
            sendMessage(RevenantWeapons.powerlessMessage(this))
        }
        powerless
    }

    playerAttack { RevenantWeapons.isPowered(player) }
        .then { RevenantWeapons.attack(player, other) }
}
