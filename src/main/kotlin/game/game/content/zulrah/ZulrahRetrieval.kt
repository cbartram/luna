package game.content.zulrah

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import api.predef.ext.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import engine.coins.CoinFees
import engine.coins.CoinLedger
import game.content.privateLair.LairCopy
import io.luna.game.model.item.IndexedItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * What players lose at Zulrah's shrine. Priestess Zul-Gwenwynig keeps it for them at the pier until they come for it. It is
 * gone for good if they die again before that.
 *
 * @author cbartram
 */
object ZulrahRetrieval {

    /**
     * The coins that the priestess wants from players with at least [FREE_KILLS] kills.
     */
    const val FEE = 100_000
    const val FREE_KILLS = 50

    private const val COINS = 995

    /**
     * What the priestess holds, in the form in which it is saved. A save may still be writing an older value, so each change
     * sets a new object.
     */
    private var Player.heldByPriestess by Attr.nullableObj(JsonObject::class).persist("zulrah_retrieval")

    /**
     * Whether the priestess keeps what [player] loses where they are now.
     */
    fun appliesTo(player: Player): Boolean = LairCopy.of(player)?.lair === ZulrahLair

    /**
     * Returns what the priestess holds for [player].
     */
    fun items(player: Player): List<Item> {
        val held = player.heldByPriestess ?: return emptyList()
        return held.getAsJsonArray("items").map { Attr.gson().fromJson(it, IndexedItem::class.java).toItem() }
    }

    /**
     * Whether [player] has paid for what the priestess still holds.
     */
    private fun isPaid(player: Player): Boolean = player.heldByPriestess?.get("paid")?.asBoolean ?: false

    /**
     * What [player] has to pay to get their items back.
     */
    fun fee(player: Player): Int =
        if (isPaid(player) || KillCounts.get(player, CountedBoss.ZULRAH) < FREE_KILLS) 0 else FEE

    /**
     * Forgets what the priestess holds for [player], who died.
     */
    fun died(player: Player) {
        if (items(player).isEmpty()) return
        hold(player, emptyList(), paid = false)
        player.sendMessage("@red@The priestess at Zul-Andra no longer holds your items.")
    }

    /**
     * Gives the [lost] items of [player], who died at the shrine, to the priestess.
     */
    fun take(player: Player, lost: List<Item>) {
        if (lost.isEmpty()) return
        hold(player, lost, paid = false)
        player.sendMessage("@red@Priestess Zul-Gwenwynig at Zul-Andra has collected your items.")
        player.sendMessage("@red@They are lost if you die again before you take them back.")
    }

    /**
     * Gives back to [player] what they can carry, once they paid the [fee]. The rest stays with the priestess, and costs
     * nothing more.
     */
    fun giveBack(player: Player) {
        val held = items(player)
        if (held.isEmpty()) return
        if (held.none { player.inventory.computeAddableAmount(it) > 0 }) {
            player.sendMessage("You have no room in your inventory for any of it.")
            return
        }
        val fee = fee(player)
        if (!CoinFees.take(player, fee)) {
            player.sendMessage("You need ${numF(fee)} coins to get your items back.")
            return
        }
        val left = ArrayList<Item>()
        for (item in held) {
            val amount = player.inventory.computeAddableAmount(item)
            val taken = amount > 0 && player.inventory.add(item.withAmount(amount))
            if (!taken) left += item
            else if (amount < item.amount) left += item.withAmount(item.amount - amount)
        }
        hold(player, left, paid = true)
        player.sendMessage(if (left.isEmpty()) "The priestess gives all of your items back."
                           else "Your inventory is full. The priestess keeps the rest for you.")
    }

    private fun hold(player: Player, items: List<Item>, paid: Boolean) {
        CoinLedger.live.observed(player, coins(items) - coins(items(player)))
        if (items.isEmpty()) {
            player.heldByPriestess = null
            return
        }
        val data = JsonObject()
        data.addProperty("paid", paid)
        // Through text, because the item adapter cannot write into a JSON tree.
        val list = items.mapIndexed { index, item -> Attr.gson().toJson(item.withIndex(index), IndexedItem::class.java) }
        data.add("items", JsonParser.parseString(list.joinToString(",", "[", "]")))
        player.heldByPriestess = data
    }

    private fun coins(items: List<Item>): Long = items.filter { it.id == COINS }.sumOf { it.amount.toLong() }
}
