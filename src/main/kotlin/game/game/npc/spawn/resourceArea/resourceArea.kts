package game.npc.spawn.resourceArea

import api.combat.death.DeathHookHandler
import api.predef.*
import api.predef.ext.*
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The Old School number of Mandrith, who stands outside the gate.
 */
val MANDRITH = ImportedNpcs.npc(6599)

npc1(MANDRITH) {
    plr.newDialogue()
        .player("Who are you and what is this place?")
        .npc(MANDRITH, "My name is Mandrith. My arena holds valuable",
             "resources, and all of it is yours. All I ask is that",
             "you pay the fee at the gate, 7,500 coins.")
        .player("Will others be able to kill me inside?")
        .npc(MANDRITH, "Yes. For the right price, I won't deny anyone access,",
             "even if their intention is to kill you.")
        .open()
}

npc1(Piles.id) { Piles.talk(plr) }
for (item in Piles.ITEMS) {
    useItem(item).onNpc(Piles.id) { Piles.note(plr, item) }
}

npc1(RuniteGolems.rocks) { RuniteGolems.mine(plr, targetNpc) }

// The rocks are left where the golem died, which the rest of the default death moves it away from.
DeathHookHandler.addNpcHook(RuniteGolems.golem) {
    death { RuniteGolems.leaveRocks(victim, victim.position) }
    DeathHookHandler.defaultNpcHook?.invoke(this)
}
