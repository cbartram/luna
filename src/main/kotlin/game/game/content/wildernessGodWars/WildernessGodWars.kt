package game.content.wildernessGodWars

import api.predef.*
import game.obj.crossings.ImportedObjects
import game.skill.agility.AgilityAction
import game.skill.agility.AgilityStep
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * The obstacles of the Wilderness God Wars Dungeon, between the empty cavern and its two crevices down to the armies,
 * and the noted bars that the aviansies drop there. The cave and the crevices are in `Entrance`.
 *
 * @author cbartram
 */
object WildernessGodWars {

    /** The cave with the armies and the empty cavern above it. */
    val AREA: Area = Area.of(3008, 10112, 3071, 10175)

    /** The Agility level of the jutting wall. */
    const val AGILITY_LEVEL = 60

    /** The Strength level of the boulder. */
    const val STRENGTH_LEVEL = 60

    /** The Old School number of the boulder. */
    const val BOULDER = 6621

    /** The two sides of the jutting wall. */
    val WALL_NORTH = Position(3066, 10149, 3)
    val WALL_SOUTH = Position(3066, 10147, 3)

    /** The two sides of the boulder. */
    val BOULDER_EAST = Position(3055, 10165, 3)
    val BOULDER_WEST = Position(3052, 10165, 3)

    /** The number of the jutting wall in the cache. */
    fun juttingWall(): Int = ImportedObjects.number(26768)

    /** The Ecumenical key. */
    const val KEY = 8202

    /** Every monster of the dungeon leaves a key in one of this many kills. */
    const val KEY_CHANCE = 60

    /** How many keys a player can own before no more drop. */
    const val MOST_KEYS = 3

    private const val ADAMANTITE_BAR = 2361
    private const val NOTED_ADAMANTITE_BAR = 2362

    /** Squeezes past the jutting wall to its other side. */
    fun passWall(plr: Player) {
        if (plr.agility.level < AGILITY_LEVEL) {
            plr.sendMessage("You need an Agility level of $AGILITY_LEVEL to get past this wall.")
            return
        }
        move(plr, if (plr.position.y > WALL_SOUTH.y + 1) WALL_SOUTH else WALL_NORTH, ShortcutMoves.ENTER_HOLE)
    }

    /** Heaves the boulder aside and gets to its other side. */
    fun moveBoulder(plr: Player) {
        if (plr.strength.level < STRENGTH_LEVEL) {
            plr.sendMessage("You need a Strength level of $STRENGTH_LEVEL to move this boulder.")
            return
        }
        move(plr, if (plr.position.x > BOULDER_WEST.x) BOULDER_WEST else BOULDER_EAST, -1)
    }

    /** What [npc] leaves behind for [item]: the aviansies of this dungeon drop their adamantite bars noted. */
    fun dropped(npc: Npc, item: Item): Item =
        if (item.id == ADAMANTITE_BAR && npc.position in AREA) Item(NOTED_ADAMANTITE_BAR, item.amount) else item

    /**
     * The key that the death of [npc] gives [player], if any. Only a real player gets one, and only with fewer than
     * [MOST_KEYS] keys in the inventory and bank. The [roll] is below [KEY_CHANCE], and 0 wins.
     */
    fun key(player: Player, npc: Npc, roll: Int = rand().nextInt(KEY_CHANCE)): Item? {
        if (roll != 0 || player.isBot || npc.position !in AREA) return null
        if (player.inventory.computeAmountForId(KEY) + player.bank.computeAmountForId(KEY) >= MOST_KEYS) {
            player.sendMessage("You already have enough of these.")
            return null
        }
        return Item(KEY)
    }

    private fun move(plr: Player, to: Position, animation: Int) {
        plr.submitAction(AgilityAction(plr, listOf(AgilityStep(to, 2, animation = animation, jump = true)), null,
                                       valid = { ShortcutMoves.active(plr) }))
    }
}
