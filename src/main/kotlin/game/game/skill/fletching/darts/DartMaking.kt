package game.skill.fletching.darts

import api.predef.*
import game.player.Messages
import game.skill.fletching.bolts.FeatheredBolt
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.Attribute

/**
 * Adds feathers to dart tips. Each use makes one immediate batch of up to [Dart.BATCH_AMOUNT] darts, with at most
 * two batches per player per server tick.
 */
object DartMaking {

    private const val MAX_BATCHES_PER_TICK = 2
    private val batchWindow = Attribute(BatchWindow::class.java, ::BatchWindow)

    /**
     * Counts successful batches in a player's current server tick.
     *
     * @author lare96
     */
    private class BatchWindow(var tick: Long = -1, var batches: Int = 0)

    /**
     * Makes one batch of [dart] for [plr] from the feathers and tips in their inventory.
     *
     * @return `true` if any darts were made.
     */
    fun make(plr: Player, dart: Dart): Boolean = attach(plr, dart.level, dart.exp, dart.tip, dart.id, "darts")

    /**
     * Makes one batch of [bolt] for [plr] from the feathers and unfinished bolts in their inventory.
     *
     * @return `true` if any bolts were made.
     */
    fun makeBolts(plr: Player, bolt: FeatheredBolt): Boolean =
        attach(plr, bolt.level, bolt.exp, bolt.unfinished, bolt.id, "bolts")

    /**
     * Attaches a feather to each [part] of one batch, which makes as many of the item [id].
     */
    private fun attach(plr: Player, level: Int, exp: Double, part: Int, id: Int, name: String): Boolean {
        val tick = plr.world.currentTick
        val window = plr.attributes.get(batchWindow)
        if (window.tick != tick) {
            window.tick = tick
            window.batches = 0
        }
        if (window.batches >= MAX_BATCHES_PER_TICK) {
            return false
        }
        if (plr.fletching.level < level) {
            plr.sendMessage("You need a Fletching level of ${level} to attach this.")
            return false
        }
        val inventory = plr.inventory
        val featherCount = inventory.computeAmountForId(Dart.FEATHER)
        val partCount = inventory.computeAmountForId(part)
        val amount = minOf(featherCount, partCount, Dart.BATCH_AMOUNT)
        if (amount == 0) {
            return false
        }
        val freed = (if (featherCount == amount) 1 else 0) + (if (partCount == amount) 1 else 0)
        val needed = if (inventory.contains(id)) 0 else 1
        if (needed > inventory.computeRemainingSize() + freed) {
            plr.sendMessage(Messages.inventoryFull())
            return false
        }
        window.batches++
        inventory.removeAll(listOf(Item(Dart.FEATHER, amount), Item(part, amount)))
        inventory.add(Item(id, amount))
        plr.sendMessage("You finish making $amount $name.")
        plr.fletching.addExperience(exp * amount)
        return true
    }
}
