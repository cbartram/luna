package game.obj.entrances

import api.predef.*
import api.predef.ext.*

for (id in ScurriusLair.bars()) {
    object1(id) { ScurriusLair.enter(plr) }
    object3(id) { ScurriusLair.peek(plr) }
}

for (id in ScurriusLair.water()) {
    object1(id) { ScurriusLair.leave(plr) }
    object2(id) { ScurriusLair.leave(plr) }
}
