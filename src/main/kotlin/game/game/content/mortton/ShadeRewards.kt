package game.content.mortton

import api.predef.itemDef
import game.content.treasureTrails.TrailClues
import game.content.treasureTrails.TrailTier
import game.content.treasureTrails.TreasureTrails
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import kotlin.random.Random

/**
 * Cremation offerings and the catacomb chests their keys open.
 *
 * @author lare96
 */
object ShadeRewards {
    const val LOAR_REMAINS = 3396
    const val PHRIN_REMAINS = 3398
    const val FINE_CLOTH = 3470
    const val COINS = 995
    const val SWAMP_PASTE = 1941
    const val RIYL_REMAINS = 3400
    const val ASYN_REMAINS = 3402
    const val FIYR_REMAINS = 3404
    val remains = setOf(LOAR_REMAINS, PHRIN_REMAINS, RIYL_REMAINS, ASYN_REMAINS, FIYR_REMAINS)

    fun heatRequired(remains: Int) = when (remains) {
        RIYL_REMAINS -> 1
        ASYN_REMAINS -> 2
        FIYR_REMAINS -> 3
        else -> 0
    }

    fun prayerXp(remains: Int) = when (remains) {
        LOAR_REMAINS -> 25.0
        PHRIN_REMAINS -> 37.5
        RIYL_REMAINS -> 52.5
        ASYN_REMAINS -> 70.0
        FIYR_REMAINS -> 90.0
        else -> error("Unsupported shade remains: $remains")
    }
    val bronzeKeys = 3450..3454
    val steelKeys = 3455..3459
    val silverKeys = 3465..3469
    val keys = bronzeKeys.first..silverKeys.last
    private const val FIRST_CHEST = 4111
    val chests = FIRST_CHEST..(FIRST_CHEST + keys.count() - 1)

    fun keyForChest(chest: Int): Int = keys.first + chest - FIRST_CHEST

    fun chestForKey(key: Int): Int = FIRST_CHEST + key - keys.first

    fun cremation(remains: Int, random: Random = Random.Default): Item {
        val roll = random.nextInt(1000)
        return when (remains) {
            LOAR_REMAINS -> if (roll < 790) Item(random.nextInt(3450, 3453))
                            else Item(COINS, random.nextInt(400, 501))
            PHRIN_REMAINS -> when {
                roll < 665 -> Item(random.nextInt(3455, 3458))
                roll < 790 -> Item(random.nextInt(3453, 3455))
                else -> Item(COINS, random.nextInt(600, 701))
            }
            RIYL_REMAINS -> when {
                roll < 665 -> Item(random.nextInt(3460, 3463))
                roll < 790 -> Item(random.nextInt(3458, 3460))
                else -> Item(COINS, random.nextInt(700, 801))
            }
            ASYN_REMAINS -> when {
                roll < 508 -> Item(random.nextInt(3465, 3468))
                roll < 790 -> Item(random.nextInt(3463, 3465))
                else -> Item(COINS, random.nextInt(800, 901))
            }
            FIYR_REMAINS -> if (roll < 790) Item(random.nextInt(3465, 3470))
                            else Item(COINS, random.nextInt(2200, 3201))
            else -> error("Unsupported shade remains: $remains")
        }
    }

    /**
     * The reward, the coins and the swamp paste of the chest that [key] opens for [player].
     */
    fun chest(player: Player, key: Int, random: Random = Random.Default): List<Item> {
        require(key in keys)
        val colour = (key - keys.first) % 5
        val (table, coinRoll, paste) = when (key) {
            in bronzeKeys -> Triple(ShadeChestTables.BRONZE, 400..600, 5..10)
            in steelKeys -> Triple(ShadeChestTables.STEEL, 900..1100, 15..30)
            in silverKeys -> Triple(ShadeChestTables.SILVER, 3600..7000, 25..40)
            else -> Triple(ShadeChestTables.BLACK, 1500..2000, 25..40)
        }
        val treasure = roll(table, colour, random) { clue(player, it) }
        val coins = (coinRoll.random(random) - itemDef(treasure.id).value * treasure.amount) / 3
        return buildList {
            add(treasure)
            if (coins > 0) add(Item(COINS, coins))
            add(Item(SWAMP_PASTE, paste.random(random)))
        }
    }

    /**
     * One reward of [table] for a key of the colour [colour]. [clue] turns a clue entry into the scroll, or `null` if no
     * scroll can be given, which rolls among the other rewards.
     */
    fun roll(table: List<ShadeChestTables.Loot>, colour: Int, random: Random, clue: (Int) -> Item?): Item {
        var choices = table
        while (true) {
            var roll = random.nextInt(choices.sumOf { it.weights[colour] })
            val loot = choices.first {
                roll -= it.weights[colour]
                roll < 0
            }
            if (loot.id >= 0) return Item(loot.id, loot.amount.random(random))
            clue(loot.id)?.let { return it }
            choices = table.filter { it.id >= 0 }
        }
    }

    private fun clue(player: Player, id: Int): Item? {
        val tier = when (id) {
            ShadeChestTables.EASY_CLUE -> TrailTier.EASY
            ShadeChestTables.MEDIUM_CLUE -> TrailTier.MEDIUM
            else -> TrailTier.HARD
        }
        val template = TrailClues.all.first { it.tier == tier }
        return TreasureTrails.nativeDrop(player, -1, Item(template.id))
    }
}
