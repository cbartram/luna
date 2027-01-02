package game.item.toxic

import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * The serpentine helm and its two other colours. With scales inside it protects from poison and venom, and helps to put venom
 * on monsters, see [PlayerVenom].
 *
 * @author cbartram
 */
object SerpentineHelm {

    /**
     * A colour of the helm.
     *
     * @property mutagen What gives a serpentine helm this colour, or `null` for its own.
     */
    enum class Colour(val uncharged: Int, val charged: Int, val mutagen: Int?) {
        SERPENTINE(8299, 8301, null),
        TANZANITE(8304, 8305, 8302),
        MAGMA(8306, 8307, 8303);

        val ids = listOf(uncharged, charged)

        companion object {
            fun of(id: Int): Colour? = values().firstOrNull { id in it.ids }
        }
    }

    private val CHARGED = Colour.values().map { it.charged }.toSet()

    /**
     * How long ten scales last in a fight.
     */
    const val TICKS = 90

    /**
     * Whether [plr] wears a helm with scales inside.
     */
    @JvmStatic
    fun protects(plr: Player): Boolean {
        val worn = plr.equipment[Equipment.HEAD] ?: return false
        return worn.id in CHARGED && ChargedWeapons.chargesLeft(worn) > 0
    }

    /**
     * Lets the helm of [plr], who is in a fight, take its scales.
     */
    fun wear(plr: Player) {
        if (plr.equipment[Equipment.HEAD]?.id !in CHARGED) return
        if (ZulrahScales.wear(plr, Equipment.HEAD, TICKS)) plr.sendMessage("Your helm has run out of scales.")
    }

    /**
     * Asks [plr] whether the mutagen of [colour] should change the serpentine helm at [index], which keeps its scales.
     */
    fun askMutate(plr: Player, colour: Colour, index: Int) {
        val helm = plr.inventory[index]?.takeIf { it.id in Colour.SERPENTINE.ids } ?: return
        plr.newDialogue()
            .text("The mutagen is used up when it changes your helm.", "Do you want to go on?")
            .options("Change the helm.", { mutate(it, colour, helm, index) },
                     "Keep it as it is.", { it.overlays.closeWindows() })
            .open()
    }

    private fun mutate(plr: Player, colour: Colour, helm: Item, index: Int) {
        plr.overlays.closeWindows()
        if (plr.inventory[index] !== helm || !plr.inventory.remove(Item(colour.mutagen!!))) return
        plr.inventory[index] = recolour(helm, colour)
        plr.sendMessage("The mutagen changes your helm.")
    }

    /**
     * Asks [plr] whether the helm at [index] should get its own colour back.
     */
    fun askRestore(plr: Player, index: Int) {
        val helm = plr.inventory[index] ?: return
        if (Colour.of(helm.id)?.mutagen == null) return
        plr.newDialogue()
            .text("This takes the colour off your helm.", "You do not get the mutagen back.")
            .options("Restore the helm.", {
                it.overlays.closeWindows()
                if (it.inventory[index] === helm) {
                    it.inventory[index] = recolour(helm, Colour.SERPENTINE)
                    it.sendMessage("Your helm has its own colour again.")
                }
            }, "Keep it as it is.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Returns [helm] in another [colour], with the same scales inside.
     */
    fun recolour(helm: Item, colour: Colour): Item =
        ChargedWeapons.contents(helm).fold(Item(colour.uncharged)) { rest, item ->
            ChargedWeapons.load(rest, item.id, item.amount).weapon
        }
}
