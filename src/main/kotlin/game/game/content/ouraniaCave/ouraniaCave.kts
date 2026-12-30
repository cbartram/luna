package game.content.ouraniaCave

import api.predef.*
import api.predef.ext.*
import game.content.bankPin.BankPin
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrances
import game.player.Sound
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.util.parser.impl.ImportedNpcs

val PURE_ESSENCE = 7936

val ENIOLA = ImportedNpcs.npc(8132)

/**
 * How many runes of one kind Eniola takes to open the bank.
 */
val FEE = 20

/**
 * The runes that Eniola takes, the cheapest first.
 */
val FEE_RUNES = listOf(556, 558, 555, 557, 554, 559, 564, 562, 9075, 561, 563, 560, 565, 566)

/**
 * Turns all pure essence of [plr] into runes.
 */
fun craft(plr: Player) {
    val amount = plr.inventory.computeAmountForId(PURE_ESSENCE)
    if (amount == 0) {
        plr.sendMessage("You need pure essence to craft runes at this altar.")
        return
    }
    val level = plr.runecrafting.level
    val runes = HashMap<OuraniaAltar.OuraniaRune, Int>()
    var experience = 0.0
    repeat(amount) {
        val rune = OuraniaAltar.runeFor(level, rand(0, OuraniaAltar.ROLLS - 1))
        runes.merge(rune, 1, Int::plus)
        experience += OuraniaAltar.experienceFor(rune)
    }
    if (!plr.inventory.remove(Item(PURE_ESSENCE, amount))) return
    runes.forEach { (rune, made) -> plr.inventory.add(Item(rune.id, made)) }
    plr.sendMessage("You bind the temple's power into runes.")
    plr.animation(Animation(791))
    plr.graphic(Graphic(186, 100))
    plr.playSound(Sound.BIND_RUNES)
    plr.runecrafting.addExperience(experience)
}

/**
 * Takes the fee in runes of [runeId], or in the cheapest kind that [plr] has enough of, and opens the bank.
 */
fun openBank(plr: Player, runeId: Int? = null) {
    // A PIN is asked for before the runes are taken.
    if (!BankPin.mayOpenBank(plr)) return
    val kinds = runeId?.let(::listOf) ?: FEE_RUNES
    val paid = kinds.firstOrNull { plr.inventory.computeAmountForId(it) >= FEE }
    if (paid == null || !plr.inventory.remove(Item(paid, FEE))) {
        plr.newDialogue()
            .npc(ENIOLA, "My services cost $FEE runes of a single kind.", "Come back when you have them.")
            .open()
        return
    }
    plr.sendMessage("Eniola takes $FEE ${itemName(paid).lowercase()}s.")
    plr.bank.open()
}

object1(ImportedObjects.number(29631)) { craft(plr) }

// The cracks at the end of the long path.
object1(ImportedObjects.number(29626)) {
    Entrances.travel(plr, Position(3055, 5585), "You squeeze through the crack.", delay = 1, animation = 844)
}
object1(ImportedObjects.number(29627)) {
    Entrances.travel(plr, Position(3053, 5588), "You squeeze through the crack.", delay = 1, animation = 844)
}

npc1(ENIOLA) { openBank(plr) }

npc3(ENIOLA) {
    plr.newDialogue()
        .npc(ENIOLA, "I look after your bank down here, for $FEE runes",
             "of a single kind. Use the runes on me to choose which.")
        .open()
}

for (rune in FEE_RUNES) {
    useItem(rune).onNpc(ENIOLA) { openBank(plr, rune) }
}
