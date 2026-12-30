package game.npc.spawn.draynor

import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.AvasDevice
import io.luna.game.model.mob.dialogue.Expression
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Ava, in the room behind the secret bookcase of Draynor Manor.
 */
val AVA = ImportedNpcs.npc(4407)

npc1(AVA) {
    plr.newDialogue()
        .npc(AVA, "Oh, a visitor. So you found the way past the bookcase.", "What can I do for you?")
        .options("Do you have anything for an archer?", {
                     it.newDialogue().player(Expression.QUIZZICAL, "Do you have anything for an archer?")
                         .then { plr -> devices(plr) }.open()
                 },
                 "What are you doing in here?", { work(it) },
                 "Nothing, thanks.", { it.newDialogue().player("Nothing, thanks.").open() })
        .open()
}

npc3(AVA) { devices(plr) }

/**
 * Ava tells [plr] about her research.
 */
fun work(plr: Player) {
    plr.newDialogue()
        .player(Expression.QUIZZICAL, "What are you doing in here?")
        .npc(AVA, "Research. The professor upstairs has his machines,", "and I have my magnets and my undead chickens.")
        .player(Expression.CONFUSED, "Undead chickens?")
        .npc(AVA, Expression.HAPPY, "Give one a magnet, put it in a bag on your back,", "and it catches the arrows that you shoot.")
        .then { devices(it) }
        .open()
}

/**
 * Ava shows [plr] both capes.
 */
fun devices(plr: Player) {
    plr.newDialogue()
        .npc(AVA, "I make two devices. The attractor brings back most of", "your arrows, and the accumulator catches even more.")
        .options("Tell me about the attractor.", { offer(it, AvasDevice.ATTRACTOR) },
                 "Tell me about the accumulator.", { offer(it, AvasDevice.ACCUMULATOR) },
                 "How do they work?", { explain(it) },
                 "Not today.", { it.newDialogue().player("Not today.").open() })
        .open()
}

/**
 * Ava tells [plr] what the capes catch and what stops them.
 */
fun explain(plr: Player) {
    plr.newDialogue()
        .player(Expression.QUIZZICAL, "How do they work?")
        .npc(AVA, "Wear it like a cape. It catches arrows, bolts and", "whatever you throw, and puts them right back.",
             "Those that break are lost, of course.")
        .npc(AVA, "Leave iron, steel and other magnetic armour off your", "chest, or the magnet has no idea where to pull.")
        .then { devices(it) }
        .open()
}

/**
 * Ava names her price for [device], or turns [plr] away if their Ranged level is too low.
 */
fun offer(plr: Player, device: AvasDevice) {
    if (!AvasTrade.mayBuy(plr, device)) {
        plr.newDialogue()
            .npc(AVA, "You would only hurt yourself, or the chicken.",
                 "Come back with a Ranged level of ${AvasTrade.level(device)}.")
            .open()
        return
    }
    val cost = AvasTrade.cost(plr, device)
    val price = when {
        device == AvasDevice.ATTRACTOR -> "${AvasTrade.PRICE} coins"
        cost.any { it.id == AvasDevice.ATTRACTOR.id } -> "${AvasTrade.ARROWS} steel arrows and your attractor"
        else -> "${AvasTrade.ARROWS} steel arrows and ${AvasTrade.PRICE} coins"
    }
    plr.newDialogue()
        .npc(AVA, "That one costs you $price.")
        .options("It's a deal.", { trade(it, device, cost) },
                 "No, thanks.", { it.newDialogue().player("No, thanks.").open() })
        .open()
}

/**
 * [plr] pays [cost] for [device].
 */
fun trade(plr: Player, device: AvasDevice, cost: List<Item>) {
    val dialogue = plr.newDialogue().player("It's a deal.")
    when {
        !cost.all { plr.inventory.contains(it) } ->
            dialogue.npc(AVA, "Then come back when you have all of it with you.").open()
        AvasTrade.buy(plr, device, cost) ->
            dialogue.npc(AVA, Expression.HAPPY, "Here you are. Be nice to the chicken.").open()
        else -> plr.overlays.closeWindows()
    }
}
