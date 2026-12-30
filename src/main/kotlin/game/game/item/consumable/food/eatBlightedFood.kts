package game.item.consumable.food

import api.predef.*
import engine.controllers.FeroxEnclave
import game.item.consumable.BlightedItems
import game.player.item.consume.food.Food
import game.player.item.consume.food.Food.Companion.canEat
import game.player.item.consume.food.Food.Companion.lastEat
import game.player.item.consume.food.Food.Companion.lastKarambwan
import io.luna.game.action.impl.ConsumeAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * Eats blighted food with the timers of the ordinary food, so that the two cannot be mixed to eat faster.
 */
fun eatBlighted(plr: Player, food: BlightedFood, index: Int) {
    if (!BlightedItems.worksFor(plr)) {
        plr.sendMessage(BlightedItems.ELSEWHERE)
        return
    }
    val combo = food.timing == Food.KARAMBWAN
    val timer = if (combo) plr.lastKarambwan else plr.lastEat
    plr.submitAction(object : ConsumeAction(plr, timer, food.timing.delay) {
        override fun run(): Boolean = !plr.canEat(food.timing) || super.run()

        override fun execute() {
            if (plr.inventory.remove(index, Item(food.id))) {
                plr.sendMessage("You eat the ${food.title}.")
                plr.animation(Animation(829))
                plr.playSound(food.timing.sound)
                plr.combat.addFoodDelay(if (combo) 2 else 3)
                val healed = food.healed(plr, FeroxEnclave.foughtRecently(plr))
                if (healed > plr.hitpoints.level) {
                    plr.hitpoints.level = healed
                    plr.sendMessage("It heals some health.")
                }
            }
        }
    })
}

for (food in BlightedFood.entries) {
    item1(food.id) { eatBlighted(plr, food, index) }
}
