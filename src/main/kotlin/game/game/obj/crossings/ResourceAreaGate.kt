package game.obj.crossings

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import engine.controllers.ResourceArea
import game.skill.agility.AgilityAction
import game.skill.agility.AgilityApproach
import game.skill.agility.AgilityStep
import game.skill.agility.AgilityWalk
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject

/**
 * The gate of the [ResourceArea]. Going in costs [FEE] coins from the inventory each time, going out is free.
 *
 * @author cbartram
 */
internal object ResourceAreaGate {

    /**
     * The Old School number of the gate.
     */
    private const val OBJECT = 26760

    /**
     * The coins that it takes to go in.
     */
    const val FEE = 7_500

    private const val COINS = 995

    /**
     * Whether a player has paid to be inside since they logged in.
     */
    var Player.resourceAreaPaid by Attr.boolean()

    /**
     * The number in the cache of the gate.
     */
    val id: Int by lazy { ImportedObjects.number(OBJECT) }

    /**
     * The policy of a click on the gate.
     */
    val POLICY: InteractionPolicy = InteractionPolicy.STANDARD_SIZE

    /**
     * Takes [plr] through the gate [obj], after walking them to the tile in front of it.
     */
    fun open(plr: Player, obj: GameObject) {
        if (!ShortcutMoves.ready(plr) || obj.state != EntityState.ACTIVE) {
            return
        }
        val leaving = ResourceArea.contains(plr.position)
        val from = if (leaving) ResourceArea.INSIDE else ResourceArea.OUTSIDE
        val begin = {
            if (ShortcutMoves.ready(plr) && plr.position == from) {
                when {
                    leaving -> leave(plr)
                    !canPay(plr) -> refuse(plr)
                    plr.isRealBot() -> enter(plr)
                    else -> ask(plr)
                }
            }
        }
        if (plr.position == from) begin() else plr.submitAction(AgilityApproach(plr, from) { begin() })
    }

    /**
     * Tells [plr] how many players are inside.
     */
    fun peek(plr: Player) {
        if (ResourceArea.contains(plr.position)) {
            plr.sendMessage("All you see is the barren wasteland of the Wilderness.")
            return
        }
        val inside = world.players.count { ResourceArea.contains(it.position) }
        plr.sendMessage(when (inside) {
            0 -> "You peek through the gate and see nobody inside."
            1 -> "You peek through the gate and see 1 adventurer inside."
            else -> "You peek through the gate and see $inside adventurers inside."
        })
    }

    private fun canPay(plr: Player) = plr.inventory.computeAmountForId(COINS) >= FEE

    private fun refuse(plr: Player) {
        plr.sendMessage("You need $FEE coins to enter the Resource Area.")
    }

    private fun ask(plr: Player) {
        plr.newDialogue()
            .text("Entering costs 7,500 coins. This is deep Wilderness, and",
                  "other players can follow you in and attack you.")
            .options("Pay 7,500 coins.", {
                         it.overlays.closeWindows()
                         if (ShortcutMoves.ready(it) && it.position == ResourceArea.OUTSIDE) enter(it)
                     },
                     "Stay outside.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Steps in. The fee is taken as the step starts, and nobody steps who cannot pay it then.
     */
    private fun enter(plr: Player) {
        var paid = false
        plr.submitAction(AgilityAction(plr, listOf(AgilityStep(ResourceArea.INSIDE, 1, AgilityWalk.NORMAL)), null,
                                       start = {
                                           paid = plr.inventory.remove(Item(COINS, FEE))
                                           if (paid) {
                                               plr.resourceAreaPaid = true
                                               plr.sendMessage("You pay $FEE coins and step through the gate.")
                                           } else {
                                               refuse(plr)
                                           }
                                       },
                                       valid = { ShortcutMoves.active(plr) && (paid || canPay(plr)) }))
    }

    private fun leave(plr: Player) {
        plr.resourceAreaPaid = false
        plr.submitAction(AgilityAction(plr, listOf(AgilityStep(ResourceArea.OUTSIDE, 1, AgilityWalk.NORMAL)), null,
                                       valid = { ShortcutMoves.active(plr) }))
    }

    /**
     * Where [plr] goes when something takes them back to [position]. Anybody who has logged out since they paid ends up
     * outside the gate.
     */
    fun returnTo(plr: Player, position: Position): Position =
        if (plr.resourceAreaPaid) position else ResourceArea.exitFor(position)

    /**
     * Puts a player who logs in inside the walls outside the gate.
     */
    fun login(plr: Player) {
        if (ResourceArea.contains(plr.position)) {
            plr.move(ResourceArea.OUTSIDE)
        }
    }
}
