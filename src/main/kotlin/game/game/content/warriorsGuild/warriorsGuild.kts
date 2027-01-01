package game.content.warriorsGuild

import api.predef.*
import game.npc.spawn.ImportedShop
import game.npc.spawn.Townsfolk
import game.obj.crossings.AreaCrossing
import game.obj.crossings.ImportedObjects
import io.luna.game.model.item.shop.Shop
import io.luna.util.parser.impl.ImportedNpcs

/**
 * What the doors of the minigames say.
 */
private val NOT_OPEN = "This part of the Warriors' Guild is not open yet."

// TODO Add the minigames and their tokens. Their doors stay shut until then.
for (id in listOf(15658, 15660, 24312, 24315)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage(NOT_OPEN) }
}

// The doors of the magical animators look like those of the cyclops room on the top floor.
for (id in AreaCrossing.WARRIORS_GUILD_CYCLOPES.ids) {
    object1(id, { _, _ -> AreaCrossing.WARRIORS_GUILD_CYCLOPES.policy }) {
        if (gameObject.position.z == 0) {
            plr.sendMessage(NOT_OPEN)
        }
    }
}

Townsfolk.talk(mapOf(
    13613 to "This here is the Warriors' Guild, a place where the strong may train. I decide who is let in.",
    13615 to "Welcome to my humble guild.",
    13616 to "Ahhh, hello there. The shot put is a great test of strength.",
    2459 to "Ello there. I'm Gamfred, the engineer in this here guild.",
    2460 to "Greetings, fellow warrior. I am Ajjat, former black knight and now training officer here.",
    2462 to "Greetings. Welcome you are in the test of combat.",
    2136 to "Mooom!",
    6072 to "Kegs are heavier than they look.",
    6073 to "I keep an eye on the throws.",
    6074 to "I keep an eye on the throws."))

ImportedShop.create("Warrior Guild Armoury", 2471, pricing = Shop.StockPricing(0.6, 0.02, 1.2)) {
    1363 x 5 every 100 // Iron battleaxe
    1365 x 2 every 200 // Steel battleaxe
    1369 x 1 every 3000 // Mithril battleaxe
    1277 x 5 every 100 // Bronze sword
    1279 x 4 every 200 // Iron sword
    1281 x 4 every 400 // Steel sword
    1283 x 3 every 1000 // Black sword
    1285 x 3 every 3000 // Mithril sword
    1287 x 2 every 12000 // Adamant sword
    1291 x 4 every 100 // Bronze longsword
    1293 x 3 every 200 // Iron longsword
    1295 x 3 every 400 // Steel longsword
    1297 x 2 every 1000 // Black longsword
    1299 x 2 every 3000 // Mithril longsword
    1301 x 1 every 12000 // Adamant longsword
    1205 x 10 every 100 // Bronze dagger
    1203 x 6 every 200 // Iron dagger
    1207 x 5 every 400 // Steel dagger
    1217 x 4 every 1000 // Black dagger
    1209 x 3 every 3000 // Mithril dagger
    1211 x 2 every 12000 // Adamant dagger
    1422 x 5 every 100 // Bronze mace
    1420 x 4 every 200 // Iron mace
    1424 x 4 every 400 // Steel mace
    1428 x 3 every 3000 // Mithril mace
    1430 x 2 every 12000 // Adamant mace
    1307 x 4 every 200 // Bronze 2h sword
    1309 x 3 every 300 // Iron 2h sword
    1311 x 2 every 500 // Steel 2h sword
    1313 x 1 every 700 // Black 2h sword
    1315 x 1 every 1000 // Mithril 2h sword
    1317 x 1 every 15000 // Adamant 2h sword
    1103 x 5 every 100 // Bronze chainbody
    1101 x 3 every 200 // Iron chainbody
    1105 x 3 every 400 // Steel chainbody
    1139 x 5 every 100 // Bronze med helm
    1137 x 3 every 200 // Iron med helm
    1141 x 3 every 400 // Steel med helm
}

ImportedShop.create("Warrior Guild Food Shop", 2469, pricing = Shop.StockPricing(0.15, 0.02, 1.2)) {
    333 x 10 every 100 // Trout
    365 x 10 every 100 // Bass
    2289 x 5 every 100 // Plain pizza
    6705 x 10 every 100 // Potato with cheese
    2003 x 10 every 100 // Stew
}

ImportedShop.create("Warrior Guild Potion Shop", 2470, pricing = Shop.StockPricing(0.15, 0.02, 1.2)) {
    115 x 10 every 100 // Strength potion(3)
    121 x 10 every 100 // Attack potion(3)
    133 x 10 every 100 // Defence potion(3)
}
