package game.item.consumable.potion

import api.predef.*

// The "Drink" of the stamina and super combat potions, from four doses to one, answers until the potions have effects.
// An id leaves this list together with the change that registers its effect, or both listeners run.
for (id in listOf(7985, 7987, 7989, 7991, 7993, 7995, 7997, 7999)) {
    item1(id) { plr.sendMessage("Nothing interesting happens.") }
}
