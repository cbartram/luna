package game.npc.spawn.yanille

import api.predef.*
import io.luna.game.model.mob.block.PlayerAppearance
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Professor Imblewyn, the gnome who studies magic in the Wizards' Guild.
 */
npc1(ImportedNpcs.npc(2561)) {
    val address = if (plr.appearance.get(PlayerAppearance.GENDER) == 0) "lad" else "lass"
    plr.newDialogue()
        .player("I didn't realise gnomes were interested in magic.")
        .npc(targetNpc.id, "Gnomes are interested in everything, $address.")
        .player("Of course.")
        .npc(targetNpc.id, "We have a saying, 'Curiosity killed the cat'.",
             "But cats aren't clever enough to understand", "what they find. Gnomes are.")
        .open()
}
