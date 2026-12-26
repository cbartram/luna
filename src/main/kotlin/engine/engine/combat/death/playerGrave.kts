package engine.combat.death

import api.combat.death.PlayerGraves
import api.predef.*
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.LogoutEvent
import io.luna.game.model.`object`.GraveObject

/**
 * Marks the grave of a player while they are online and answers its two options. Only the owner sees the grave, so
 * nobody else can click it.
 */
on(LoginEvent::class) { PlayerGraves.loggedIn(plr) }

on(LogoutEvent::class) { PlayerGraves.unmark(plr) }

// Check.
object1(PlayerGraves.GRAVE_OBJECT) {
    if ((gameObject as? GraveObject)?.owner === plr) PlayerGraves.check(plr)
}

// Loot.
object2(PlayerGraves.GRAVE_OBJECT) {
    if ((gameObject as? GraveObject)?.owner === plr) PlayerGraves.loot(plr)
}
