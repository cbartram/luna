package game.item.toxic

import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.KrakenWeapons.Trident
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill

/**
 * Makes the items of Zulrah out of her fangs and her visage, and takes them apart again.
 *
 * @author cbartram
 */
object ToxicCrafting {

    const val TANZANITE_FANG = 8284
    const val MAGIC_FANG = 8289
    const val SERPENTINE_VISAGE = 8297

    const val CHISEL = 1755

    /**
     * Something that a chisel makes.
     *
     * @property part What Zulrah drops.
     * @property base What the part goes on, or `null` if it is carved by itself.
     * @property made What comes out, without charges.
     */
    enum class Recipe(val part: Int, val base: Int?, val made: Int, val skill: Int, val level: Int,
                      val experience: Double, val text: String) {
        BLOWPIPE(TANZANITE_FANG, null, ToxicBlowpipe.EMPTY, SKILL_FLETCHING, 78, 120.0,
                 "You carve the fang and make a blowpipe."),
        HELM(SERPENTINE_VISAGE, null, SerpentineHelm.Colour.SERPENTINE.uncharged, SKILL_CRAFTING, 52, 120.0,
             "You carve the visage and make a helm."),
        TRIDENT(MAGIC_FANG, Trident.SEAS.uncharged, Trident.SWAMP.uncharged, SKILL_CRAFTING, 59, 0.0, "You put the fang on the trident."),
        STAFF(MAGIC_FANG, ToxicStaff.STAFF_OF_THE_DEAD, ToxicStaff.UNCHARGED, SKILL_CRAFTING, 59, 0.0,
              "You put the fang on the staff.");
    }

    /**
     * What can be taken apart for scales.
     */
    val FOR_SCALES = setOf(TANZANITE_FANG, MAGIC_FANG, SERPENTINE_VISAGE, ToxicBlowpipe.EMPTY,
                           SerpentineHelm.Colour.SERPENTINE.uncharged)

    /**
     * Makes what [recipe] says out of the inventory of [plr].
     */
    fun make(plr: Player, recipe: Recipe) {
        val inventory = plr.inventory
        when {
            plr.skill(recipe.skill).level < recipe.level ->
                plr.sendMessage("You need a ${Skill.getName(recipe.skill)} level of ${recipe.level} to do that.")
            !inventory.contains(CHISEL) -> plr.sendMessage("You need a chisel to do that.")
            inventory.contains(recipe.part) && (recipe.base == null || inventory.contains(recipe.base)) -> {
                inventory.remove(Item(recipe.part))
                recipe.base?.let { inventory.remove(Item(it)) }
                inventory.add(Item(recipe.made))
                if (recipe.experience > 0) plr.skill(recipe.skill).addExperience(recipe.experience)
                plr.sendMessage(recipe.text)
            }
        }
    }

    /**
     * Asks [plr] whether to take the item at [index] apart. Fangs come off a trident and a staff again, and everything else
     * becomes scales.
     */
    fun askDismantle(plr: Player, index: Int) {
        val item = plr.inventory[index] ?: return
        val recipe = Recipe.values().firstOrNull { it.base != null && it.made == item.id }
        if (recipe != null) {
            takeFangOff(plr, recipe, item, index)
            return
        }
        if (item.id !in FOR_SCALES) return
        plr.newDialogue()
            .text("Dismantling this destroys it for good.", "You get ${numF(ZulrahScales.DISMANTLED)} of Zulrah's scales for it.")
            .options("Dismantle it.", {
                it.overlays.closeWindows()
                if (it.inventory[index] === item) {
                    it.inventory[index] = null
                    it.inventory.add(Item(ZulrahScales.SCALES, ZulrahScales.DISMANTLED))
                    it.sendMessage("You get ${numF(ZulrahScales.DISMANTLED)} scales.")
                }
            }, "Keep it.", { it.overlays.closeWindows() })
            .open()
    }

    private fun takeFangOff(plr: Player, recipe: Recipe, item: Item, index: Int) {
        if (plr.inventory.computeRemainingSize() < 1) {
            plr.sendMessage("You need a free inventory space to do that.")
            return
        }
        if (plr.inventory[index] !== item) return
        plr.inventory[index] = Item(recipe.base!!)
        plr.inventory.add(Item(recipe.part))
        plr.sendMessage("You take the fang off.")
    }
}
