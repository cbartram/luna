package game.npc.spawn.slepe

import api.predef.*
import game.npc.spawn.Townsfolk
import io.luna.util.parser.impl.ImportedNpcs

// The people of the Sisterhood Sanctuary below Slepe. The oathbreakers have sworn not to speak, so their lord does.
Townsfolk.talk(mapOf(
    9400 to "My brothers keep silent, for they swore to. I swore to do the talking. I sometimes think that I drew the short straw.",
    9404 to "I came for demons, and there are demons. Small ones, mostly. It is a start.",
    9405 to "These halls were ours before they were hers. We are only here to dust.",
    9406 to "Mind the big demons over there. They were not on the plan when we built the place.",
    9407 to "Listen. No, listen. That is the sound of three hundred people asleep, and one who is not.",
    9408 to "Another one goes out, another one gets lit. Out, lit, out, lit. Are you real? Please don't blow on anything.",
    9409 to "A pinch more ash, I think. Or less. My master always said that potions are just spells for people who cannot aim.",
    9410 to "I'm not lost! I am, er, guarding this wall. You wouldn't happen to know which way is out?",
    9459 to "I followed her over an ocean to end this. Let her sleep for now. We are not ready to wake her.",
    9473 to "Our founder lies in that coffin. Some nights I am sure that I hear her turn over.",
    9509 to "A tune for the road? I know a merry one about being buried alive.",
    9510 to "Answers cost ten coins. That one was free. The next one isn't.",
    9824 to "Do not touch the bottles. Do not smell the bottles. If you drank from one of the bottles, go and stand over there."))

for (oathbreaker in 9401..9403) {
    npc1(ImportedNpcs.npc(oathbreaker)) { plr.sendMessage("The oathbreaker looks at you and says nothing.") }
}

// TODO Add the fight against the Nightmare (luna #90). Until then nobody can wake her.
val NIGHTMARE = ImportedNpcs.npc(9460)
npc1(NIGHTMARE) { plr.sendMessage("You reach out to her, but something tells you that this is not the time to wake her.") }
npc3(NIGHTMARE) { plr.sendMessage("The Nightmare is fast asleep.") }
