package game.content.camdozaal

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.util.parser.impl.ImportedNpcs

on(ServerLaunchEvent::class) {
    world.schedule(1) { CamdozaalGolems.process() }
}

for (rubble in CamdozaalGolems.FORMS.keys) {
    npc1(rubble) { CamdozaalGolems.awaken(plr, targetNpc) }
}

// The keeper of the Sacred Forge.
npc1(ImportedNpcs.npc(10702)) {
    plr.sendMessage("Ramarno tells you that only he is left to keep the forge of Camdozaal.")
}

// The ghosts of those who lived in the fortress before the dwarves.
for (ghost in listOf(10704, 10705, 10706)) {
    npc1(ImportedNpcs.npc(ghost)) {
        plr.sendMessage("The ghost speaks of a capital that no longer answers.")
    }
}
