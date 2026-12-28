package game.content.miningCamp

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerReadyEvent

// The guards of the desert mining camp look out for weapons and armour.
on(ServerReadyEvent::class) {
    world.schedule(MiningCampGuards.LOOK_TICKS) { MiningCampGuards.lookAround() }
}
