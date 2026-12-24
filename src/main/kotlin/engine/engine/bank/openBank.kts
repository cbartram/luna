package engine.bank

import api.predef.*
import engine.exchange.ExchangeDesk
import game.content.bankPin.BankPin
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.mob.Player

/**
 * Load all banking NPC dialogues and bank object actions.
 */
on(ServerLaunchEvent::class) {

    // Load all banking npcs and make them initialize dialogues.
    Banking.loadBankingNpcs()
    for (id in Banking.bankingNpcs - Banking.scriptedBankers) {
        npc1(id, { _, _ -> Banking.BANKER_POLICY }) { openDialogue(plr, id) }
        npc2(id, { _, _ -> Banking.BANKER_POLICY }) { plr.bank.open() }
    }

    // "Collect" is the third option of every banker, and of every bank object.
    for (id in Banking.bankingNpcs) {
        npc3(id, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.collect(plr) }
    }

    // Load all banking objects, make them open the bank.
    Banking.loadBankingObjects()
    for (id in Banking.bankingObjects) {
        val questBank = QuestBank.forObject(id)

        object3(id) {
            if (questBank?.passes(plr) != false) ExchangeDesk.collect(plr)
        }

        // Add listeners for "Use"
        object1(id) {
            if (questBank?.passes(plr) == false) return@object1
            // A chest has no banker to talk to.
            if (Banking.bankingDefinition(id)?.let(Banking::isBankChest) == true) {
                plr.bank.open()
                return@object1
            }
            val npc = world.locator.findViewableNpcs(plr) { Banking.bankingNpcs.contains(it.id) }.firstOrNull()
            if (npc != null) {
                openDialogue(plr, npc.id)
            } else {
                // Use default banker if no NPC is nearby.
                openDialogue(plr, Banking.DEFAULT_BANKER)
            }
        }

        // Add listeners for "Use-quickly" and "Bank"
        if (Banking.bankingDefinition(id)?.let(Banking::hasQuickOption) == true) {
            object2(id) {
                if (questBank?.passes(plr) != false) plr.bank.open()
            }
        }
    }
}

// Arnold Lydspor keeps the Piscatoris Fishing Colony's bank. His "Bank" is the third click, after "Trade", so he has no
// "Collect".
// TODO Once Swan Song is added, his bank only opens once the quest is done.
npc3(3824) { plr.bank.open() }

// Gundai keeps the bank of the Mage Arena. His other clicks are in mageArenaHandlers.kts.
npc3(902) { ExchangeDesk.collect(plr) }

/**
 * Opens the NPC main banker dialogue.
 */
fun openDialogue(plr: Player, id: Int) {
    val dialogue = plr.newDialogue().npc(id, "Good day, how may I help you?")
    if (ExchangeDesk.hasCollectionBox(plr)) {
        // A menu holds five options, so the question about the old name is only asked from "What is this place?".
        dialogue.options("I'd like to access my bank account, please.", { accessAccountDialogue(it) },
                         "I'd like to check my PIN settings.", { pinSettingsDialogue(it) },
                         ExchangeDesk.COLLECT_OPTION, { ExchangeDesk.collectDialogue(it) },
                         "What is this place?", { areaInfoDialogue(it, id) },
                         "How can I save space with banknotes?", { banknoteInfoDialogue(it, id) })
    } else {
        dialogue.options("I'd like to access my bank account, please.", { accessAccountDialogue(it) },
                         "I'd like to check my PIN settings.", { pinSettingsDialogue(it) },
                         "What is this place?", { areaInfoDialogue(it, id) },
                         "How can I save space with banknotes?", { banknoteInfoDialogue(it, id) },
                         "Didn't you used to be called the bank of Varrock?", { oldNameInfoDialogue(it, id) })
    }
    dialogue.open()
}

/**
 * Explains existing bank withdrawals and the cape merchants' Wilderness exchange.
 */
fun banknoteInfoDialogue(plr: Player, id: Int) {
    plr.newDialogue()
        .player("How can I save space with banknotes?")
        .npc(id, "Deposit your items, then select Note in your bank", "before withdrawing them. Items with a banknote", "form stack together as notes in your inventory.")
        .npc(id, "Wilderness team-cape sellers can also note items.", "Use an unnoted item on one to exchange all copies", "for free. Those notes stay with you and remain at risk.")
        .open()
}

/**
 * Opens the sub-dialogue for accessing the bank.
 */
fun accessAccountDialogue(plr: Player) {
    plr.newDialogue()
        .player("I'd like to access my bank account, please.")
        .then { plr.bank.open() }
        .open()
}

/**
 * Opens the sub-dialogue for the Bank PIN settings.
 */
fun pinSettingsDialogue(plr: Player) {
    plr.newDialogue()
        .player("I'd like to check my PIN settings.")
        .then { BankPin.openSettings(plr) }
        .open()
}

/**
 * Opens the sub-dialogue for learning about the area.
 */
fun areaInfoDialogue(plr: Player, id: Int) {
    plr.newDialogue()
        .player("What is this place?")
        .npc(id, "This is a branch of the bank of Runescape. We have", "branches in many towns.")
        .options("And what do you do?", {
            plr.newDialogue()
                .player("And what do you do?")
                .npc(id, "We will look after your items and money for you.",
                     "Leave your valuables with us if you want to keep them",
                     "safe.").open()
        }, "Didn't you used to be called the bank of Varrock?", {
                     plr.newDialogue()
                         .player("Didn't you used to be called the bank of Varrock?")
                         .npc(id, "Yes we did, but people kept on coming into our",
                              "branches outside of Varrock and telling us that our",
                              "signs were wrong. They acted as if we didn't know",
                              "what town we were in or something.").open()
                 }).open()
}

/**
 * Opens the sub-dialogue for learning about the previous name.
 */
fun oldNameInfoDialogue(plr: Player, id: Int) {
    plr.newDialogue()
        .player("Didn't you used to be called the bank of Varrock?")
        .npc(id, "Yes we did, but people kept on coming into our",
             "branches outside of Varrock and telling us that our",
             "signs were wrong. They acted as if we didn't know",
             "what town we were in or something.")
        .open()
}
