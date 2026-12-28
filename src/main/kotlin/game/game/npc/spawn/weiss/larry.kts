package game.npc.spawn.weiss

import api.predef.*
import api.predef.ext.*
import game.obj.crossings.WeissBoat
import io.luna.util.parser.impl.ImportedNpcs

// Larry, who sails between the Rellekka shore and Weiss.
val larry = ImportedNpcs.npc(828)

npc1(larry) {
    val toWeiss = plr.position.y < WeissBoat.RELLEKKA_LANDING.y + 100
    plr.newDialogue()
        .npc(targetNpc.id,
             if (toWeiss) "My boat can take you north to Weiss, the village of the ice trolls."
             else "Had enough of the cold? I can take you back to Rellekka.")
        .options("Yes please.", { p ->
                     if (toWeiss) WeissBoat.toWeiss(p) else WeissBoat.toRellekka(p)
                 }, "No thank you.", { p -> p.newDialogue().player("No thank you.").open() })
        .open()
}

// "Travel" is Larry's fourth option, which the client sends as a third click.
npc3(larry) { WeissBoat.travel(plr) }
