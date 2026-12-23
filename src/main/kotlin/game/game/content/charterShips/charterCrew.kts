package game.content.charterShips

import api.predef.*

for (id in CharterShips.CREW) {
    npc1(id) { CharterShips.talk(plr, targetNpc) }
}
