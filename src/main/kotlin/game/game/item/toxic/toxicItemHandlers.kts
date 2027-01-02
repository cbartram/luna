package game.item.toxic

import api.combat.player.PlayerCombatHandler.playerAttack
import api.combat.player.PlayerCombatHandler.playerCombat
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.combat.specialAttack.SpecialAttackHandler.attack
import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.KrakenWeapons.Trident
import io.luna.game.event.impl.CombatDamageReceivedEvent
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.combat.SpecialAttackType.TOXIC_SIPHON
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED

// The cache has them from version 24.0.0 on.
if (ItemDefinition.ALL.get(ZulrahScales.SCALES).filter { it.name == "Zulrah's scales" }.isPresent) {

    playerStopAttack {
        val refusal = ToxicBlowpipe.refusal(this)
        if (refusal != null) sendMessage(refusal)
        refusal != null
    }

    playerAttack { ToxicBlowpipe.shoots(player) && ToxicBlowpipe.mayHit(other) }
        .then { ToxicBlowpipe.shot(player, other) }

    attack(type = TOXIC_SIPHON, drain = ToxicBlowpipe.SIPHON_COST, damageType = RANGED) {
        attack { ToxicBlowpipe.siphon(attacker, victim) }
    }

    item4(ToxicBlowpipe.CHARGED) { ToxicBlowpipe.unloadDarts(plr, index) }

    // Both lose scales in every fight, also in one in which their wearer does not hit back.
    playerCombat {
        ToxicStaff.wear(this)
        SerpentineHelm.wear(this)
    }
    on(CombatDamageReceivedEvent::class) {
        ToxicStaff.wear(plr)
        SerpentineHelm.wear(plr)
    }

    for (recipe in ToxicCrafting.Recipe.values()) {
        useItem(recipe.part).onItem(recipe.base ?: ToxicCrafting.CHISEL) { ToxicCrafting.make(plr, recipe) }
    }

    for (id in ToxicCrafting.FOR_SCALES + listOf(Trident.SWAMP.uncharged, ToxicStaff.UNCHARGED)) {
        item4(id) { ToxicCrafting.askDismantle(plr, index) }
    }

    for (colour in SerpentineHelm.Colour.values()) {
        val mutagen = colour.mutagen ?: continue
        for (helm in SerpentineHelm.Colour.SERPENTINE.ids) {
            useItem(mutagen).onItem(helm) {
                SerpentineHelm.askMutate(plr, colour, if (usedItemId == helm) usedItemIndex else targetItemIndex)
            }
        }
        for (id in colour.ids) {
            item4(id) { SerpentineHelm.askRestore(plr, index) }
        }
    }
}
