package game.skill.smithing.smithBar

import game.obj.crossings.ImportedObjects
import game.content.legendsQuest.LegendsWater

import api.predef.*
import api.predef.ext.*
import game.skill.smithing.BarType
import game.skill.smithing.Smithing
import game.skill.smithing.blurite.Blurite
import game.skill.smithing.limbs.Limbs
import game.skill.smithing.limbs.SmithLimbsAction
import io.luna.game.event.impl.WidgetItemClickEvent.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.net.client.ClientPacketValidator
import io.luna.util.parser.impl.ImportedWidgets

/**
 * Looks up the first [BarType] found in the player's inventory.
 */
fun lookupBar(player: Player): BarType? {
    for (item in player.inventory) {
        if (item != null) {
            val bar = BarType.ID_TO_BAR[item.id]
            if(bar == BarType.SILVER || bar == BarType.GOLD) {
                continue
            }
            if (bar != null && player.smithing.level >= bar.level) {
                return bar
            }
        }
    }
    player.sendMessage("You don't have any metal bars which you have the required level to use.")
    return null
}

/**
 * Starts the [SmithAction] based on the supplied [id] and [amount] of actions.
 */
fun smith(plr: Player, widget: Int, slot: Int, id: Int, amount: Int) {
    val menu = plr.overlays[SmithingInterface::class] ?: return
    val smithItem = SmithingTable.ID_TO_ITEM[id] ?: return
    val smithTable = SmithingTable.ID_TO_TABLE[id] ?: return
    if (smithItem.barType != menu.usingBar || smithTable.widgetId != widget || smithTable.slotId != slot ||
        !ClientPacketValidator.reaches(plr, menu.anvil, InteractionPolicy.STANDARD_SIZE)) return
    // Close the menu now, so another click in the same tick finds it shut and starts nothing.
    plr.overlays.closeWindows(false)
    plr.submitAction(SmithAction(plr, smithTable, smithItem, amount, menu.anvil))
}

/* The button in the head of the smithing interface. */
if (ImportedWidgets.isInCache("anvil")) {
    button(ImportedWidgets.id("anvil.limbs")) {
        plr.overlays[SmithingInterface::class]?.let { menu ->
            Limbs.BY_BAR[menu.usingBar.id]?.let { SmithLimbsAction.open(plr, it, menu.anvil) }
        }
    }
}

/* Intercept widget clicks to start smithing actions. */
on(WidgetItemFirstClickEvent::class)
    .filter { SmithingInterface::class in plr.overlays }
    .then { smith(plr, widgetId, index, itemId, 1) }

on(WidgetItemSecondClickEvent::class)
    .filter { SmithingInterface::class in plr.overlays }
    .then { smith(plr, widgetId, index, itemId, 5) }

on(WidgetItemThirdClickEvent::class)
    .filter { SmithingInterface::class in plr.overlays }
    .then { smith(plr, widgetId, index, itemId, 10) }

/* Intercept events to use hammer and bars on anvils. */
for (anvil in Smithing.ANVIL_OBJECTS) {
    useItem(Smithing.HAMMER).onObject(anvil) {
        if (plr.inventory.contains(Blurite.BAR) && BarType.VALUES.none { plr.inventory.contains(it.id) }) {
            SmithLimbsAction.open(plr, Limbs.BLURITE, gameObject)
            return@onObject
        }
        val bar = lookupBar(plr)
        if (bar != null) {
            plr.overlays.open(SmithingInterface(bar, gameObject))
        }
    }
    for (bar in BarType.VALUES) {
        useItem(bar.id).onObject(anvil) {
            if (bar.id == LegendsWater.GOLD_BAR) LegendsWater.forge(plr, gameObject)
            else plr.overlays.open(SmithingInterface(bar, gameObject))
        }
    }
}

/* The anvil of the Corsair Cove Dungeon offers to smith on a click. */
object1(ImportedObjects.number(2097)) {
    plr.sendMessage("Use a bar on the anvil to smith it.")
}
