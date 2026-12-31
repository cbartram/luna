package game.item.consumable.potion

import api.predef.*
import io.luna.game.model.mob.varp.PersistentVarp

/* Leave no empty vials. */
button(VialSmash.ON_BUTTON) { plr.sendVarp(PersistentVarp.VIAL_SMASH, true) }

/* Leave empty vials. */
button(VialSmash.OFF_BUTTON) { plr.sendVarp(PersistentVarp.VIAL_SMASH, false) }
