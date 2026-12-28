package game.npc.spawn.sophanem

import game.npc.spawn.Townsfolk

// TODO Contact! does not exist here, so the traders of Sophanem have no shops.
Townsfolk.talk(mapOf(
    6176 to "The plague was hard on all of us. I'm glad to see a new face in the market.",
    6174 to "Mind the flour. It gets everywhere, and so does the sand.",
    4204 to "Good linen keeps you cool by day and warm by night. In the desert you need both.",
    6175 to "A blade left out in the sand soon loses its edge. Look after yours.",
    3875 to "This is the Temple of the Lesser Gods. Icthlarin has the great temple, the others have this one.",
    6173 to "Stone lasts longer than anybody who asks me to cut it.",
    1781 to "That pyramid is where the pharaohs lie. Their tombs are full of traps, so think twice before you pry."))

Townsfolk.talk(listOf(6167, 6168, 6169, 6170),
               "Move along. The city has had trouble enough.",
               "Keep your hands off the tombs.",
               "Welcome to Sophanem, the city of the dead.")
