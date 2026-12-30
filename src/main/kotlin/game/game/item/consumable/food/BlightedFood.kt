package game.item.consumable.food

import api.predef.*
import game.player.item.consume.food.Food
import io.luna.game.model.mob.Player

/**
 * The blighted food, which can only be eaten where [game.item.consumable.BlightedItems] work. It is not part of [Food],
 * because bots choose what they eat from there without a look at the place.
 *
 * @property id The item identifier.
 * @property title The name in the messages.
 * @property timing The ordinary food that takes as long to eat.
 * @property overheals Whether it can raise the Hitpoints above their level.
 * @author cbartram
 */
enum class BlightedFood(val id: Int,
                        val title: String,
                        val timing: Food,
                        val overheals: Boolean = false) {
    MANTA_RAY(id = 8036, title = "blighted manta ray", timing = Food.MANTA_RAY),
    KARAMBWAN(id = 8038, title = "blighted karambwan", timing = Food.KARAMBWAN),
    ANGLERFISH(id = 8040, title = "blighted anglerfish", timing = Food.SHARK, overheals = true) {
        override fun heal(level: Int) = level / 10 + 2 * (level / 25) + 5 * (level / 93) + 2
    };

    /**
     * How much it heals at a Hitpoints [level].
     */
    open fun heal(level: Int): Int = timing.heal

    /**
     * Returns the Hitpoints that [plr] has after eating it. Nothing heals above the level in a fight between players.
     */
    fun healed(plr: Player, fighting: Boolean): Int {
        val heal = heal(plr.hitpoints.staticLevel)
        val most = plr.hitpoints.staticLevel + if (overheals && !fighting) heal else 0
        return maxOf(plr.hitpoints.level, minOf(plr.hitpoints.level + heal, most))
    }
}
