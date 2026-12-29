package game.npc.spawn.fremennikIsles

import game.npc.spawn.ImportedShop
import io.luna.game.model.item.shop.Shop

/*
 * The shops of Neitiznot and Jatizso, with the stock and the prices of the Old School wiki.
 */

/**
 * The shops of Jatizso sell above the value of their goods, and the price moves fast with the stock.
 */
val JATIZSO_PRICES = Shop.StockPricing(0.7, 0.03, 1.1)

ImportedShop.create("Neitiznot supplies.", 1884, pricing = Shop.StockPricing(0.25, 0.01, 1.05)) {
    946 x 10 every 10 // Knife
    2347 x 10 every 10 // Hammer
    1734 x 10 every 10 // Thread
    1733 x 10 every 10 // Needle
    1351 x 10 every 10 // Bronze axe
    1759 x 100 every 10 // Ball of wool
}

ImportedShop.create("Armour Shop", 1943, pricing = JATIZSO_PRICES) {
    1109 x 4 every 100 // Mithril chainbody
    1143 x 4 every 100 // Mithril med helm
    1159 x 4 every 100 // Mithril full helm
    1181 x 4 every 100 // Mithril sq shield
    1197 x 4 every 100 // Mithril kiteshield
    1071 x 4 every 100 // Mithril platelegs
    1085 x 4 every 100 // Mithril plateskirt
    1121 x 4 every 100 // Mithril platebody
}

ImportedShop.create("Ore store", 1941, pricing = JATIZSO_PRICES) {
    436 x 20 every 10 // Copper ore
    438 x 10 every 10 // Tin ore
    440 x 10 every 10 // Iron ore
    442 x 5 every 10 // Silver ore
    453 x 10 every 10 // Coal
    444 x 5 every 10 // Gold ore
    447 x 0 every 10 // Mithril ore
    449 x 0 every 10 // Adamantite ore
}

ImportedShop.create("Weapons galore", 1944, pricing = JATIZSO_PRICES) {
    1299 x 4 every 100 // Mithril longsword
    1343 x 4 every 100 // Mithril warhammer
    1369 x 4 every 100 // Mithril battleaxe
    3099 x 4 every 100 // Mithril claws
    1315 x 4 every 100 // Mithril 2h sword
}

ImportedShop.create("Flosi's Fishmongers", 1942, pricing = JATIZSO_PRICES) {
    377 x 5 every 10 // Raw lobster
    359 x 20 every 10 // Raw tuna
    331 x 20 every 10 // Raw salmon
    341 x 20 every 10 // Raw cod
    383 x 0 every 10 // Raw shark
}

ImportedShop.create("Keepa Kettilon's store", 1945, pricing = JATIZSO_PRICES) {
    361 x 20 every 5 // Tuna
    329 x 20 every 10 // Salmon
    339 x 20 every 10 // Cod
    379 x 10 every 10 // Lobster
    373 x 0 every 5 // Swordfish
    385 x 0 every 1 // Shark
}

// Vanligga Gastfrihet has no option to trade, so talking to her offers the goods.
ImportedShop.create("Contraband yak produce.", 1990, pricing = JATIZSO_PRICES) {
    8006 x 25 every 100 // Yak-hide
    8014 x 50 every 100 // Raw yak meat
    8016 x 50 every 100 // Hair
    8008 x 10 every 100 // Cured yak-hide
}
