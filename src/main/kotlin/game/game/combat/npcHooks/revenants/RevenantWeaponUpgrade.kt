package game.combat.npcHooks.revenants

import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill

/**
 * How a weapon of the revenants and a [part] of a Wilderness boss become one better weapon. Whoever has [LEVEL] in
 * [skill] puts the two together, and a smith in Ferox Enclave does it for [FEE] coins. It comes apart again as long as it
 * holds no ether.
 *
 * @property weapon The weapon of the revenants without ether.
 * @property upgraded The better weapon without ether.
 * @property smith The Old School number of the person who does it for the fee.
 * @property partName What the part is called in a sentence.
 * @property weaponName What the weapon of the revenants is called in a sentence.
 * @property shortName What either weapon is called for short.
 * @author cbartram
 */
class RevenantWeaponUpgrade(val part: Int, val weapon: Int, val upgraded: Int, private val skill: Int, val smith: Int,
                            private val smithName: String, private val partName: String,
                            private val weaponName: String, private val shortName: String) {

    companion object {
        const val LEVEL = 85
        const val FEE = 500_000
        private const val COINS = 995
    }

    /**
     * Puts the part on the weapon in the inventory of [plr], who needs the level for it.
     */
    fun combine(plr: Player) {
        if (plr.skill(skill).level < LEVEL) {
            plr.sendMessage("You need a ${Skill.getName(skill)} level of $LEVEL to put $partName on the $shortName.")
            plr.sendMessage("$smithName in Ferox Enclave does it for ${numF(FEE)} coins.")
            return
        }
        if (join(plr)) plr.sendMessage("You put $partName on the $shortName.")
    }

    /**
     * Lets the smith, who is the NPC [npc], offer [plr] to put the two together.
     */
    fun ask(plr: Player, npc: Int) {
        if (!hasParts(plr)) {
            plr.newDialogue()
                .npc(npc, "Bring me $partName and $weaponName", "without ether, and I can join them.")
                .open()
            return
        }
        plr.newDialogue()
            .npc(npc, "I can put $partName on your $shortName.", "It costs ${numF(FEE)} coins.")
            .options("Pay ${numF(FEE)} coins.", { pay(it) },
                     "No, thank you.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Takes the fee from [plr] and puts the two together, whatever their level.
     */
    fun pay(plr: Player) {
        plr.overlays.closeWindows()
        if (!hasParts(plr)) return
        val fee = Item(COINS, FEE)
        if (!plr.inventory.contains(fee)) {
            plr.sendMessage("You need ${numF(FEE)} coins for that.")
            return
        }
        plr.inventory.remove(fee)
        join(plr)
        plr.sendMessage("$smithName puts $partName on the $shortName.")
    }

    /**
     * Takes the better weapon in slot [index] of the inventory of [plr] apart again.
     */
    fun dismantle(plr: Player, index: Int) {
        val inventory = plr.inventory
        if (inventory[index]?.id != upgraded) return
        if (inventory.computeRemainingSize() < 1) {
            plr.sendMessage("You need a free inventory space to take the $shortName apart.")
            return
        }
        inventory[index] = Item(weapon)
        inventory.add(Item(part))
        plr.sendMessage("You take $partName off the $shortName.")
    }

    private fun hasParts(plr: Player): Boolean = plr.inventory.contains(part) && plr.inventory.contains(weapon)

    private fun join(plr: Player): Boolean {
        if (!hasParts(plr)) return false
        plr.inventory.remove(Item(part))
        plr.inventory.remove(Item(weapon))
        plr.inventory.add(Item(upgraded))
        return true
    }
}
