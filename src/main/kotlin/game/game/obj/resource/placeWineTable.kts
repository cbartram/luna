package game.obj.resource

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.Position
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType

/**
 * The table with the wine of Zamorak in the Chaos Temple of level 38, two tiles wide, between the candles on the north
 * side. The map has none.
 */
val WINE_TABLE = 595

on(ServerLaunchEvent::class) {
    world.addObject(WINE_TABLE, Position(2950, 3824), ObjectType.DEFAULT, ObjectDirection.WEST)
}
