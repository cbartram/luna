package game.npc.spawn.witchaven

import api.predef.*
import game.npc.spawn.ImportedShop
import game.npc.spawn.Townsfolk
import io.luna.game.model.item.shop.Shop
import io.luna.util.parser.impl.ImportedNpcs

// The people of Witchaven and Lovecraft's Tackle.
// TODO Add the Slug Menace, which the village is part of.
Townsfolk.talk(listOf(6245, 6246, 6247),
               "Ha! Try worrying about how you feed a family with no job.",
               "It's nothing, stranger. No need to concern yourself.",
               "Spare a coin, mister?",
               "Can you believe they did this to us?")

Townsfolk.talk(mapOf(
    6243 to "Well hello there; welcome to our little village. Pray, stay awhile.",
    6244 to "The blessings of Saradomin be with you, child.",
    6252 to "Hello there!"))

ImportedShop.create("Lovecraft's Tackle", 4789, pricing = Shop.StockPricing(0.5, 0.02), slot = 4, greets = false) {
    303 x 5 every 100 // Small fishing net
    307 x 5 every 100 // Fishing rod
    309 x 5 every 100 // Fly fishing rod
    311 x 2 every 400 // Harpoon
    301 x 2 every 400 // Lobster pot
    313 x 1500 every 1 // Fishing bait
    314 x 1000 every 1 // Feather
    317 x 0 every 300 // Raw shrimps
    327 x 200 every 1 // Raw sardine
    345 x 0 every 900 // Raw herring
    321 x 0 every 1200 // Raw anchovies
    335 x 0 every 1500 // Raw trout
    349 x 0 every 1800 // Raw pike
    331 x 0 every 2100 // Raw salmon
    359 x 0 every 2300 // Raw tuna
    377 x 0 every 2600 // Raw lobster
    371 x 0 every 2900 // Raw swordfish
}

npc1(ImportedNpcs.npc(4789)) {
    plr.newDialogue()
        .npc(targetNpc.id, "Well hello there; welcome to our little village. Pray, stay awhile.")
        .open()
}
