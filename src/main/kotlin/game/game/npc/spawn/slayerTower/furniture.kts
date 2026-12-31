package game.npc.spawn.slayerTower

import api.predef.*
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrances
import game.player.Sound

/**
 * The closed wardrobe of the Slayer Tower.
 */
val WARDROBE = 388

/**
 * The wardrobes that stand or were left open.
 */
val OPEN_WARDROBES = listOf(389, 390)

/**
 * How long a wardrobe stays open or shut after somebody used it, in ticks.
 */
val SWAP_TICKS = 300

object1(WARDROBE) {
    if (Entrances.replace(gameObject, OPEN_WARDROBES.first(), SWAP_TICKS)) {
        plr.playSound(Sound.CUPBOARD_OPEN)
    }
}

for (id in OPEN_WARDROBES) {
    object2(id) { plr.sendMessage("You search the wardrobe but find nothing.") }
    object3(id) { Entrances.replace(gameObject, WARDROBE, SWAP_TICKS) }
}

/**
 * How rarely a chest of the basement looks as if it holds the teddy bear, one in this many searches.
 */
val TEDDY_BEAR_CHANCE = 10

// The chests of the basement
object1(ImportedObjects.number(30185)) {
    if (rand(1, TEDDY_BEAR_CHANCE) == 1) {
        plr.sendMessage("For a moment you think you've found Zamorak's teddy bear, but the chest is empty.")
    } else {
        plr.sendMessage("You search the chest but find nothing.")
    }
}

// The coffin of the basement
object1(ImportedObjects.number(3577)) { plr.sendMessage("The lid of the coffin will not move.") }
