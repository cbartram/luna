package game.content.feroxEnclave

import api.predef.*
import game.npc.spawn.Townsfolk
import game.obj.crossings.ImportedObjects

object1(ImportedObjects.number(39651)) { RefreshmentPool.drink(plr) }

/* The big cave entrance, which leads to a den that is not there yet. The caverns of the Revenant Caves are in revenantCaves. */
object1(ImportedObjects.number(47141)) { plr.sendMessage("The way is not open yet.") }

Townsfolk.talk(mapOf(
    10377 to "Welcome to Ferox Enclave. Nobody fights inside these walls.",
    10378 to "I keep the peace here. Leave your quarrels at the barrier.",
    6590 to "The chapel is open to all. Drink from the pools if you are weary.",
    10392 to "Welcome to the Old Nite. Sit down and catch your breath.",
    10387 to "One day I will bring down Callisto.",
    10386 to "All I need is a sample of Venenatis's venom.",
    10388 to "Vet'ion will answer to Saradomin.",
    10370 to "The river carries many a traveller."
))

Townsfolk.talk(listOf(10379, 10380, 10381), "There is much to learn about the Wilderness.",
               "Zamorak guides our search.")
