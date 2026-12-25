package game.combat.npcHooks.scurrius

import api.combat.player.PlayerCombatHandler.playerAttack
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.predef.*

if (RatBoneWeapons.inCache()) {

    playerStopAttack { attack ->
        val useless = RatBoneWeapons.wields(this) && !RatBoneWeapons.isRat(attack.victim)
        if (useless) {
            sendMessage("You can only use this weapon against rats.")
        }
        useless
    }

    playerAttack { RatBoneWeapons.wields(player) && RatBoneWeapons.isRat(other) }
        .then { RatBoneWeapons.attack(player, other) }

    for (recipe in RatBoneWeapons.Recipe.values()) {
        useItem(RatBoneWeapons.SPINE).onItem(recipe.base) { RatBoneWeapons.make(plr, recipe) }
    }
}
