package game.content.mosLeHarmless

import api.predef.*
import game.npc.spawn.Townsfolk

for (id in listOf(BillTeach.IN_PUB, BillTeach.ON_ISLAND)) npc1(id) { BillTeach.ashore(plr, targetNpc) }
for (port in BillTeach.Port.entries) npc1(port.npcId) { BillTeach.aboard(plr, port) }

for (id in BillTeach.ladderDirections.keys) object1(id) { BillTeach.climb(plr, gameObject) }

MosLeHarmlessCave.initialize()
object1(MosLeHarmlessCave.entrance()) { MosLeHarmlessCave.enter(plr) }
object2(MosLeHarmlessCave.entrance()) { MosLeHarmlessCave.toggleWarning(plr) }
for (id in MosLeHarmlessCave.exits()) object1(id) { MosLeHarmlessCave.leave(plr) }

// Cavey Davey, who guards the cave.
Townsfolk.talk(mapOf(1052 to "Careful in there. Take a light, and something against the screaming."))
