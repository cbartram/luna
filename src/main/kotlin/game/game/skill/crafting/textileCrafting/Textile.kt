package game.skill.crafting.textileCrafting

import game.skill.fletching.crossbow.Crossbow
import io.luna.game.model.item.Item

/**
 * Represents a textile based material.
 *
 * @author lare96
 */
enum class Textile(val rawItem: Item, val processedItem: Item, val level: Int, val exp: Double, val type: TextileType) {
    // Spinning wheel
    BALL_OF_WOOL(rawItem = Item(1737),
                 processedItem = Item(1759),
                 level = 1,
                 exp = 2.5,
                 type = TextileType.SPINNING_WHEEL),
    BOWSTRING(rawItem = Item(1779),
              processedItem = Item(1777),
              level = 10,
              exp = 15.0,
              type = TextileType.SPINNING_WHEEL),
    MAGIC_STRING(rawItem = Item(6051),
                 processedItem = Item(6038),
                 level = 19,
                 exp = 30.0,
                 type = TextileType.SPINNING_WHEEL),
    CROSSBOW_STRING(rawItem = Item(8113),
                    processedItem = Item(Crossbow.STRING),
                    level = 10,
                    exp = 15.0,
                    type = TextileType.SPINNING_WHEEL),
    OAK_ROOTS(rawItem = Item(6043),
              processedItem = Item(Crossbow.STRING),
              level = 10,
              exp = 15.0,
              type = TextileType.SPINNING_WHEEL),
    WILLOW_ROOTS(rawItem = Item(6045),
                 processedItem = Item(Crossbow.STRING),
                 level = 10,
                 exp = 15.0,
                 type = TextileType.SPINNING_WHEEL),
    MAPLE_ROOTS(rawItem = Item(6047),
                processedItem = Item(Crossbow.STRING),
                level = 10,
                exp = 15.0,
                type = TextileType.SPINNING_WHEEL),
    YEW_ROOTS(rawItem = Item(6049),
              processedItem = Item(Crossbow.STRING),
              level = 10,
              exp = 15.0,
              type = TextileType.SPINNING_WHEEL),
    MAGIC_ROOTS(rawItem = Item(6051),
                processedItem = Item(Crossbow.STRING),
                level = 10,
                exp = 15.0,
                type = TextileType.SPINNING_WHEEL),
    ROPE(rawItem = Item(8016),
         processedItem = Item(954),
         level = 30,
         exp = 25.0,
         type = TextileType.SPINNING_WHEEL),

    // Loom
    CLOTH(rawItem = Item(1759, 4),
          processedItem = Item(3224),
          level = 10,
          exp = 12.0,
          type = TextileType.LOOM),
    EMPTY_SACK(rawItem = Item(5931, 4),
               processedItem = Item(5418),
               level = 21,
               exp = 38.0,
               type = TextileType.LOOM),
    BASKET(rawItem = Item(5933, 6),
           processedItem = Item(5376),
           level = 36,
           exp = 56.0,
           type = TextileType.LOOM);

    companion object {

        /**
         * A map of [rawItem] IDs to what they can be made into.
         */
        val RAW_IDS_TO_TEXTILES: Map<Int, List<Textile>> = values().groupBy { it.rawItem.id }

        /**
         * A map of [processedItem] IDs to the ways to make them.
         */
        val PROCESSED_IDS_TO_TEXTILES: Map<Int, List<Textile>> = values().groupBy { it.processedItem.id }

        /**
         * What bots make. They make no crossbows, so they have no use for the strings and nobody would buy so many.
         */
        val BOT_TEXTILES: List<Textile> = values().filter { it.processedItem.id != Crossbow.STRING }

        /**
         * An array of spinning wheel based processed items.
         */
        val SPINNING_WHEEL_PROCESSED_IDS = values().filter { it.type == TextileType.SPINNING_WHEEL }.map { it.processedItem.id }.distinct().toIntArray()

        /**
         * The names of [SPINNING_WHEEL_PROCESSED_IDS]. The dialogue would cut the first word off the item names.
         */
        val SPINNING_WHEEL_LABELS = arrayOf("Wool", "Bow string", "Magic string", "Crossbow", "Rope")

        /**
         * An array of loom based processed items.
         */
        val LOOM_PROCESSED_IDS = values().filter { it.type == TextileType.LOOM }.map { it.processedItem.id }.toIntArray()
    }
}