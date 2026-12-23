package game.obj.entrances

import api.predef.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

on(ServerLaunchEvent::class) { GwenithBoat.place() }

for (id in GwenithBoat.ids()) {
    object1(id) {
        if (gameObject.position == GwenithBoat.POSITION) GwenithBoat.row(plr)
        else plr.sendMessage("Nothing interesting happens.")
    }
}
