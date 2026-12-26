package game.content.fairyRings

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

/**
 * Stands a ring wherever the map has none. The 377 map marks some of the places with an object without name or options,
 * which the ring replaces.
 */
on(ServerLaunchEvent::class) {
    val id = FairyRings.ringIds.minOrNull() ?: return@on
    for (site in FairyRingSite.entries) {
        if (world.locator.findObjectsOnTile(site.ring) { it.id in FairyRings.ringIds }.isEmpty()) {
            world.addObject(id, site.ring)
        }
    }
}

object1(FairyRings.MARKET_RING) { FairyRings.leaveByMarketRing(plr, gameObject) }

for (ring in FairyRings.ringIds) {
    object1(ring) {
        // In Zanaris itself the way to Zanaris has nowhere to lead, so it asks for another code.
        if (gameObject.position == FairyRingSite.ZANARIS.ring) FairyRingDialogues.configure(plr, gameObject)
        else FairyRings.travel(plr, gameObject, FairyRingSite.ZANARIS.code, dialled = false)
    }
    object2(ring) { FairyRingDialogues.configure(plr, gameObject) }
    object3(ring) {
        val last = FairyRings.lastDestination(plr)
        if (last == null) plr.sendMessage(FairyRings.NO_LAST_MESSAGE)
        else FairyRings.travel(plr, gameObject, last.code)
    }
    object4(ring) { FairyRingDialogues.travelLog(plr, gameObject) }
}
