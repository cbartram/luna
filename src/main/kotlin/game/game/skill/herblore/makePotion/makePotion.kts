package game.skill.herblore.makePotion

import api.predef.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Opens a [MakeItemDialogueInterface] to make finished potions.
 */
fun makePotion(plr: Player, potion: FinishedPotion) {
    plr.overlays.open(object : MakeItemDialogue(potion.id) {
        override fun make(plr: Player, id: Int, index: Int, forAmount: Int) =
            plr.submitAction(MakePotionActionItem(plr, potion, forAmount))
    })
}

// Start an action if we use the right items together.
FinishedPotion.ALL.forEach {
    useItem(it.unf).onItem(it.secondary) {
        makePotion(plr, it)
    }
}

/**
 * Opens a [MakeItemDialogueInterface] to mix potions of more than one ingredient.
 */
fun mixPotion(plr: Player, potion: MixedPotion) {
    plr.overlays.open(object : MakeItemDialogue(potion.product) {
        override fun make(plr: Player, id: Int, index: Int, forAmount: Int) =
            plr.submitAction(MixedPotionActionItem(plr, potion, forAmount))
    })
}

MixedPotion.STAMINA.forEach { (superEnergy, potion) ->
    useItem(MixedPotion.AMYLASE_CRYSTAL).onItem(superEnergy) { mixPotion(plr, potion) }
}

// The torstol goes on any of the three super potions, the other two have to be carried.
MixedPotion.SUPER_COMBATS.forEach { (torstol, potion) ->
    MixedPotion.SUPER_POTIONS.forEach {
        useItem(torstol).onItem(it) { mixPotion(plr, potion) }
    }
}
