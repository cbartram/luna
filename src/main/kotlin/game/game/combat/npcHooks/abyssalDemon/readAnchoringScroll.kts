package game.combat.npcHooks.abyssalDemon

import api.predef.*

/**
 * Asks before the scroll is used up, because its effect is permanent and it can be sold.
 */
item1(TeleportAnchoring.SCROLL) {
    plr.newDialogue().options(
        "Read the scroll. This uses it up.", { TeleportAnchoring.read(it, index) },
        "Keep it.", {}
    ).open()
}
