package game.combat.npcHooks

import api.combat.player.PlayerCombatHandler.playerAttack
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.predef.*

if (KrakenWeapons.inCache()) {

    playerStopAttack { attack ->
        val refusal = KrakenWeapons.tridentRefusal(this, attack.victim)
        if (refusal != null) {
            sendMessage(refusal)
        }
        refusal != null
    }

    playerAttack { KrakenWeapons.castsTrident(player) && !KrakenWeapons.isBroken(other) }
        .then { KrakenWeapons.trident(player, other) }

    playerAttack { KrakenWeapons.wieldsTentacle(player) && !KrakenWeapons.isBroken(other) }
        .then { KrakenWeapons.tentacle(player, other) }

    useItem(KrakenWeapons.KRAKEN_TENTACLE).onItem(KrakenWeapons.ABYSSAL_WHIP) { KrakenWeapons.askCombine(plr) }

    item4(KrakenWeapons.ABYSSAL_TENTACLE) { KrakenWeapons.check(plr, index) }
}
