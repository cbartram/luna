package game.skill.woodcutting.woodcuttingStump

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Opens the choice between splitting logs and building a shield.
 */
fun openStump(plr: Player) {
    val ids = intArrayOf(WoodcuttingStump.SPLIT_LOG, WoodcuttingStump.NEITIZNOT_SHIELD)
    plr.overlays.open(object : MakeItemDialogue(ids, arrayOf("Split logs", "Neitiznot shield")) {
        override fun make(player: Player, id: Int, index: Int, forAmount: Int) {
            if (id == WoodcuttingStump.SPLIT_LOG) {
                player.submitAction(SplitLogActionItem(player, forAmount))
            } else {
                player.submitAction(NeitiznotShieldActionItem(player, forAmount))
            }
        }
    })
}

val stump = ImportedObjects.number(WoodcuttingStump.OBJECT)

object1(stump) { openStump(plr) }
useItem(WoodcuttingStump.ARCTIC_PINE_LOGS).onObject(stump) { openStump(plr) }
