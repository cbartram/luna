package game.npc.spawn.dorgeshKaan

import game.npc.spawn.ImportedShop
import io.luna.game.model.item.shop.Shop

/*
 * The shops of Dorgesh Kaan, with the stock and the prices of the Old School wiki.
 */

ImportedShop.create("Miltog's Lamps", 2297, pricing = Shop.StockPricing(0.4, 0.03, 1.5)) {
    596 x 15 every 100 // Unlit torch
    4525 x 4 every 100 // Oil lamp
    4535 x 2 every 100 // Oil lantern
    4546 x 1 every 100 // Bullseye lantern
    5014 x 1 every 100 // Mining helmet
    590 x 10 every 100 // Tinderbox
}

ImportedShop.create("Lurgon's General Supplies", 2314, pricing = Shop.StockPricing(0.55, 0.03, 1.3)) {
    596 x 5 every 10 // Unlit torch
    590 x 2 every 100 // Tinderbox
    1931 x 5 every 10 // Pot
    1935 x 2 every 100 // Jug
    1923 x 2 every 50 // Bowl
    1887 x 2 every 50 // Cake tin
    954 x 3 every 50 // Rope
    1785 x 1 every 10 // Glassblowing pipe
}
