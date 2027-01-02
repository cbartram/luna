package game.skill.magic.teleportSpells

import api.predef.*
import game.content.plagueCity.PlagueCity
import game.content.randomEvents.RandomEvents
import game.content.revenantCaves.CaveTeleport.Companion.submitTeleport
import game.skill.magic.Magic.findLandingTile
import game.skill.magic.teleportSpells.TeleportAction.Companion.teleportDelay
import io.luna.util.StringUtils

/**
 * Spellbook teleports with general-event entry points in Lost City's supplied teleport script.
 * Item, travel and other spellbook teleports retain their existing general timer.
 */
val generalEventSpells = setOf(TeleportSpell.VARROCK, TeleportSpell.LUMBRIDGE, TeleportSpell.FALADOR,
    TeleportSpell.CAMELOT, TeleportSpell.ARDOUGNE, TeleportSpell.WATCHTOWER)

button(HomeTeleport.BUTTON) {
    if (plr.teleportDelay.ready(2)) {
        HomeTeleport.cast(plr)
    }
}

/* Intercept all button clicks.*/
for (spell in TeleportSpell.VALUES) {
    button(spell.button) {
        if (spell == TeleportSpell.ARDOUGNE && !PlagueCity.mayCastArdougneTeleport(plr)) {
            plr.sendMessage("You need to read Edmond's scroll from Plague City before casting this spell.")
            return@button
        }
        if (plr.teleportDelay.ready(2)) { // So player can't button spam.
            plr.submitTeleport(object : TeleportAction(plr,
                                                       spell.level,
                                                       spell.xp,
                                                       findLandingTile(spell.destination, TeleportSpell.LANDING_RADIUS),
                                                       spell.style,
                                                       spell.requirements,
                                                       spellbook = spell.style.spellbook) {
                override fun beforeLock(): Boolean = super.beforeLock() &&
                    (spell !in generalEventSpells || !RandomEvents.offerGeneral(plr))

                override fun onTeleport() {
                    plr.sendMessage("You teleport to ${StringUtils.capitalize(spell.displayName)}.")
                }
            })
        }
    }
}
