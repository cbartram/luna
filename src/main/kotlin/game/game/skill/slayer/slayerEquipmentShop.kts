package game.skill.slayer

import api.bot.zone.SubZone
import api.shop.dsl.ShopHandler
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy

// Create the slayer equipment shop.
ShopHandler.create("Slayer Equipment") {
    botAccess {
        npcSeller(4, SlayerMaster.TURAEL.id, subZone = SubZone.TURAEL)
        npcSeller(4, SlayerMaster.MAZCHNA.id, subZone = SubZone.CANIFIS_MAIN)
        npcSeller(4, SlayerMaster.VANNAKA.id, subZone = SubZone.EDGEVILLE_DUNGEON)
        npcSeller(4, SlayerMaster.CHAELDAR.id, subZone = SubZone.ZANARIS_MAIN)
        npcSeller(4, SlayerMaster.DURADEL.id, area = SimpleBoxArea.of(2864, 2977, 2874, 2987, 1))
        npcSeller(5, SlayerMaster.KRYSTILIA.id, subZone = SubZone.EDGEVILLE_JAIL)
    }
    buy = BuyPolicy.EXISTING
    restock = RestockPolicy.DEFAULT
    currency = Currency.COINS

    sell {
        4155 x 50 // Enchanted gem
        "Mirror shield" x 100
        4158 x 50 // Leaf-bladed spear
        4160 x 50000 // Broad arrows
        "Bag of salt" x 5000
        "Rock hammer" x 50
        "Facemask" x 50
        "Earmuffs" x 50
        "Nose peg" x 50
        8001 x 50 // Witchwood icon
        "Slayer's staff" x 50
        "Spiny helmet" x 50
        6664 x 5000 // Fishing explosive
        6696 x 5000 // Ice cooler
        6720 x 50 // Wearable Slayer gloves; the same name also belongs to the skill-guide icon.
        "Unlit bug lantern" x 50
        7421 x 50 // Fungicide spray 10
        7432 x 5000 // Fungicide
    }
}
