package game.skill.farming

import api.predef.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

// Before the server is ready, so that the bots' web walk data knows the patches
on(ServerLaunchEvent::class) {
    AddedPatches.place(world)
}
