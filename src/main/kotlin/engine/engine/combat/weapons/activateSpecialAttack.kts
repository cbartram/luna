package engine.combat.weapons

import api.combat.specialAttack.SpecialAttackHandler
import api.predef.*

// Loop through all buttons and make them toggle the special bar when clicked.
for (id in SpecialAttackHandler.BUTTONS) {
    button(id) { plr.combat.specialBar.toggle() }
}