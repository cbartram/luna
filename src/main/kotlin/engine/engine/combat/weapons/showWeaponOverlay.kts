package engine.combat.weapons

import api.combat.CombatHandler.display
import api.combat.CombatHandler.updateModelAnimations
import api.combat.specialAttack.SpecialAttackHandler.specialBarClicks
import api.predef.*
import io.luna.game.event.EventPriority
import io.luna.game.event.impl.EquipmentChangeEvent
import io.luna.game.event.impl.LoginEvent
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.combat.Weapon
import io.luna.game.model.mob.varp.Varp

// Engine level event for weapon equipment changes. Refreshes combat and auto-cast related systems.
on(EquipmentChangeEvent::class, EventPriority.HIGH) {
    if (index == Equipment.WEAPON) {
        val weapon = plr.combat.weapon

        // Resolve new weapon, update combat style interface, update model animations.
        weapon.refreshWeapon()
        weapon.display(newItem?.id)
        weapon.updateModelAnimations()

        // The auto-cast spell is remembered while another weapon is in hand, and goes on with the next staff.
        if (weapon.type in Weapon.STAVES) {
            plr.combat.magic.refreshAutocast()
        }
        plr.combat.specialBar.toggleOff()
        // A granite maul that is put away before its special attack does not strike with the next weapon.
        plr.combat.specialBar.isForced = false
        plr.specialBarClicks = 0
    }

    // Resolve new ammo, if applicable.
    if (index == Equipment.WEAPON || index == Equipment.AMMUNITION) {
        plr.combat.ranged.refreshAmmo(index)
    }
}

// Refresh auto-cast, special attack bar selection, and combat style interface on login.
on(LoginEvent::class) {
    plr.combat.weapon.display(plr.equipment.weapon?.id)
    plr.combat.weapon.updateModelAnimations()
    plr.combat.ranged.refreshAmmo(Equipment.WEAPON)
    plr.sendVarp(Varp(301, 0)) // Deselect special attack bar.
    plr.combat.specialBar.sendEnergy() // The display above only sends it for weapons with a special attack.
    plr.combat.magic.refreshAutocast()
}