package game.content.revenantCaves

import api.bot.isRealBot
import api.predef.*
import engine.coins.CoinLedger
import engine.coins.CoinSource
import game.combat.npcHooks.revenants.RevenantWeapons
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The artefacts that revenants drop. The Emblem Trader buys them with new coins, and a chisel breaks them into revenant
 * ether. Players trade them and their notes like other items, and a death never lets them keep one.
 *
 * @param price The coins that the Emblem Trader pays, or `null` for the crystal, which he has no price for.
 * @author cbartram
 */
enum class AncientArtefact(val id: Int, val price: Int?) {
    CRYSTAL(8184, null),
    EMBLEM(8186, 500_000),
    TOTEM(8188, 1_000_000),
    STATUETTE(8190, 2_000_000),
    MEDALLION(8192, 4_000_000),
    EFFIGY(8194, 8_000_000),
    RELIC(8196, 16_000_000);

    /** The bank note of the artefact. */
    val note: Int get() = id + 1

    companion object {
        /** Every artefact and its note. */
        val IDS: Set<Int> = entries.flatMap { listOf(it.id, it.note) }.toSet()

        /**
         * The artefacts and notes that the Emblem Trader buys. A bot has no other way to get rid of one: it sells it to
         * no shop, casts no alchemy on it, neither offers nor buys it, trades none, drops none and donates none.
         */
        @JvmField
        val SELLABLE: Set<Int> = entries.filter { it.price != null }.flatMap { listOf(it.id, it.note) }.toSet()

        private val BY_ID = entries.flatMap { listOf(it.id to it, it.note to it) }.toMap()

        /** The artefact that [id] is, or is the note of. */
        fun of(id: Int?): AncientArtefact? = id?.let { BY_ID[it] }
    }
}

/**
 * What players do with their [AncientArtefact]s.
 *
 * @author cbartram
 */
object AncientArtefacts {

    /** The Old School number of the Emblem Trader. */
    const val TRADER = 7943

    /** Where he stands at first. He wanders up to four tiles away. */
    val TRADER_TILE = Position(3196, 10224)

    const val CHISEL = 1755

    /** The coins of an artefact's price that give one revenant ether. */
    const val COINS_PER_ETHER = 500

    private const val COINS = 995

    /** The ether that a chisel gets out of [artefact], or 0 if it cannot break it. */
    fun etherFrom(artefact: AncientArtefact): Int = (artefact.price ?: 0) / COINS_PER_ETHER

    /** Whether [plr] carries an artefact that the Emblem Trader buys, or a note of one. */
    fun carriesSellable(plr: Player): Boolean = carried(plr).isNotEmpty()

    /** Whether [plr] carries or has in the bank something that the Emblem Trader buys. */
    fun ownsSellable(plr: Player): Boolean =
        carriesSellable(plr) || AncientArtefact.SELLABLE.any { plr.bank.contains(it) }

    /** What the Emblem Trader pays for everything in the inventory of [plr] that he buys, noted or not. */
    fun offerFor(plr: Player): Long =
        carried(plr).sumOf { (index, artefact) -> artefact.price!!.toLong() * plr.inventory[index]!!.amount }

    /**
     * Sells the [artefact] at [index] of the inventory of [plr], or the whole stack of its notes there. Of a stack that
     * is worth more coins than [plr] can carry, as many are sold as fit.
     *
     * @return Whether any were sold.
     */
    fun sell(plr: Player, index: Int, artefact: AncientArtefact): Boolean {
        val price = artefact.price ?: return false
        val item = plr.inventory[index] ?: return false
        if (AncientArtefact.of(item.id) != artefact) return false
        val coins = plr.inventory.computeAmountForId(COINS)
        val count = minOf(item.amount.toLong(), (Int.MAX_VALUE - coins.toLong()) / price).toInt()
        if (count == 0) {
            plr.sendMessage("You can't carry that many coins.")
            return false
        }
        // Notes that stay behind keep their slot, so the coins need a slot of their own.
        if (count < item.amount && coins == 0 && plr.inventory.computeRemainingSize() == 0) {
            plr.sendMessage("You don't have room for the coins.")
            return false
        }
        val total = price.toLong() * count
        plr.inventory[index] = if (count < item.amount) Item(item.id, item.amount - count) else null
        plr.inventory.add(Item(COINS, total.toInt()))
        CoinLedger.live.made(plr, CoinSource.SHOP_SALES, total)
        return true
    }

    /** Sells every artefact in the inventory of [plr] that the Emblem Trader buys. */
    fun sellAll(plr: Player) {
        for ((index, artefact) in carried(plr)) {
            if (!sell(plr, index, artefact)) return
        }
    }

    /** Breaks the [artefact] at [index] of the inventory of [plr] into revenant ether. */
    fun breakApart(plr: Player, index: Int, artefact: AncientArtefact) {
        val ether = etherFrom(artefact)
        if (ether == 0 || plr.inventory[index]?.id != artefact.id || !plr.inventory.contains(CHISEL)) return
        if (plr.inventory.computeAmountForId(RevenantWeapons.ETHER).toLong() + ether > Int.MAX_VALUE) {
            plr.sendMessage("You can't carry that much ether.")
            return
        }
        plr.inventory[index] = null
        plr.inventory.add(Item(RevenantWeapons.ETHER, ether))
        plr.sendMessage("You break the artefact apart and get $ether revenant ether.")
    }

    /** The Emblem Trader offers to buy all that [plr] carries for him. */
    fun talk(plr: Player) {
        val npc = ImportedNpcs.npc(TRADER)
        val offer = offerFor(plr)
        if (offer == 0L) {
            plr.newDialogue().npc(npc, "Bring me ancient artefacts from the revenants,", "and I will pay you well.")
                .open()
            return
        }
        if (plr.isRealBot()) {
            sellAll(plr)
            return
        }
        plr.newDialogue()
            .npc(npc, "I will give you $offer coins", "for your artefacts.")
            .options("Sell them.", {
                         it.overlays.closeWindows()
                         sellAll(it)
                     },
                     "Keep them.", { it.overlays.closeWindows() })
            .open()
    }

    /** The Emblem Trader asks for the item at [index] of the inventory of [plr]. */
    fun offer(plr: Player, index: Int) {
        val npc = ImportedNpcs.npc(TRADER)
        val item = plr.inventory[index]
        val artefact = AncientArtefact.of(item?.id)
        val price = artefact?.price
        if (item == null || artefact == null || price == null) {
            plr.newDialogue().npc(npc, "I have no use for that.").open()
            return
        }
        plr.newDialogue()
            .npc(npc, "I will give you ${price.toLong() * item.amount} coins for that.")
            .options("Sell it.", {
                         it.overlays.closeWindows()
                         sell(it, index, artefact)
                     },
                     "Keep it.", { it.overlays.closeWindows() })
            .open()
    }

    private fun carried(plr: Player): List<Pair<Int, AncientArtefact>> =
        (0 until plr.inventory.capacity()).mapNotNull { index ->
            AncientArtefact.of(plr.inventory[index]?.id)?.takeIf { it.price != null }?.let { index to it }
        }
}
