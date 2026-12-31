package game.content.revenantCaves

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import engine.coins.CoinLedger
import engine.coins.CoinSource
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * The Revenant Caves below the Wilderness. Going in costs [FEE] coins, from the inventory and then the bank. It is paid
 * once and holds until a death inside, and a player who killed the victim gets it as loot. The stairs out are free.
 *
 * @author cbartram
 */
object RevenantCaves {

    /**
     * The coins that it takes to go in.
     */
    const val FEE = 100_000

    /**
     * The flag of a bot that may take a way into the caves, see [game.bot.scripts.combat.npc.RevenantTrips.mayEnter].
     */
    const val ENTRY_FLAG = "revenant_caves_entry"

    private const val COINS = 995

    /**
     * The floor of the caves.
     */
    val AREA: Area = Area.of(3136, 10048, 3263, 10239)

    /**
     * A one way passage into or out of the caves.
     *
     * @property id The Old School number of the object.
     * @property obj The tile of the object.
     * @property from The tile beside it that bots click it from.
     * @property to Where it leads.
     */
    class Way(val id: Int, val obj: Position, val from: Position, val to: Position)

    val ENTRANCES = listOf(
        Way(31555, Position(3073, 3654), Position(3073, 3653), Position(3197, 10056)),
        Way(31556, Position(3124, 3831), Position(3126, 3831), Position(3241, 10233)),
        Way(40386, Position(3067, 3740), Position(3069, 3741), Position(3187, 10127))
    )

    val EXITS = listOf(
        Way(31558, Position(3218, 10058), Position(3217, 10058), Position(3102, 3655)),
        Way(43868, Position(3244, 10215), Position(3246, 10215), Position(3124, 3805))
    )

    internal var Player.revenantFeePaid by Attr.boolean().persist("revenant_caves_fee_paid")

    /**
     * When the player last lost the right to enter by dying inside, in milliseconds.
     */
    internal var Player.revenantFeeLostAt by Attr.long().persist("revenant_caves_fee_lost_at")

    /**
     * If [plr] has paid, or owns the fee.
     */
    fun canEnter(plr: Player) = plr.revenantFeePaid || canAfford(plr)

    /**
     * The coins that [plr] carries and has in the bank, which the fee is taken from.
     */
    fun ownedCoins(plr: Player): Long =
        plr.inventory.computeAmountForId(COINS).toLong() + plr.bank.computeAmountForId(COINS)

    private fun canAfford(plr: Player) = ownedCoins(plr) >= FEE

    /**
     * Takes the fee, from the inventory first and then from the bank. Nothing is taken if both together lack it.
     */
    internal fun pay(plr: Player): Boolean {
        if (plr.revenantFeePaid) return true
        if (!canAfford(plr)) return false
        val carried = minOf(plr.inventory.computeAmountForId(COINS), FEE)
        if (carried > 0 && !plr.inventory.remove(Item(COINS, carried))) return false
        if (carried < FEE && !plr.bank.remove(Item(COINS, FEE - carried))) return false
        plr.revenantFeePaid = true
        CoinLedger.live.removed(plr, CoinSource.FEES, FEE.toLong())
        return true
    }

    /**
     * Uses the entrance [way].
     */
    fun enter(plr: Player, way: Way) {
        when {
            plr.revenantFeePaid -> plr.move(way.to)
            !canAfford(plr) ->
                plr.sendMessage("You need $FEE coins, carried or in your bank, to enter the Revenant Caves.")

            plr.isRealBot() -> payAndEnter(plr, way)
            else -> {
                val at = plr.position
                plr.newDialogue()
                    .text("Entering costs 100,000 coins. You pay again only after you die",
                          "inside. The caves are in the Wilderness.")
                    .options("Pay 100,000 coins.", {
                                 it.overlays.closeWindows()
                                 if (it.position == at) payAndEnter(it, way)
                             },
                             "Stay outside.", { it.overlays.closeWindows() })
                    .open()
            }
        }
    }

    private fun payAndEnter(plr: Player, way: Way) {
        if (pay(plr)) {
            plr.sendMessage("You pay the fee and make your way down into the caves.")
            plr.move(way.to)
        }
    }

    /**
     * Ends the right to enter of a player who dies inside, and gives the fee to a player who killed them.
     */
    fun died(victim: Player, source: Mob?) {
        if (victim.position !in AREA || !victim.revenantFeePaid) return
        victim.revenantFeePaid = false
        victim.revenantFeeLostAt = System.currentTimeMillis()
        if (source is Player && source !== victim) {
            world.addItem(Item(COINS, FEE), victim.position, source)
            // The fee was counted as removed, and picking it up counts for nothing, so the coins are made again here.
            CoinLedger.live.observed(source, FEE.toLong())
            CoinLedger.live.made(source, CoinSource.FEES, FEE.toLong())
        }
    }

    /**
     * Registers the clicks of the entrances and the stairs.
     */
    fun register() {
        for (way in ENTRANCES) {
            object1(ImportedObjects.number(way.id)) { enter(plr, way) }
        }
        for (way in EXITS) {
            object1(ImportedObjects.number(way.id)) { plr.move(way.to) }
        }
    }
}
